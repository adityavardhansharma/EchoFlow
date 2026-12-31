package com.echoflow.data

/**
 * Which direct provider a picked model runs on, and what that provider accepts. Chat routing
 * used to spell each of these out as its own `when` over provider ids; this is the one table.
 */
object CustomProviderRouting {
    /** Provider id → the model-id prefix that selects it. Order matters only for readability. */
    private val prefixes: List<Pair<String, String>> = listOf(
        "openai" to CustomProviderConfig.PREFIX_OPENAI,
        "claude" to CustomProviderConfig.PREFIX_CLAUDE,
        "gemini" to CustomProviderConfig.PREFIX_GEMINI,
        "cerebras" to CustomProviderConfig.PREFIX_CEREBRAS,
        "sarvam" to CustomProviderConfig.PREFIX_SARVAM,
        "xai" to CustomProviderConfig.PREFIX_XAI,
        "vercel" to CustomProviderConfig.PREFIX_VERCEL,
        "neon" to CustomProviderConfig.PREFIX_NEON,
        "groq" to CustomProviderConfig.PREFIX_GROQ,
        "together" to CustomProviderConfig.PREFIX_TOGETHER,
        "enclave" to CustomProviderConfig.PREFIX_ENCLAVE,
        "experiential" to CustomProviderConfig.PREFIX_EXPERIENTIAL,
        "conifer" to CustomProviderConfig.PREFIX_CONIFER,
        "trustedrouter" to CustomProviderConfig.PREFIX_TRUSTEDROUTER,
        "aiapi-network" to CustomProviderConfig.PREFIX_AIAPI_NETWORK,
        "tensorx" to CustomProviderConfig.PREFIX_TENSORX,
        "mistral" to CustomProviderConfig.PREFIX_MISTRAL,
        "cloudflare" to CustomProviderConfig.PREFIX_CLOUDFLARE,
        "ollama" to CustomProviderConfig.PREFIX_OLLAMA,
        "openai-compatible" to CustomProviderConfig.PREFIX_OPENAI_COMPATIBLE,
    )

    /** Open-weight hosts whose vision support is decided by the model family. */
    private val openModelHosts = setOf("groq", "together", "enclave", "tensorx", "cloudflare")

    /** The direct provider [selectedModel] runs on, or null for OpenRouter / on-device. */
    fun providerFor(selectedModel: String): String? =
        prefixes.firstOrNull { (_, prefix) -> selectedModel.startsWith(prefix) }?.first

    /** The model id the provider's own API expects. */
    fun requestModel(provider: String?, selectedModel: String): String =
        prefixes.firstOrNull { it.first == provider }?.let { selectedModel.removePrefix(it.second) } ?: selectedModel

    fun imagesAllowed(provider: String?, model: String, config: CustomProviderConfig): Boolean = when (provider) {
        "openai", "claude", "gemini" -> true
        "cerebras" -> CustomProviderCapabilities.cerebrasSupportsImages(model)
        "sarvam" -> model.trim() in CustomProviderConfig.SARVAM_VISION_MODELS
        "xai" -> CustomProviderCapabilities.xAiSupportsImages(model)
        "vercel" -> CustomProviderCapabilities.vercelSupportsImages(model)
        "neon" -> CustomProviderCapabilities.neonSupportsImages(model, config)
        "experiential" -> CustomProviderCapabilities.experientialSupportsImages(model)
        "conifer" -> CustomProviderCapabilities.coniferSupportsImages(model)
        "trustedrouter" -> CustomProviderCapabilities.trustedRouterSupportsImages(model)
        "aiapi-network" -> CustomProviderCapabilities.aiApiNetworkSupportsImages(model)
        "mistral" -> CustomProviderCapabilities.mistralSupportsImages(model, config)
        in openModelHosts -> CustomProviderCapabilities.openModelSupportsImages(model)
        "ollama" -> config.ollamaImagesEnabled
        "openai-compatible" -> config.openAiCompatibleImagesEnabled
        else -> false
    }

