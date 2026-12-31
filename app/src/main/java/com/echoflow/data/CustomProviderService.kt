package com.echoflow.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.echoflow.data.usage.UsageInterceptor
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CustomProviderConfig(
    val cloudApisEnabled: Boolean,
    val ollamaEnabled: Boolean,
    val openAiCompatibleEnabled: Boolean,
    val openAiEnabled: Boolean,
    val openAiApiKey: String,
    val openAiModel: String,
    val openAiModels: String,
    val openAiSelectedModels: String,
    val claudeEnabled: Boolean,
    val claudeApiKey: String,
    val claudeModel: String,
    val claudeModels: String,
    val claudeSelectedModels: String,
    val geminiEnabled: Boolean,
    val geminiApiKey: String,
    val geminiModel: String,
    val geminiModels: String,
    val geminiSelectedModels: String,
    val cerebrasEnabled: Boolean,
    val cerebrasApiKey: String,
    val cerebrasModel: String,
    val cerebrasModels: String,
    val cerebrasSelectedModels: String,
    val xAiEnabled: Boolean,
    val xAiApiKey: String,
    val xAiModel: String,
    val xAiModels: String,
    val xAiSelectedModels: String,
    val ollamaBaseUrl: String,
    val ollamaModel: String,
    val ollamaModels: String,
    val ollamaSelectedModels: String,
    val ollamaImagesEnabled: Boolean,
    val ollamaPdfsEnabled: Boolean,
    val ollamaToolCallingEnabled: Boolean,
    val openAiBaseUrl: String,
    val openAiCompatibleApiKey: String,
    val openAiCompatibleModel: String,
    val openAiCompatibleModels: String,
    val openAiCompatibleSelectedModels: String,
    val openAiCompatibleImagesEnabled: Boolean,
    val openAiCompatiblePdfsEnabled: Boolean,
    val openAiCompatibleToolCallingEnabled: Boolean,
    val sarvamEnabled: Boolean = false,
    val sarvamApiKey: String = "",
    val sarvamModel: String = "",
    val sarvamModels: String = SARVAM_CHAT_MODELS,
    val sarvamSelectedModels: String = "sarvam-105b",
    /** Deepgram is dictation-only: a key here unlocks Nova-3 Multilingual, never chat models. */
    val deepgramEnabled: Boolean = false,
    val deepgramApiKey: String = "",
    /** ElevenLabs is dictation-only: a key here runs Scribe v2 on ElevenLabs instead of OpenRouter. */
    val elevenLabsEnabled: Boolean = false,
    val elevenLabsApiKey: String = "",
    /** Vercel AI Gateway: one key, OpenAI-compatible, routes to models from many labs. */
    val vercelEnabled: Boolean = false,
    val vercelApiKey: String = "",
    val vercelModel: String = "",
    val vercelModels: String = "",
    val vercelSelectedModels: String = "",
    /** Neon AI Gateway: one token for many labs, on a host that belongs to the user's Neon branch. */
    val neonEnabled: Boolean = false,
    val neonApiKey: String = "",
    val neonGatewayUrl: String = "",
    val neonModel: String = "",
    val neonModels: String = "",
    val neonSelectedModels: String = "",
    /** Fetched model ids whose Neon listing takes image input, one per line. */
    val neonVisionModels: String = "",
    val groqEnabled: Boolean = false,
    val groqApiKey: String = "",
    val groqModel: String = "",
    val groqModels: String = "",
    val groqSelectedModels: String = "",
    val togetherEnabled: Boolean = false,
    val togetherApiKey: String = "",
    val togetherModel: String = "",
    val togetherModels: String = "",
    val togetherSelectedModels: String = "",
    /** Enclave router: OpenAI-compatible gateway to open-weight models, incl. an `auto` router model. */
    val enclaveEnabled: Boolean = false,
    val enclaveApiKey: String = "",
    val enclaveModel: String = "",
    val enclaveModels: String = "",
    val enclaveSelectedModels: String = "",
    /** Experiential Labs: OpenAI-compatible gateway with failover routes per model slug. */
    /** Conifer Gateway: OpenAI-compatible gateway to many labs, plus routers such as `auto`. */
    val experientialEnabled: Boolean = false,
    val coniferEnabled: Boolean = false,
    val experientialApiKey: String = "",
    val coniferApiKey: String = "",
    val experientialModel: String = "",
    val coniferModel: String = "",
    val experientialModels: String = "",
    val coniferModels: String = "",
    val experientialSelectedModels: String = "",
    val coniferSelectedModels: String = "",
    /** TensorX: EU-hosted, OpenAI-compatible inference for open-weight models. */
    val tensorxEnabled: Boolean = false,
    val tensorxApiKey: String = "",
    val tensorxModel: String = "",
    val tensorxModels: String = "",
    val tensorxSelectedModels: String = "",
    /** TrustedRouter: OpenAI-compatible gateway to many labs. */
    val trustedRouterEnabled: Boolean = false,
    val trustedRouterApiKey: String = "",
    val trustedRouterModel: String = "",
    val trustedRouterModels: String = "",
    val trustedRouterSelectedModels: String = "",
    /** AI API (aiapi.network): OpenAI-compatible gateway to many labs. */
    val aiApiNetworkEnabled: Boolean = false,
    val aiApiNetworkApiKey: String = "",
    val aiApiNetworkModel: String = "",
    val aiApiNetworkModels: String = "",
    val aiApiNetworkSelectedModels: String = "",
    /**
     * Mistral: chat models from La Plateforme's OpenAI-compatible API, and the same key runs
     * Voxtral Small Transcribe 3 in Dictation instead of OpenRouter.
     */
    val mistralEnabled: Boolean = false,
    val mistralApiKey: String = "",
    val mistralModel: String = "",
    val mistralModels: String = "",
    val mistralSelectedModels: String = "",
    /** Fetched model ids whose Mistral listing sets `capabilities.vision`, one per line. */
    val mistralVisionModels: String = "",
    val cloudflareEnabled: Boolean = false,
    val cloudflareApiKey: String = "",
    val cloudflareModel: String = "",
    val cloudflareModels: String = "",
    val cloudflareSelectedModels: String = "",
    /** Workers AI endpoints live under the Cloudflare account, so the URL needs its ID. */
    val cloudflareAccountId: String = "",
) {
    val cloudflareBaseUrl: String
        get() = cloudflareBaseUrl(cloudflareAccountId)

    val deepgramAvailable: Boolean
        get() = cloudApisEnabled && deepgramEnabled && deepgramApiKey.isNotBlank()

    val elevenLabsAvailable: Boolean
        get() = cloudApisEnabled && elevenLabsEnabled && elevenLabsApiKey.isNotBlank()

    val mistralAvailable: Boolean
        get() = cloudApisEnabled && mistralEnabled && mistralApiKey.isNotBlank()

    val sarvamAvailable: Boolean
        get() = cloudApisEnabled && sarvamEnabled && sarvamApiKey.isNotBlank()

    val geminiAvailable: Boolean
        get() = cloudApisEnabled && geminiEnabled && geminiApiKey.isNotBlank()

    val openAiAvailable: Boolean
        get() = cloudApisEnabled && openAiEnabled && openAiApiKey.isNotBlank()

    fun sarvamConfigurationError(): String? = when {
        !cloudApisEnabled || !sarvamEnabled -> "Sarvam is disabled. Enable it under Settings → Custom or choose another model."
        sarvamApiKey.isBlank() -> "Sarvam API key is missing. Add it under Settings → Custom → Sarvam."
        else -> null
    }

    companion object {
        const val PREFIX_OPENAI = "custom/openai/"
        const val PREFIX_CLAUDE = "custom/claude/"
        const val PREFIX_GEMINI = "custom/gemini/"
        const val PREFIX_CEREBRAS = "custom/cerebras/"
        const val PREFIX_SARVAM = "custom/sarvam/"

        /**
         * Serverless chat models any Sarvam key can call. Provisioned models (DeepSeek V4 Pro,
         * Kimi K3.1 Pro, Qwen 3.8 27B) and the Decisions / embeddings APIs are left out: those
         * need a separate access grant and aren't chat completions.
         * The first two are served by `/v1`; the rest only by `/v2`.
         */
        const val SARVAM_CHAT_MODELS =
            "sarvam-105b\n" +
                "sarvam-105b-conversations\n" +
                "glm5.3\n" +
                "glm5.3-flash\n" +
                "gemma4\n" +
                "deepseekv4.1-flash-1017\n" +
                "deepseekv4.1-flash-1017-interactive"

        /** Models Token Factory documents as accepting inline images. */
        val SARVAM_VISION_MODELS = setOf(
            "glm5.3-flash",
            "gemma4",
            "deepseekv4.1-flash-1017",
            "deepseekv4.1-flash-1017-interactive",
        )

        /**
         * The shared URL joiner appends `/v1` unless the base already ends in it, and the
         * open-weight models are only served by `/v2`. Passing the full path keeps both.
         */
        fun sarvamBaseUrl(model: String): String =
            if (model.trim() == "sarvam-105b" || model.trim() == "sarvam-105b-conversations")
                "https://api.sarvam.ai/v1"
            else "https://api.sarvam.ai/v2/v1"
        const val PREFIX_XAI = "custom/xai/"
        const val PREFIX_VERCEL = "custom/vercel/"
        const val VERCEL_BASE_URL = "https://ai-gateway.vercel.sh/v1"
        const val PREFIX_NEON = "custom/neon/"
        const val PREFIX_GROQ = "custom/groq/"
        const val GROQ_BASE_URL = "https://api.groq.com/openai/v1"
        const val PREFIX_TOGETHER = "custom/together/"
        const val TOGETHER_BASE_URL = "https://api.together.xyz/v1"
        const val PREFIX_ENCLAVE = "custom/enclave/"
        const val ENCLAVE_BASE_URL = "https://router.enclave.ai/v1"
        const val PREFIX_EXPERIENTIAL = "custom/experiential/"
        const val PREFIX_CONIFER = "custom/conifer/"
        const val EXPERIENTIAL_BASE_URL = "https://api.experientiallabs.ai/v1"
        const val CONIFER_BASE_URL = "https://gateway-api.conifer.build/v1"
        const val PREFIX_TENSORX = "custom/tensorx/"
        const val TENSORX_BASE_URL = "https://api.tensorx.ai/v1"
        const val PREFIX_TRUSTEDROUTER = "custom/trustedrouter/"
        const val TRUSTEDROUTER_BASE_URL = "https://api.trustedrouter.com/v1"
        const val PREFIX_AIAPI_NETWORK = "custom/aiapi-network/"
        const val AIAPI_NETWORK_BASE_URL = "https://api.aiapi.network/v1"
        const val PREFIX_MISTRAL = "custom/mistral/"
        const val MISTRAL_BASE_URL = "https://api.mistral.ai/v1"
        const val PREFIX_CLOUDFLARE = "custom/cloudflare/"

        fun cloudflareBaseUrl(accountId: String): String =
            "https://api.cloudflare.com/client/v4/accounts/${accountId.trim()}/ai/v1"
        const val PREFIX_OLLAMA = "custom/ollama/"
        const val PREFIX_OPENAI_COMPATIBLE = "custom/openai-compatible/"
    }
}

