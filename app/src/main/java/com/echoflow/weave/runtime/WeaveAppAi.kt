package com.echoflow.weave.runtime

import android.content.Context
import com.echoflow.data.AppDatabase
import com.echoflow.data.ChatMessage
import com.echoflow.data.CustomProviderRouting
import com.echoflow.data.LocalModel
import com.echoflow.data.ScheduleLocalRuntime
import com.echoflow.data.ScheduleModelRunner
import com.echoflow.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** One self-contained in-app `!ai(...)` request. */
data class AiRequest(
    val prompt: String,
    val systemPrompt: String,
    val messages: List<Pair<String, String>> = emptyList(),
    val imageUri: String? = null,
    val enginePreference: String = "auto",
    val timeoutMs: Long = 60_000L,
)

/** Outcome of an in-app `!ai(...)` call. */
data class AiReply(
    val text: String?,
    val engine: String,
    val error: String? = null,
)

/**
 * Runs self-contained `!ai(...)` calls inside Weave apps and widgets.
 *
 * Intelligent UI authoring remains cloud-only (05 §10.1), while apps and widgets already created
 * can run `!ai(...)` on either the user's cloud model OR an installed on-device LiteRT/local model
 * (zero API cost, private, offline).
 */
class WeaveAppAi(private val context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val runner = ScheduleModelRunner(appContext)

    /** Resolves `(modelId, engineLabel)` for an `!ai` call, or null if no model is ready. */
    suspend fun resolveModel(enginePreference: String = "auto"): Pair<String, String>? = withContext(Dispatchers.IO) {
        val pref = when (enginePreference.lowercase()) {
            "cloud", "local" -> enginePreference.lowercase()
            else -> settings.getEchoUiAppEngineDirect()
        }
        when (pref) {
            "local" -> pickLocalModel()?.let { it.id to "local" }
            "cloud" -> pickCloudModel()?.let { it to "cloud" }
            else -> pickCloudModel()?.let { it to "cloud" } ?: pickLocalModel()?.let { it.id to "local" }
        }
    }

    /** Resolves a cloud model id ready for hidden UI requests (`!ask`, `lazy`, remix, repair). */
    fun pickCloudModel(): String? {
        val candidate = settings.getEchoUiModelDirect()?.takeIf { it.isNotBlank() }
            ?: settings.getSelectedModelDirect().takeIf { it.isNotBlank() }
            ?: return null
        if (candidate.startsWith("local/")) return null
        val config = settings.getCustomProviderConfigDirect()
        val provider = CustomProviderRouting.providerFor(candidate)
        if (provider != null) {
            return if (CustomProviderRouting.disabledMessage(provider, config) == null) candidate else null
        }
        return candidate.takeIf { settings.getApiKeyDirect().isNotBlank() }
    }

    /** Picks the user's preferred downloaded on-device model (or first installed file on disk). */
    suspend fun pickLocalModel(): LocalModel? = withContext(Dispatchers.IO) {
        val dao = AppDatabase.getDatabase(appContext).localModelDao()
        val service = ScheduleLocalRuntime.service(appContext)
        val preferred = settings.getEchoUiLocalModelDirect()
        if (!preferred.isNullOrBlank()) {
            dao.getLocalModelById(preferred)?.takeIf { service.modelFileExists(it) }?.let { return@withContext it }
        }
        val selected = settings.getSelectedModelDirect()
        if (selected.startsWith("local/")) {
            dao.getLocalModelById(selected)?.takeIf { service.modelFileExists(it) }?.let { return@withContext it }
        }
        dao.getAllLocalModelsSync().firstOrNull { service.modelFileExists(it) }
    }

    /** Executes one `!ai(...)` call, streaming partial accumulated text to [onPartial]. */
    suspend fun runAi(request: AiRequest, onPartial: (String) -> Unit = {}): AiReply = withContext(Dispatchers.IO) {
        val effectivePref = when (request.enginePreference.lowercase()) {
            "cloud", "local" -> request.enginePreference.lowercase()
            else -> settings.getEchoUiAppEngineDirect()
        }
        val resolved = resolveModel(request.enginePreference)
            ?: return@withContext AiReply(
                text = null,
                engine = request.enginePreference,
                error = if (effectivePref == "local") "No downloaded on-device model found" else "No cloud or local AI model configured",
            )
        val (modelId, engineLabel) = resolved
        val safeImage = sanitizeImageUri(request.imageUri)
        val mime = safeImage?.let { detectMimeType(it) }
        val history = buildHistory(request.copy(imageUri = safeImage), mime)

        suspend fun tryRun(targetModelId: String, label: String): AiReply {
            val sb = StringBuilder()
            val error = runCatching {
                val completed = withTimeoutOrNull(request.timeoutMs) {
                    runner.stream(
                        modelId = targetModelId,
                        history = history,
                        systemPrompt = request.systemPrompt,
                        runId = "weave-ai-${UUID.randomUUID()}",
                        localWaitTimeoutMillis = 15_000L,
                    ).collect { delta ->
                        sb.append(delta)
                        onPartial(sb.toString())
                    }
                    true
                }
                if (completed != true) "Timed out" else null
            }.fold({ it }, { it.message?.take(140) ?: "AI request failed" })
            return if (error != null) AiReply(null, label, error)
            else if (sb.isBlank()) AiReply(null, label, "Empty response")
            else AiReply(sb.toString(), label, null)
        }

        val first = tryRun(modelId, engineLabel)
        // True "Cloud + Local fallback" when in automatic mode and cloud fails (e.g. offline/network error)
        if (first.error != null && engineLabel == "cloud" && effectivePref == "auto") {
            val localFallback = pickLocalModel()
            if (localFallback != null) {
                return@withContext tryRun(localFallback.id, "local")
            }
        }
        first
    }

    /**
     * Restricts image attachments to user-picked `content://` URIs or app-generated image files
     * inside EchoFlow's dedicated generated-images directory, preventing arbitrary file exfiltration.
     */
    private fun sanitizeImageUri(raw: String?): String? {
        val uri = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (uri.startsWith("content://")) return uri
        val file = runCatching {
            val path = if (uri.startsWith("file://")) android.net.Uri.parse(uri).path else uri
            path?.let { java.io.File(it).canonicalFile }
        }.getOrNull() ?: return null
        val cacheRoot = appContext.cacheDir.canonicalFile
        val allowedRoots = listOf(
            java.io.File(appContext.filesDir, "generated_images").canonicalFile,
            java.io.File(cacheRoot, "weave_camera").canonicalFile,
        )
        val inAllowedDir = allowedRoots.any { root -> file.path.startsWith(root.path + java.io.File.separator) }
        val isSketchCacheFile = file.parentFile?.canonicalFile == cacheRoot &&
            file.name.startsWith("weave-sketch-") && file.name.endsWith(".png")
        return if ((inAllowedDir || isSketchCacheFile) && file.isFile) {
            file.path
        } else null
    }

    private fun detectMimeType(uriStr: String): String {
        if (uriStr.startsWith("content://")) {
            runCatching { appContext.contentResolver.getType(android.net.Uri.parse(uriStr)) }
                .getOrNull()?.takeIf { it.startsWith("image/") }?.let { return it }
        }
        val lower = uriStr.lowercase()
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            else -> "image/png"
        }
    }

    /** Builds a standalone [HiddenModel] usable from Library apps and widgets (cloud + local `!ai`). */
    fun asHiddenModel(): HiddenModel = object : HiddenModel {
        override suspend fun complete(systemPrompt: String, userText: String, timeoutMs: Long, onPartial: (String) -> Unit): String? {
            val cloud = pickCloudModel() ?: return null
            val history = listOf(ScheduleModelRunner.message("user", userText, "weave-lib"))
            val sb = StringBuilder()
            val ok = runCatching {
                withTimeoutOrNull(timeoutMs) {
                    runner.stream(cloud, history, systemPrompt, runId = "weave-lib-${UUID.randomUUID()}").collect { delta ->
                        sb.append(delta)
                        onPartial(sb.toString())
                    }
                    true
                }
            }.getOrNull() == true
            return if (ok && sb.isNotBlank()) sb.toString() else null
        }

        override suspend fun completeAi(request: AiRequest, onPartial: (String) -> Unit): AiReply =
            runAi(request, onPartial)

        override val available: Boolean get() = pickCloudModel() != null
        override val aiAvailable: Boolean get() = true
    }

    companion object {
        internal fun buildHistory(request: AiRequest, mimeType: String? = null): List<ChatMessage> {
            val now = System.currentTimeMillis()
            val out = ArrayList<ChatMessage>(request.messages.size + 1)
            request.messages.forEachIndexed { idx, (role, content) ->
                val cleanRole = if (role.equals("assistant", ignoreCase = true) || role.equals("model", ignoreCase = true)) "assistant" else "user"
                if (content.isNotBlank()) {
                    out += ChatMessage(
                        id = UUID.randomUUID().toString(),
                        chatId = "weave-ai",
                        role = cleanRole,
                        content = content,
                        createdAt = now + idx,
                    )
                }
            }
            val img = request.imageUri?.takeIf { it.isNotBlank() }
            out += ChatMessage(
                id = UUID.randomUUID().toString(),
                chatId = "weave-ai",
                role = "user",
                content = request.prompt,
                createdAt = now + request.messages.size + 1,
                localAttachmentUri = img,
                localAttachmentMimeType = if (img != null) (mimeType ?: "image/png") else null,
            )
            return out
        }
    }
}
