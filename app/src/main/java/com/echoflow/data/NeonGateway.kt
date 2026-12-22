package com.echoflow.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * What sets Neon AI Gateway apart from the other OpenAI-compatible gateways.
 *
 * Its host belongs to one Neon branch, so there is no fixed base URL. OpenAI's own models go to
 * the Responses API (some accept nothing else, and the newer ones refuse function tools on chat
 * completions); every other model uses chat completions. Docs: https://neon.com/docs/ai-gateway.
 */
internal object NeonGateway {
    const val LABEL = "Neon AI Gateway"
    const val URL_ERROR =
        "Enter your branch's AI Gateway URL, such as https://br-…-api.ai.….aws.neon.tech. " +
            "It isn't the database connection string."

    private val json = Moshi.Builder().add(KotlinJsonAdapterFactory()).build().adapter(Any::class.java)

    private val HOST = Regex("""[a-z0-9-]+-api\.ai\.[a-z0-9.-]+\.neon\.tech(?![a-z0-9.-])""")

    /**
     * The gateway host in whatever was pasted: the bare URL, one with an API path, or the
     * `NEON_AI_GATEWAY_BASE_URL=` line the Console copies. Null when there isn't one, so the token
     * is never sent anywhere but Neon.
     */
    fun host(raw: String): String? = HOST.find(raw.trim().lowercase())?.value

    fun chatBaseUrl(host: String): String = "https://$host/v1"

    fun responsesEndpoint(host: String): OpenAiResponses.Endpoint =
        OpenAiResponses.Endpoint("https://$host/openai/v1", LABEL, stateless = true)

    fun isGateway(baseUrl: String): Boolean = baseUrl.toHttpUrlOrNull()?.host?.endsWith(".neon.tech") == true

    /** GPT and Codex models run on Responses; the open-weight `gpt-oss` ones are chat completions only. */
    fun usesResponses(model: String): Boolean {
        val id = canonicalId(model)
        return "gpt-oss" !in id && ("gpt-" in id || "codex" in id)
    }

    /** The gateway answers 400 to a sampling parameter the model behind it doesn't take. */
    fun adaptParams(payload: MutableMap<String, in Any>, baseUrl: String, model: String) {
        if (!isGateway(baseUrl)) return
        val id = canonicalId(model)
        if (!supportsSampling(id)) {
            payload.remove("temperature")
            payload.remove("top_p")
        } else if ("claude" in id) {
            // Claude models that still take sampling accept only one of the two.
            payload.remove("top_p")
        }
    }

    private fun supportsSampling(id: String): Boolean = when {
        "claude" in id -> CustomProviderCapabilities.claudeSupportsSamplingParams(id)
        // Gemini 3.6 and later reject both, and so do the unnumbered ids such as gemini-helium.
        "gemini" in id -> version(GEMINI_VERSION, id)?.let { it < 306 } ?: false
        // GPT-5.1 to 5.4 don't reason by default; the rest do, and reasoning rules sampling out.
        usesResponses(id) -> version(GPT_VERSION, id)?.let { it in 501..504 } ?: false
        else -> true
    }

    private val GEMINI_VERSION = Regex("""gemini-(\d+)(?:-(\d+))?(?:-|$)""")
    private val GPT_VERSION = Regex("""gpt-(\d+)(?:-(\d+))?(?:-|$)""")

    /** `3-6` as 306, so versions compare as plain numbers. */
    private fun version(pattern: Regex, id: String): Int? {
        val match = pattern.find(id) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        return major * 100 + (match.groupValues[2].toIntOrNull() ?: 0)
    }

    private fun canonicalId(model: String): String = model.trim().lowercase().removePrefix("databricks-")

    data class Models(val chat: List<String>, val vision: List<String>)

    /**
     * Reads `/v1/models`, keeping the chat models this account can call. Every model is listed as
     * disabled until the organization has credits, which is worth saying instead of "no models".
     */
    fun parseModels(body: String): Models {
        val map = runCatching { json.fromJson(body) as? Map<*, *> }.getOrNull()
        val entries = (map?.get("data") as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
        val callable = entries.filter { it["enabled"] != false }
        if (entries.isNotEmpty() && callable.isEmpty()) throw Exception(NO_CREDITS)
        val chat = callable.filter(::isChatModel)
        return Models(
            chat = chat.mapNotNull { it["id"] as? String }.distinct(),
            vision = chat.filter { "image" in modalities(it, "input_modalities").orEmpty() }
                .mapNotNull { it["id"] as? String }.distinct(),
        )
    }

    private fun isChatModel(entry: Map<*, *>): Boolean {
        val id = (entry["id"] as? String)?.lowercase() ?: return false
        if (NON_CHAT.any { it in id }) return false
        return modalities(entry, "output_modalities")?.contains("text") ?: true
    }

    private fun modalities(entry: Map<*, *>, key: String): List<*>? =
        (entry["architecture"] as? Map<*, *>)?.get(key) as? List<*>

    /** Embedding, decision and image-making models. GPT models list image output too, so ids decide. */
    private val NON_CHAT = listOf("embedding", "bge-", "gte-", "jev", "-image", "nano-banana")

    private const val NO_CREDITS =
        "Neon lists no models this account can call yet. Buy AI Gateway credits on the Billing page of the Neon Console, then fetch again."

    /**
     * Why Neon refused a request. A 403 can mean no credits, a missing scope or a token from another
     * branch, so the gateway's own message is kept. Errors come as `{"error":{"message"}}` or flat.
     */
    fun errorMessage(code: Int, body: String): String {
        val map = runCatching { json.fromJson(body) as? Map<*, *> }.getOrNull()
        val error = map?.get("error")
        val nested = error as? Map<*, *>
        val message = listOf(nested?.get("message"), error, map?.get("message"))
            .firstNotNullOfOrNull { (it as? String)?.takeIf(String::isNotBlank) }
        val reason = (map?.get("unavailable_reason") ?: nested?.get("unavailable_reason")) as? String
        return when {
            code == 401 -> "Neon rejected the token. Check that the whole nt_live_… token is saved."
            code == 403 && reason == "paid_plan_required" ->
                "This Neon account has no AI Gateway credits. Buy some on the Billing page of the Neon Console."
            message != null -> "$LABEL: $message"
            code == 403 -> "Neon refused this token. It needs the ai_gateway:invoke scope and must come from this branch or one above it."
            code == 404 -> "$LABEL wasn't found at this URL. Check the gateway URL."
            else -> "$LABEL returned HTTP $code."
        }
    }
}

/**
 * `content` from a chat completion. It is a string almost everywhere, but Neon sends Claude's
 * reasoning turns as typed blocks: `[{"type":"reasoning","summary":[…]},{"type":"text","text":"…"}]`.
 */
internal object ChatContent {
    fun text(content: Any?): String = when (content) {
        is String -> content
        is List<*> -> blocks(content, "text").joinToString("") { it["text"] as? String ?: "" }
        else -> ""
    }

    fun reasoning(content: Any?): String =
        blocks(content as? List<*>, "reasoning").joinToString("") { block ->
            (block["summary"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()
                .joinToString("") { it["text"] as? String ?: "" }
        }

    private fun blocks(content: List<*>?, type: String): List<Map<*, *>> =
        content.orEmpty().filterIsInstance<Map<*, *>>().filter { it["type"] == type }
}