data class CustomProviderModel(
    val id: String,
    val name: String,
    val group: String,
    val isLocalLike: Boolean,
)

enum class CustomModelProvider { OpenAi, Claude, Gemini, Cerebras, Sarvam, XAi, Vercel, Neon, Conifer, TrustedRouter, AiApiNetwork, Groq, Together, Enclave, Experiential, TensorX, Mistral, Cloudflare, Deepgram, ElevenLabs, Ollama, OpenAiCompatible }

object CustomProviderCapabilities {
    /**
     * xAI and Cerebras only send token usage (and xAI its exact charge) on a stream when asked
     * with `stream_options.include_usage`. Other OpenAI-compatible servers may reject the field,
     * so it is sent to these two hosts alone.
     */
    fun putStreamUsage(payload: MutableMap<String, in Any>, baseUrl: String) {
        val host = baseUrl.toHttpUrlOrNull()?.host ?: return
        if (host == "api.x.ai" || host == "api.cerebras.ai") {
            payload["stream_options"] = mapOf("include_usage" to true)
        }
    }

    /**
     * Vercel AI Gateway passes sampling params straight to the lab, and Anthropic rejects
     * `temperature` / `top_p` on Claude Opus 4.7 and later, so drop them for those models.
     */
    fun dropGatewaySampling(payload: MutableMap<String, in Any>, baseUrl: String, model: String) {
        if (baseUrl.toHttpUrlOrNull()?.host != "ai-gateway.vercel.sh") return
        if (!model.contains("claude", ignoreCase = true) || claudeSupportsSamplingParams(model)) return
        payload.remove("temperature")
        payload.remove("top_p")
    }

