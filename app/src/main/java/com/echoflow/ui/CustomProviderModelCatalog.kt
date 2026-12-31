package com.echoflow.ui

import com.echoflow.data.CustomProviderConfig
import com.echoflow.data.CustomProviderModel

internal object CustomProviderModelCatalog {
    fun entries(config: CustomProviderConfig): List<CustomProviderModel> = buildList {
        fun addProvider(enabled: Boolean, selected: String, manual: String, prefix: String, group: String, local: Boolean) {
            if (!enabled) return
            modelIds(selected, manual).forEach { add(CustomProviderModel(prefix + it, it, group, local)) }
        }
        addProvider(config.cloudApisEnabled && config.openAiEnabled, config.openAiSelectedModels, config.openAiModel, CustomProviderConfig.PREFIX_OPENAI, "OpenAI", false)
        addProvider(config.cloudApisEnabled && config.claudeEnabled, config.claudeSelectedModels, config.claudeModel, CustomProviderConfig.PREFIX_CLAUDE, "Claude", false)
        addProvider(config.cloudApisEnabled && config.geminiEnabled, config.geminiSelectedModels, config.geminiModel, CustomProviderConfig.PREFIX_GEMINI, "Gemini", false)
        addProvider(config.cloudApisEnabled && config.cerebrasEnabled, config.cerebrasSelectedModels, config.cerebrasModel, CustomProviderConfig.PREFIX_CEREBRAS, "Cerebras", false)
        addProvider(config.sarvamAvailable, config.sarvamSelectedModels, config.sarvamModel, CustomProviderConfig.PREFIX_SARVAM, "Sarvam", false)
        addProvider(config.cloudApisEnabled && config.xAiEnabled, config.xAiSelectedModels, config.xAiModel, CustomProviderConfig.PREFIX_XAI, "xAI", false)
        addProvider(config.cloudApisEnabled && config.vercelEnabled, config.vercelSelectedModels, config.vercelModel, CustomProviderConfig.PREFIX_VERCEL, "Vercel AI Gateway", false)
        addProvider(config.cloudApisEnabled && config.neonEnabled, config.neonSelectedModels, config.neonModel, CustomProviderConfig.PREFIX_NEON, "Neon AI Gateway", false)
        addProvider(config.cloudApisEnabled && config.groqEnabled, config.groqSelectedModels, config.groqModel, CustomProviderConfig.PREFIX_GROQ, "Groq", false)
        addProvider(config.cloudApisEnabled && config.togetherEnabled, config.togetherSelectedModels, config.togetherModel, CustomProviderConfig.PREFIX_TOGETHER, "Together AI", false)
        addProvider(config.cloudApisEnabled && config.enclaveEnabled, config.enclaveSelectedModels, config.enclaveModel, CustomProviderConfig.PREFIX_ENCLAVE, "Enclave", false)
        addProvider(config.cloudApisEnabled && config.experientialEnabled, config.experientialSelectedModels, config.experientialModel, CustomProviderConfig.PREFIX_EXPERIENTIAL, "Experiential Labs", false)
        addProvider(config.cloudApisEnabled && config.coniferEnabled, config.coniferSelectedModels, config.coniferModel, CustomProviderConfig.PREFIX_CONIFER, "Conifer Gateway", false)
        addProvider(config.cloudApisEnabled && config.trustedRouterEnabled, config.trustedRouterSelectedModels, config.trustedRouterModel, CustomProviderConfig.PREFIX_TRUSTEDROUTER, "TrustedRouter", false)
        addProvider(config.cloudApisEnabled && config.aiApiNetworkEnabled, config.aiApiNetworkSelectedModels, config.aiApiNetworkModel, CustomProviderConfig.PREFIX_AIAPI_NETWORK, "AI API (aiapi.network)", false)
        addProvider(config.cloudApisEnabled && config.tensorxEnabled, config.tensorxSelectedModels, config.tensorxModel, CustomProviderConfig.PREFIX_TENSORX, "TensorX", false)
        addProvider(config.cloudApisEnabled && config.mistralEnabled, config.mistralSelectedModels, config.mistralModel, CustomProviderConfig.PREFIX_MISTRAL, "Mistral", false)
        addProvider(config.cloudApisEnabled && config.cloudflareEnabled, config.cloudflareSelectedModels, config.cloudflareModel, CustomProviderConfig.PREFIX_CLOUDFLARE, "Cloudflare Workers AI", false)
        addProvider(config.ollamaEnabled, config.ollamaSelectedModels, config.ollamaModel, CustomProviderConfig.PREFIX_OLLAMA, "Ollama", true)
        addProvider(config.openAiCompatibleEnabled, config.openAiCompatibleSelectedModels, config.openAiCompatibleModel, CustomProviderConfig.PREFIX_OPENAI_COMPATIBLE, "OpenAI-compatible", true)
    }

    private fun modelIds(selected: String, manual: String): List<String> =
        (listOf(manual.trim()) + selected.lineSequence().map(String::trim))
            .filter(String::isNotEmpty).distinct()
}
