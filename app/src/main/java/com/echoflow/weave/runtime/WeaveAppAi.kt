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
        val candidate = settings.echoUiModel.value?.takeIf { it.isNotBlank() }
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
        val resolved = resolveModel(request.enginePreference)
            ?: return@withContext AiReply(
                text = null,
                engine = request.enginePreference,
                error = if (request.enginePreference == "local") "No downloaded on-device model found" else "No cloud or local AI model configured",
            )
        val (modelId, engineLabel) = resolved
        val history = buildHistory(request)
        val sb = StringBuilder()
        val error = runCatching {
            val completed = withTimeoutOrNull(request.timeoutMs) {
                runner.stream(
                    modelId = modelId,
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

        if (error != null) AiReply(null, engineLabel, error)
        else if (sb.isBlank()) AiReply(null, engineLabel, "Empty response")
        else AiReply(sb.toString(), engineLabel, null)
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
        internal fun buildHistory(request: AiRequest): List<ChatMessage> {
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
                localAttachmentMimeType = if (img != null) "image/png" else null,
            )
            return out
        }
    }
}