    /**
     * Conifer Gateway passes the body to the lab as sent. Newer Claude models and OpenAI's GPT-5
     * and later reject `temperature` / `top_p`, and those GPT models take the output cap only as
     * `max_completion_tokens`. A router such as `auto` may pick any of them, so it gets the same
     * treatment.
     */
    fun adaptConiferParams(payload: MutableMap<String, in Any>, baseUrl: String, model: String) {
        if (baseUrl.toHttpUrlOrNull()?.host != "gateway-api.conifer.build") return
        val id = model.trim().lowercase().substringAfterLast('/')
        val router = id == "auto" || id == "beta-auto" || id == "manual-router" || id.startsWith("custom-router-")
        val newGpt = (GPT_MAJOR.find(id)?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 5
        val newClaude = id.startsWith("claude") && !claudeSupportsSamplingParams(id)
        if (router || newGpt || newClaude) {
            payload.remove("temperature")
            payload.remove("top_p")
        }
        if (router || newGpt) payload.remove("max_tokens")?.let { payload["max_completion_tokens"] = it }
    }

    /**
     * TrustedRouter's model list leaves `temperature` and `top_p` out of what Claude Opus 4.7 and
     * later, OpenAI's GPT-5 and later, and its own routers accept, so those models don't get them.
     */
    fun dropTrustedRouterSampling(payload: MutableMap<String, in Any>, baseUrl: String, model: String) {
        if (baseUrl.toHttpUrlOrNull()?.host != "api.trustedrouter.com") return
        val id = model.trim().lowercase()
        val newGpt = (GPT_MAJOR.find(id.substringAfterLast('/'))?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 5
        if (!id.startsWith("trustedrouter/") && !newGpt && claudeSupportsSamplingParams(id)) return
        payload.remove("temperature")
        payload.remove("top_p")
    }

    /** Newer Claude models and OpenAI's GPT-5 and later reject `temperature` / `top_p`, so AI API isn't sent them for those. */
    fun dropAiApiNetworkSampling(payload: MutableMap<String, in Any>, baseUrl: String, model: String) {
        if (baseUrl.toHttpUrlOrNull()?.host != "api.aiapi.network") return
        val id = model.trim().lowercase()
        val newGpt = (GPT_MAJOR.find(id)?.groupValues?.get(1)?.toIntOrNull() ?: 0) >= 5
        if (!newGpt && claudeSupportsSamplingParams(id)) return
        payload.remove("temperature")
        payload.remove("top_p")
    }

    private val GPT_MAJOR = Regex("""^gpt-(\d+)""")

    fun cerebrasSupportsImages(model: String): Boolean {
        val id = model.trim().lowercase()
        return id.startsWith("gemma") || id.contains("/gemma")
    }

    fun cerebrasSupportsPdfs(model: String): Boolean = false

    /**
     * xAI's model list includes text-only and multimodal entries. Keep this allowlist
     * conservative so unknown or newly-added model IDs fail locally instead of sending an
     * unsupported image_url payload to the chat completions endpoint.
     */
    fun xAiSupportsImages(model: String): Boolean {
        val id = model.trim().lowercase()
        if (id == "latest" || id == "grok-latest") return true
        return listOf("grok-4.3", "grok-4.20", "grok-4.5").any { family ->
            id == family || id.startsWith("$family-")
        }
    }

    fun xAiSupportsPdfs(model: String): Boolean = false

    /**
     * Vercel AI Gateway routes to models from many labs, most of which take images; one that
     * doesn't answers with a clear error from the gateway. Raw PDFs aren't sent on the
     * OpenAI-compatible path, so they stay off.
     */
    fun vercelSupportsImages(model: String): Boolean = model.isNotBlank()

    fun vercelSupportsPdfs(model: String): Boolean = false

    /**
     * Neon's model list says which models take images. One typed in by hand isn't in the list, so
     * its images are sent and the gateway answers if it can't take them.
     */
    fun neonSupportsImages(model: String, config: CustomProviderConfig): Boolean {
        val id = model.trim()
        if (id.isEmpty()) return false
        val fetched = config.neonModels.lineSequence().any { it.trim() == id }
        return !fetched || config.neonVisionModels.lineSequence().any { it.trim() == id }
    }

    /** Experiential Labs is a gateway like Vercel: images go to any model, and a text-only route says so. */
    fun experientialSupportsImages(model: String): Boolean = model.isNotBlank()

    /** Conifer refuses, without charging, an image sent to a model that takes none. */
    fun coniferSupportsImages(model: String): Boolean = model.isNotBlank()

    /** TrustedRouter is a gateway like Vercel: images go to any model, and a text-only one says so. */
    fun trustedRouterSupportsImages(model: String): Boolean = model.isNotBlank()

    /** AI API is a gateway like Vercel: images go to any model, and a text-only one says so. */
    fun aiApiNetworkSupportsImages(model: String): Boolean = model.isNotBlank()

    /**
     * Mistral's model list flags vision per model, and older dated versions of today's vision
     * families (Mistral Large 2411, Small 2409, Magistral 2506…) are text-only, so a fetched model
     * takes images only when its listing said `vision`. A model typed in by hand falls back to
     * Pixtral and the `-latest` aliases of families that are multimodal now.
     */
    fun mistralSupportsImages(model: String, config: CustomProviderConfig): Boolean {
        val id = model.trim()
        if (id.isEmpty()) return false
        val fetched = config.mistralModels.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (id in fetched) return config.mistralVisionModels.lineSequence().any { it.trim() == id }
        val lower = id.lowercase()
        return lower.startsWith("pixtral") || lower in MISTRAL_VISION_ALIASES
    }

    private val MISTRAL_VISION_ALIASES = setOf(
        "mistral-large-latest", "mistral-medium-latest", "mistral-small-latest",
        "magistral-medium-latest", "magistral-small-latest",
    )

    /**
     * Groq, Together AI, Enclave, TensorX and Workers AI host open-weight models that are mostly text-only and
     * don't flag vision in their model lists, so images go only to known vision families.
     */
    /**
     * Whether a cloud brand's chat path calls tools natively. Workers AI supports tool calls on
     * only a few models and Enclave doesn't document them, so both stream plainly and get search
     * results added to the prompt instead. Must match the brands
     * [com.echoflow.data.CustomProviderFlowRouter.streamWithTools] sends down the plain stream.
     */
    fun hasNativeToolCalling(provider: String?): Boolean = provider !in plainStreamProviders

    private val plainStreamProviders = setOf("cloudflare", "enclave")

    fun openModelSupportsImages(model: String): Boolean {
        val id = model.trim().lowercase()
        return listOf("vision", "-vl", "llama-4", "gemma-3", "llava").any { it in id }
    }

    /**
     * Anthropic rejects `temperature` / `top_p` / `top_k` on Claude Opus 4.7 and later
     * (including Sonnet 5, Fable 5, Mythos). Sending them returns HTTP 400:
     * "temperature is deprecated for this model." Older Claude 4.6 / 4.5 / 3.x IDs
     * still accept temperature, so keep sending it there.
     */
    fun claudeSupportsSamplingParams(model: String): Boolean {
        val id = model.trim().lowercase().substringAfterLast('/')
        if (id.contains("mythos") || id.contains("glasswing")) return false
        val version = claudeModelVersion(id) ?: return true
        return version < ClaudeVersion(4, 7)
    }

    fun putClaudeSampling(payload: MutableMap<String, Any?>, model: String, params: InferenceParams) {
        if (claudeSupportsSamplingParams(model)) {
            payload["temperature"] = params.temperature
        }
    }

    private data class ClaudeVersion(val major: Int, val minor: Int) : Comparable<ClaudeVersion> {
        override fun compareTo(other: ClaudeVersion) = compareValuesBy(this, other, { it.major }, { it.minor })
    }

    // claude-sonnet-4-6, claude-opus-4.8, claude-sonnet-5, claude-3-7-sonnet-20250219
    private val CLAUDE_VERSION = Regex(
        """claude-(?:opus-|sonnet-|haiku-|fable-|mythos-)?(\d+)(?:[.\-](\d+))?""",
    )

    private fun claudeModelVersion(id: String): ClaudeVersion? {
        val match = CLAUDE_VERSION.find(id) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: 0
        return ClaudeVersion(major, minor)
    }
}

data class ProviderValidationResult(
    val ok: Boolean,
    val message: String,
    /** Fetched ids the provider flags as taking images, where its model list says so (Mistral, Neon). */
    val visionModels: List<String>? = null,
)

private const val GEMINI_MAX_MODEL_PAGES = 5

class CustomProviderService(
    private val context: Context? = null,
    private val client: OkHttpClient = HttpClients.builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(UsageInterceptor.shared)
        .build(),
) {
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val dynamicAdapter = moshi.adapter(Any::class.java)
    private val openAiStreamAdapter = moshi.adapter(OpenAiStreamEvent::class.java)
    private val ollamaStreamAdapter = moshi.adapter(OllamaStreamEvent::class.java)
    private val geminiStreamAdapter = moshi.adapter(GeminiStreamEvent::class.java)
    private val toolStreamer by lazy {
        CustomProviderToolStreamer(
            client = client,
            dynamicAdapter = dynamicAdapter,
            openAiMessages = ::buildOpenAiMessages,
            openAiResponsesInput = { history, _ -> OpenAiResponses.inputItems(history, ::getBase64FromUri) },
            simpleMessages = ::buildSimpleMessages,
            urlJoiner = ::joinUrl,
            baseUrlValidator = ::validateBaseUrl,
            errorDecoder = ::customError,
        )
    }

    @JsonClass(generateAdapter = true)
    data class OpenAiStreamEvent(val choices: List<OpenAiChoice>? = null)

    @JsonClass(generateAdapter = true)
    data class OpenAiChoice(val delta: OpenAiDelta? = null, val message: OpenAiMessage? = null)

    @JsonClass(generateAdapter = true)
    data class OpenAiDelta(
        /** A string, or typed blocks from some gateways; read it through [ChatContent]. */
        val content: Any? = null,
        val reasoning: String? = null,
        val reasoning_content: String? = null,
    )

    @JsonClass(generateAdapter = true)
    data class OpenAiMessage(val content: Any? = null)

    @JsonClass(generateAdapter = true)
    data class OllamaStreamEvent(
        val message: OllamaMessage? = null,
        val response: String? = null,
        val done: Boolean? = null,
        val error: String? = null,
    )

    @JsonClass(generateAdapter = true)
    data class OllamaMessage(val content: String? = null)

    @JsonClass(generateAdapter = true)
    data class GeminiStreamEvent(val candidates: List<GeminiCandidate>? = null)

    @JsonClass(generateAdapter = true)
    data class GeminiCandidate(val content: GeminiContent? = null)

    @JsonClass(generateAdapter = true)
    data class GeminiContent(val parts: List<GeminiPart>? = null)

    @JsonClass(generateAdapter = true)
    data class GeminiPart(val text: String? = null)

    internal fun streamOpenAi(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
        endpoint: OpenAiResponses.Endpoint = OpenAiResponses.Endpoint.OpenAi,
    ): Flow<StreamChunk> = flow {
        if (apiKey.isBlank()) throw Exception("${endpoint.label} API key is missing.")
        if (model.isBlank()) throw Exception("Enter an OpenAI model name.")
        val payload = OpenAiResponses.request(
            model = model,
            input = OpenAiResponses.inputItems(history, ::getBase64FromUri),
            instructions = systemPrompt,
            params = params,
            stateless = endpoint.stateless,
        )
        NeonGateway.adaptParams(payload, endpoint.baseUrl, model)
        val request = Request.Builder()
            .url(joinUrl(endpoint.baseUrl, OpenAiResponses.PATH))
            .addHeader("Content-Type", "application/json")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
            .build()
        client.readStream(request, { code, body -> customError(endpoint.label, code, body) }) { source ->
            OpenAiResponses.consumeStream(source) { event ->
                when (event) {
                    is OpenAiResponses.Event.Content -> emit(StreamChunk.Content(event.text))
                    is OpenAiResponses.Event.Reasoning -> emit(StreamChunk.Reasoning(event.text))
                    else -> Unit
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun streamClaude(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
    ): Flow<StreamChunk> = flow {
        if (apiKey.isBlank()) throw Exception("Claude API key is missing.")
        if (model.isBlank()) throw Exception("Enter a Claude model name.")
        val messages = history.filter { it.role != "system" }.map { msg ->
            val role = if (msg.role == "assistant") "assistant" else "user"
            val image = if (role == "user") imageOf(msg) else null
            if (image == null) mapOf("role" to role, "content" to msg.content)
            else mapOf(
                "role" to role,
                "content" to listOf(
                    mapOf("type" to "image", "source" to mapOf("type" to "base64", "media_type" to image.first, "data" to image.second)),
                    mapOf("type" to "text", "text" to msg.content),
                ),
            )
        }
        val payload = mutableMapOf<String, Any?>(
            "model" to model.trim(),
            "messages" to messages,
            "stream" to true,
            "max_tokens" to params.maxTokens.coerceAtLeast(256),
        )
        CustomProviderCapabilities.putClaudeSampling(payload, model, params)
        if (systemPrompt.isNotBlank()) payload["system"] = systemPrompt
        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey.trim())
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
            .build()
        client.readStream(request, { code, body -> customError("Claude", code, body) }) { source ->
            source.forEachSseData { data ->
                val map = runCatching { dynamicAdapter.fromJson(data) as? Map<*, *> }.getOrNull() ?: return@forEachSseData
                val delta = map["delta"] as? Map<*, *>
                (delta?.get("text") as? String)?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Content(it)) }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun streamGemini(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
    ): Flow<StreamChunk> = flow {
        if (apiKey.isBlank()) throw Exception("Gemini API key is missing.")
        if (model.isBlank()) throw Exception("Enter a Gemini model name.")
        val contents = history.filter { it.role != "system" }.map { msg ->
            val role = if (msg.role == "assistant") "model" else "user"
            val image = if (role == "user") imageOf(msg) else null
            mapOf(
                "role" to role,
                "parts" to listOfNotNull(
                    mapOf("text" to msg.content),
                    image?.let { mapOf("inline_data" to mapOf("mime_type" to it.first, "data" to it.second)) },
                ),
            )
        }
        val payload = mutableMapOf<String, Any>(
            "contents" to contents,
            "generationConfig" to mapOf(
                "temperature" to params.temperature,
                "topP" to params.topP,
                "maxOutputTokens" to params.maxTokens.coerceAtLeast(256),
            ),
        )
        if (systemPrompt.isNotBlank()) {
            payload["systemInstruction"] = mapOf("parts" to listOf(mapOf("text" to systemPrompt)))
        }
        val cleanModel = model.removePrefix("models/")
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:streamGenerateContent?key=${apiKey.trim()}&alt=sse")
            .addHeader("Content-Type", "application/json")
            .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
            .build()
        client.readStream(request, { code, body -> customError("Gemini", code, body) }) { source ->
            source.forEachSseData { data ->
                val event = runCatching { geminiStreamAdapter.fromJson(data) }.getOrNull() ?: return@forEachSseData
                event.candidates?.flatMap { it.content?.parts.orEmpty() }?.forEach { part ->
                    part.text?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Content(it)) }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun streamCerebras(
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
    ): Flow<StreamChunk> =
        streamOpenAiCompatible("https://api.cerebras.ai/v1", apiKey, model, history, systemPrompt, params)

    fun streamOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
    ): Flow<StreamChunk> = flow {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { throw Exception(it.message) }
        if (model.isBlank()) throw Exception("Enter a model name for the OpenAI-compatible provider.")

        val payload = mutableMapOf<String, Any>(
            "model" to model.trim(),
            "messages" to buildOpenAiMessages(history, systemPrompt),
            "stream" to true,
            "temperature" to params.temperature,
            "top_p" to params.topP,
        )
        if (params.maxTokens > 0) payload["max_tokens"] = params.maxTokens
        CustomProviderCapabilities.putStreamUsage(payload, baseUrl)
        CustomProviderCapabilities.dropGatewaySampling(payload, baseUrl, model)
        CustomProviderCapabilities.adaptConiferParams(payload, baseUrl, model)
        CustomProviderCapabilities.dropTrustedRouterSampling(payload, baseUrl, model)
        CustomProviderCapabilities.dropAiApiNetworkSampling(payload, baseUrl, model)
        NeonGateway.adaptParams(payload, baseUrl, model)
        val label = if (NeonGateway.isGateway(baseUrl)) NeonGateway.LABEL else "OpenAI-compatible provider"
        val request = Request.Builder()
            .url(joinUrl(baseUrl, "chat/completions"))
            .addHeader("Content-Type", "application/json")
            .apply { apiKey.trim().takeIf { it.isNotEmpty() }?.let { addHeader("Authorization", "Bearer $it") } }
            .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
            .build()

        client.readStream(request, { code, body -> customError(label, code, body) }) { source ->
            source.forEachSseData { data ->
                val event = runCatching { openAiStreamAdapter.fromJson(data) }.getOrNull() ?: return@forEachSseData
                event.choices?.forEach { choice ->
                    choice.delta?.reasoning?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Reasoning(it)) }
                    choice.delta?.reasoning_content?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Reasoning(it)) }
                    ChatContent.reasoning(choice.delta?.content).takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Reasoning(it)) }
                    ChatContent.text(choice.delta?.content).takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Content(it)) }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun streamOllama(
        baseUrl: String,
        model: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        params: InferenceParams,
    ): Flow<StreamChunk> = flow {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { throw Exception(it.message) }
        if (model.isBlank()) throw Exception("Enter an Ollama model name.")

        val payload = mapOf(
            "model" to model.trim(),
            "messages" to buildSimpleMessages(history, systemPrompt),
            "stream" to true,
            "options" to mapOf(
                "temperature" to params.temperature,
                "top_p" to params.topP,
                "top_k" to params.topK,
                "num_predict" to params.maxTokens,
            ),
        )
        val request = Request.Builder()
            .url(joinUrl(baseUrl, "api/chat"))
            .addHeader("Content-Type", "application/json")
            .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
            .build()

        client.readStream(request, { code, body -> customError("Ollama", code, body) }) { source ->
            source.forEachJsonLine { line ->
                val event = runCatching { ollamaStreamAdapter.fromJson(line) }.getOrNull() ?: return@forEachJsonLine
                event.error?.takeIf { it.isNotBlank() }?.let { throw Exception(it) }
                event.message?.content?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Content(it)) }
                event.response?.takeIf { it.isNotEmpty() }?.let { emit(StreamChunk.Content(it)) }
            }
        }
    }.flowOn(Dispatchers.IO)

    // ── Native tool calling (web search) ──────────────────────────────────────────────
    //
    // Separate from the plain stream* methods above: these expose a single `web_search` tool to
    // the model and run a request → tool_call → search → feed-back loop until the model answers.
    // Each provider family needs its own wire format (OpenAI tool_calls, Claude tool_use blocks,
    // Gemini functionCall parts). [search] runs the actual query via the app's client search
    // provider. Results are fed back with [formatSearchResultsForModel] so the numbered `[n](url)`
    // citation contract the system prompt describes lines up.

    fun streamOpenAiTools(baseUrl: String, apiKey: String, model: String, history: List<ChatMessage>, systemPrompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>): Flow<StreamChunk> =
        toolStreamer.streamOpenAiTools(baseUrl, apiKey, model, history, systemPrompt, params, search)

    internal fun streamOpenAiResponsesTools(apiKey: String, model: String, history: List<ChatMessage>, systemPrompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>, endpoint: OpenAiResponses.Endpoint = OpenAiResponses.Endpoint.OpenAi): Flow<StreamChunk> =
        toolStreamer.streamOpenAiResponsesTools(apiKey, model, history, systemPrompt, params, search, endpoint)

    fun streamOllamaTools(baseUrl: String, model: String, history: List<ChatMessage>, systemPrompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>): Flow<StreamChunk> =
        toolStreamer.streamOllamaTools(baseUrl, model, history, systemPrompt, params, search)

    fun streamClaudeTools(apiKey: String, model: String, history: List<ChatMessage>, systemPrompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>): Flow<StreamChunk> =
        toolStreamer.streamClaudeTools(apiKey, model, history, systemPrompt, params, search)

    fun streamGeminiTools(apiKey: String, model: String, history: List<ChatMessage>, systemPrompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>): Flow<StreamChunk> =
        toolStreamer.streamGeminiTools(apiKey, model, history, systemPrompt, params, search)
    suspend fun testOpenAiCompatible(baseUrl: String, apiKey: String, model: String): ProviderValidationResult = withContext(Dispatchers.IO) {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { return@withContext it }
        if (model.isBlank()) return@withContext ProviderValidationResult(false, "Enter a model name first.")
        runCatching {
            val payload = mapOf(
                "model" to model.trim(),
                "messages" to listOf(mapOf("role" to "user", "content" to "Reply with OK.")),
                "stream" to false,
                "max_tokens" to 8,
            )
            val request = Request.Builder()
                .url(joinUrl(baseUrl, "chat/completions"))
                .addHeader("Content-Type", "application/json")
                .apply { apiKey.trim().takeIf { it.isNotEmpty() }?.let { addHeader("Authorization", "Bearer $it") } }
                .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) ProviderValidationResult(false, customError("OpenAI-compatible provider", response.code, response.body?.string().orEmpty()))
                else ProviderValidationResult(true, "Connection works.")
            }
        }.getOrElse { ProviderValidationResult(false, it.message ?: "Connection failed.") }
    }

    suspend fun fetchModels(provider: CustomModelProvider, baseUrl: String = "", apiKey: String = ""): ProviderValidationResult = withContext(Dispatchers.IO) {
        // These lists also say which models take images, so that is returned alongside the ids.
        if (provider == CustomModelProvider.Mistral) return@withContext fetchMistral(apiKey)
        if (provider == CustomModelProvider.Neon) return@withContext fetchNeon(baseUrl, apiKey)
        runCatching {
            val models = when (provider) {
                CustomModelProvider.OpenAi -> fetchOpenAiStyleModels("https://api.openai.com/v1", apiKey)
                CustomModelProvider.Claude -> fetchClaudeModels(apiKey)
                CustomModelProvider.Gemini -> fetchGeminiModels(apiKey)
                CustomModelProvider.Cerebras -> fetchOpenAiStyleModels("https://api.cerebras.ai/v1", apiKey)
                CustomModelProvider.Sarvam -> CustomProviderConfig.SARVAM_CHAT_MODELS.lines()
                CustomModelProvider.XAi -> fetchOpenAiStyleModels("https://api.x.ai/v1", apiKey)
                CustomModelProvider.Vercel -> fetchVercelModels(apiKey)
                CustomModelProvider.Groq -> fetchOpenAiStyleModels(CustomProviderConfig.GROQ_BASE_URL, apiKey)
                    .filterNot { id -> listOf("whisper", "tts", "orpheus", "playai").any { it in id.lowercase() } }
                CustomModelProvider.Together -> fetchTogetherModels(apiKey)
                CustomModelProvider.Enclave -> fetchOpenAiStyleModels(CustomProviderConfig.ENCLAVE_BASE_URL, apiKey)
                CustomModelProvider.Conifer -> fetchConiferModels(apiKey)
                CustomModelProvider.TrustedRouter -> fetchTrustedRouterModels(apiKey)
                CustomModelProvider.AiApiNetwork -> fetchAiApiNetworkModels(apiKey)
                // `/models` has no chat flag and also lists embedding and native-API models.
                CustomModelProvider.Experiential -> fetchOpenAiStyleModels(CustomProviderConfig.EXPERIENTIAL_BASE_URL, apiKey)
                    .filterNot { id -> listOf("embed", "rerank", "tts", "whisper", "transcribe", "jev").any { it in id.lowercase() } }
                // Same OpenAI `/models` list as the others; drop any non-chat IDs it lists.
                CustomModelProvider.TensorX -> fetchOpenAiStyleModels(CustomProviderConfig.TENSORX_BASE_URL, apiKey)
                    .filterNot { id -> listOf("embed", "rerank", "tts", "whisper", "transcribe").any { it in id.lowercase() } }
                CustomModelProvider.Mistral -> emptyList() // fetched above, with vision flags
                CustomModelProvider.Neon -> emptyList() // fetched above, with vision flags
                CustomModelProvider.Cloudflare -> fetchCloudflareModels(baseUrl, apiKey)
                CustomModelProvider.Deepgram -> emptyList() // dictation-only; no chat models
                CustomModelProvider.ElevenLabs -> emptyList() // dictation-only; no chat models
                CustomModelProvider.Ollama -> fetchOllamaModels(baseUrl)
                CustomModelProvider.OpenAiCompatible -> fetchOpenAiCompatibleModels(baseUrl, apiKey)
            }
            if (models.isEmpty()) ProviderValidationResult(false, "No models were returned. You can still enter one manually.")
            else ProviderValidationResult(true, models.joinToString("\n"))
        }.getOrElse { ProviderValidationResult(false, it.message ?: "Could not fetch models.") }
    }

    suspend fun testOllama(baseUrl: String, model: String): ProviderValidationResult = withContext(Dispatchers.IO) {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { return@withContext it }
        if (model.isBlank()) return@withContext ProviderValidationResult(false, "Enter an Ollama model name first.")
        runCatching {
            val payload = mapOf(
                "model" to model.trim(),
                "messages" to listOf(mapOf("role" to "user", "content" to "Reply with OK.")),
                "stream" to false,
                "options" to mapOf("num_predict" to 8),
            )
            val request = Request.Builder()
                .url(joinUrl(baseUrl, "api/chat"))
                .addHeader("Content-Type", "application/json")
                .post(dynamicAdapter.toJson(payload).toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) ProviderValidationResult(false, customError("Ollama", response.code, response.body?.string().orEmpty()))
                else ProviderValidationResult(true, "Connection works.")
            }
        }.getOrElse { ProviderValidationResult(false, it.message ?: "Connection failed.") }
    }

    private fun buildOpenAiMessages(history: List<ChatMessage>, systemPrompt: String): List<Map<String, Any>> {
        val out = mutableListOf<Map<String, Any>>()
        if (systemPrompt.isNotBlank()) out.add(mapOf("role" to "system", "content" to systemPrompt))
        history.forEach { msg ->
            val base64 = getBase64FromUri(msg.localAttachmentUri)
            val extraImages = if (msg.role == "user") {
                msg.extraAttachments.mapNotNull { extra ->
                    if (extra.mimeType.equals("application/pdf", ignoreCase = true)) return@mapNotNull null
                    val encoded = getBase64FromUri(extra.uri) ?: return@mapNotNull null
                    mapOf(
                        "type" to "image_url",
                        "image_url" to mapOf("url" to "data:${extra.mimeType};base64,$encoded"),
                    )
                }
            } else {
                emptyList()
            }
            if (base64 != null && msg.role == "user" && !msg.localAttachmentMimeType.equals("application/pdf", ignoreCase = true)) {
                val mime = msg.localAttachmentMimeType ?: "image/jpeg"
                out.add(
                    mapOf(
                        "role" to msg.role,
                        "content" to listOf(
                            mapOf("type" to "text", "text" to msg.content),
                            mapOf("type" to "image_url", "image_url" to mapOf("url" to "data:$mime;base64,$base64")),
                        ) + extraImages,
                    )
                )
            } else if (extraImages.isNotEmpty()) {
                out.add(
                    mapOf(
                        "role" to msg.role,
                        "content" to listOf(mapOf("type" to "text", "text" to msg.content)) + extraImages,
                    )
                )
            } else {
                out.add(mapOf("role" to msg.role, "content" to msg.content))
            }
        }
        return out
    }

    private fun buildSimpleMessages(history: List<ChatMessage>, systemPrompt: String): List<Map<String, String>> =
        ProviderHttpSupport.simpleMessages(history, systemPrompt)

    private fun fetchOpenAiCompatibleModels(baseUrl: String, apiKey: String): List<String> {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { throw Exception(it.message) }
        val clean = baseUrl.trim().trimEnd('/')
        val candidates = if (clean.endsWith("/v1")) {
            listOf("$clean/models")
        } else {
            listOf("$clean/v1/models", "$clean/models", "$clean/api/v1/models")
        }
        val errors = mutableListOf<String>()
        for (url in candidates.distinct()) {
            val models = runCatching { fetchModelsFromUrl(url, apiKey) }
                .onFailure { errors.add("${url.substringAfter("://").substringAfter("/")}: ${it.message}") }
                .getOrNull()
            if (!models.isNullOrEmpty()) return models
        }
        throw Exception("Could not fetch models from /v1/models, /models, or /api/v1/models.")
    }

    private fun fetchOpenAiStyleModels(baseUrl: String, apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API key is missing.")
        return fetchModelsFromUrl("${baseUrl.trimEnd('/')}/models", apiKey)
    }

    /** The gateway also lists embedding and image models; only language models can chat. */
    private fun fetchVercelModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API key is missing.")
        val request = Request.Builder()
            .url("${CustomProviderConfig.VERCEL_BASE_URL}/models")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        return ProviderHttpSupport.parseLanguageModelIds(client.fetchText(request) { code, body -> customError("Vercel AI Gateway", code, body) })
    }

    /**
     * Lists the routers and models the key may call. The list can hold embedding and decision
     * models too; the public catalog says which those are. Without it, the list is kept whole.
     */
    private fun fetchConiferModels(apiKey: String): List<String> {
        val ids = fetchOpenAiStyleModels(CustomProviderConfig.CONIFER_BASE_URL, apiKey)
        val nonChat = runCatching {
            val request = Request.Builder().url("${CustomProviderConfig.CONIFER_BASE_URL}/catalog").get().build()
            ProviderHttpSupport.parseConiferNonChatIds(client.fetchText(request) { code, body -> customError("Conifer Gateway", code, body) })
        }.getOrDefault(emptySet())
        return ids.filterNot { it in nonChat }
    }

    /** The chat model list is public, so the key is checked on its own first and isn't sent with the list. */
    private fun fetchTrustedRouterModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API key is missing.")
        val keyCheck = Request.Builder()
            .url("${CustomProviderConfig.TRUSTEDROUTER_BASE_URL}/key")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        client.fetchText(keyCheck) { code, body -> customError("TrustedRouter", code, body) }
        val list = Request.Builder()
            .url("${CustomProviderConfig.TRUSTEDROUTER_BASE_URL}/models?output_modalities=text&view=compact")
            .get()
            .build()
        return ProviderHttpSupport.parseModelIds(client.fetchText(list) { code, body -> customError("TrustedRouter", code, body) })
    }

    /** The list also holds image, video, audio and embedding models; only the text ones can chat. */
    private fun fetchAiApiNetworkModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API key is missing.")
        val request = Request.Builder()
            .url("${CustomProviderConfig.AIAPI_NETWORK_BASE_URL}/models")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        return ProviderHttpSupport.parseTextModelIds(client.fetchText(request) { code, body -> customError("AI API (aiapi.network)", code, body) })
    }

    /** Mistral flags chat and vision models in `capabilities`; its list also holds OCR, embedding and speech models. */
    private suspend fun fetchMistral(apiKey: String): ProviderValidationResult = withContext(Dispatchers.IO) {
        runCatching {
            if (apiKey.isBlank()) throw Exception("API key is missing.")
            val request = Request.Builder()
                .url("${CustomProviderConfig.MISTRAL_BASE_URL}/models")
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()
            val body = client.fetchText(request) { code, text -> customError("Mistral", code, text) }
            val models = ProviderHttpSupport.parseMistralChatModelIds(body)
            if (models.isEmpty()) ProviderValidationResult(false, "No models were returned. You can still enter one manually.")
            else ProviderValidationResult(true, models.joinToString("\n"), ProviderHttpSupport.parseMistralVisionModelIds(body))
        }.getOrElse { ProviderValidationResult(false, it.message ?: "Could not fetch models.") }
    }

    /** Neon lists models per branch, and marks the ones the account can call and the ones that take images. */
    private fun fetchNeon(gatewayUrl: String, apiKey: String): ProviderValidationResult =
        runCatching {
            val host = NeonGateway.host(gatewayUrl) ?: throw Exception(NeonGateway.URL_ERROR)
            if (apiKey.isBlank()) throw Exception("AI Gateway token is missing.")
            val request = Request.Builder()
                .url("${NeonGateway.chatBaseUrl(host)}/models")
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()
            val models = NeonGateway.parseModels(client.fetchText(request) { code, body -> customError(NeonGateway.LABEL, code, body) })
            if (models.chat.isEmpty()) ProviderValidationResult(false, "No models were returned. You can still enter one manually.")
            else ProviderValidationResult(true, models.chat.joinToString("\n"), models.vision)
        }.getOrElse { ProviderValidationResult(false, it.message ?: "Could not fetch models.") }

    /** Together returns a bare array; `type` separates chat models from image, embedding and rerank ones. */
    private fun fetchTogetherModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API key is missing.")
        val request = Request.Builder()
            .url("${CustomProviderConfig.TOGETHER_BASE_URL}/models")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        return ProviderHttpSupport.parseTogetherChatModelIds(client.fetchText(request) { code, body -> customError("Together AI", code, body) })
    }

    /** Workers AI has no OpenAI-style model list; its catalog search filters by task instead. */
    private fun fetchCloudflareModels(baseUrl: String, apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("API token is missing.")
        if (baseUrl.contains("/accounts//")) throw Exception("Cloudflare account ID is missing.")
        val url = "${baseUrl.trimEnd('/').removeSuffix("/v1")}/models/search?task=Text%20Generation&per_page=100"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        return ProviderHttpSupport.parseCloudflareModelNames(client.fetchText(request) { code, body -> customError("Cloudflare Workers AI", code, body) })
    }

    private fun fetchModelsFromUrl(url: String, apiKey: String): List<String> {
        val request = Request.Builder()
            .url(url)
            .apply { apiKey.trim().takeIf { it.isNotEmpty() }?.let { addHeader("Authorization", "Bearer $it") } }
            .get()
            .build()
        return ProviderHttpSupport.parseModelIds(client.fetchText(request) { code, _ -> "HTTP $code" })
    }

    private fun fetchClaudeModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("Claude API key is missing.")
        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/models")
            .addHeader("x-api-key", apiKey.trim())
            .addHeader("anthropic-version", "2023-06-01")
            .get()
            .build()
        return ProviderHttpSupport.parseModelIds(client.fetchText(request) { code, body -> customError("Claude", code, body) })
    }

    private fun fetchGeminiModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw Exception("Gemini API key is missing.")
        // The list is paged (50 per page by default), so newer models can sit past page one.
        val models = mutableListOf<String>()
        var pageToken: String? = null
        repeat(GEMINI_MAX_MODEL_PAGES) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000&key=${apiKey.trim()}" +
                pageToken?.let { "&pageToken=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
            val request = Request.Builder().url(url).get().build()
            val body = client.fetchText(request) { code, body -> customError("Gemini", code, body) }
            models += ProviderHttpSupport.parseGeminiChatModelIds(body)
            pageToken = ProviderHttpSupport.geminiNextPageToken(body)
            if (pageToken == null) return models.distinct()
        }
        return models.distinct()
    }

    private fun fetchOllamaModels(baseUrl: String): List<String> {
        validateBaseUrl(baseUrl).takeUnless { it.ok }?.let { throw Exception(it.message) }
        val request = Request.Builder()
            .url("${baseUrl.trim().trimEnd('/')}/api/tags")
            .get()
            .build()
        return ProviderHttpSupport.parseModelIds(client.fetchText(request) { code, body -> customError("Ollama", code, body) })
    }

    /** A message's attached image as (mime type, base64), for providers that take inline images. PDFs are skipped. */
    private fun imageOf(msg: ChatMessage): Pair<String, String>? {
        val mime = msg.localAttachmentMimeType ?: "image/jpeg"
        if (!mime.startsWith("image/")) return null
        val base64 = getBase64FromUri(msg.localAttachmentUri) ?: return null
        return mime to base64
    }

    private fun getBase64FromUri(uriString: String?): String? {
        if (uriString == null) return null
        return try {
            val bytes = CappedAttachmentBytes.read(uriString) { uri ->
                context?.contentResolver?.openInputStream(uri)
            }
            bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        } catch (_: Exception) {
            null
        }
    }

    private fun joinUrl(baseUrl: String, path: String): String = ProviderHttpSupport.joinApiUrl(baseUrl, path)

    private fun validateBaseUrl(raw: String): ProviderValidationResult = ProviderHttpSupport.validateBaseUrl(raw)

    private fun customError(label: String, code: Int, body: String): String =
        if (label == NeonGateway.LABEL) NeonGateway.errorMessage(code, body)
        else ProviderHttpSupport.errorMessage(label, code, body)
}