    fun pdfsAllowed(provider: String?, model: String, config: CustomProviderConfig): Boolean = when (provider) {
        "openai", "claude", "gemini" -> true
        "cerebras" -> CustomProviderCapabilities.cerebrasSupportsPdfs(model)
        "xai" -> CustomProviderCapabilities.xAiSupportsPdfs(model)
        "vercel" -> CustomProviderCapabilities.vercelSupportsPdfs(model)
        "ollama" -> config.ollamaPdfsEnabled
        "openai-compatible" -> config.openAiCompatiblePdfsEnabled
        else -> false
    }

    /**
     * Text-only Sarvam models never send raw files (docs ride as anydoc Markdown). Vision
     * models do, so an image on a text-only model is caught here instead of at the API.
     */
    fun sendsRawAttachments(provider: String?): Boolean = provider != null

    /** Where the user turns a switchable capability on for [provider]. */
    private fun settingsPath(provider: String?): String =
        if (provider == "ollama" || provider == "openai-compatible") "Settings → Echo Labs → Custom API Endpoint"
        else "Settings → Custom"

    /**
     * Why [provider] can't take a send right now, or null when it can. A saved model keeps its
     * id after the user turns its provider (or Direct Cloud APIs) off, so every send checks
     * the same switches the model picker does.
     */
    fun disabledMessage(provider: String?, config: CustomProviderConfig): String? {
        if (provider == "sarvam") return config.sarvamConfigurationError()
        val cloud = config.cloudApisEnabled
        val (enabled, name) = when (provider) {
            "openai" -> (cloud && config.openAiEnabled) to "OpenAI"
            "claude" -> (cloud && config.claudeEnabled) to "Claude"
            "gemini" -> (cloud && config.geminiEnabled) to "Gemini"
            "cerebras" -> (cloud && config.cerebrasEnabled) to "Cerebras"
            "xai" -> (cloud && config.xAiEnabled) to "xAI"
            "vercel" -> (cloud && config.vercelEnabled) to "Vercel AI Gateway"
            "neon" -> (cloud && config.neonEnabled) to NeonGateway.LABEL
            "groq" -> (cloud && config.groqEnabled) to "Groq"
            "together" -> (cloud && config.togetherEnabled) to "Together AI"
            "enclave" -> (cloud && config.enclaveEnabled) to "Enclave"
            "experiential" -> (cloud && config.experientialEnabled) to "Experiential Labs"
            "conifer" -> (cloud && config.coniferEnabled) to "Conifer Gateway"
            "trustedrouter" -> (cloud && config.trustedRouterEnabled) to "TrustedRouter"
            "aiapi-network" -> (cloud && config.aiApiNetworkEnabled) to "AI API (aiapi.network)"
            "tensorx" -> (cloud && config.tensorxEnabled) to "TensorX"
            "mistral" -> (cloud && config.mistralEnabled) to "Mistral"
            "cloudflare" -> (cloud && config.cloudflareEnabled) to "Cloudflare Workers AI"
            "ollama" -> config.ollamaEnabled to "Ollama"
            "openai-compatible" -> config.openAiCompatibleEnabled to "The OpenAI-compatible endpoint"
            else -> return null
        }
        return if (enabled) null
        else "$name is turned off. Turn it on in ${settingsPath(provider)} or choose another model."
    }

    fun pdfOffMessage(provider: String?): String =
        "PDF is off for this custom endpoint. Turn it on in ${settingsPath(provider)}."

    fun imageOffMessage(provider: String?, model: String): String = when (provider) {
        "xai" -> "$model does not support image attachments. Choose an xAI vision model such as grok-4.5."
        "mistral" -> "$model does not support image attachments. Choose a Mistral vision model such as mistral-medium-latest, or fetch models again."
        "neon" -> "$model does not support image attachments. Choose a model that takes images, or fetch models again."
        in openModelHosts -> "$model does not support image attachments. Choose a vision model, such as a Llama 4 model."
        else -> "Images are off for this custom endpoint. Turn them on in ${settingsPath(provider)}."
    }
}
