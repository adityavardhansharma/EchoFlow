package com.echoflow.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll

internal class CustomProviderFlowRouter(private val service: CustomProviderService) {
    fun stream(provider: String?, config: CustomProviderConfig, model: String, history: List<ChatMessage>, prompt: String, params: InferenceParams): Flow<StreamChunk> =
        refuseIfDisabled(provider, config) ?: when (provider) {
        "openai" -> service.streamOpenAi(config.openAiApiKey, model, history, prompt, params)
        "claude" -> service.streamClaude(config.claudeApiKey, model, history, prompt, params)
        "gemini" -> service.streamGemini(config.geminiApiKey, model, history, prompt, params)
        "cerebras" -> service.streamCerebras(config.cerebrasApiKey, model, history, prompt, params)
        "sarvam" -> service.streamOpenAiCompatible(CustomProviderConfig.sarvamBaseUrl(model), config.sarvamApiKey, model, sarvamHistory(model, history), prompt, params)
        "xai" -> service.streamOpenAiCompatible("https://api.x.ai/v1", config.xAiApiKey, model, history, prompt, params)
        "vercel" -> service.streamOpenAiCompatible(CustomProviderConfig.VERCEL_BASE_URL, config.vercelApiKey, model, history, prompt, params)
        "neon" -> neon(config) { host ->
            if (NeonGateway.usesResponses(model)) service.streamOpenAi(config.neonApiKey, model, history, prompt, params, NeonGateway.responsesEndpoint(host))
            else service.streamOpenAiCompatible(NeonGateway.chatBaseUrl(host), config.neonApiKey, model, history, prompt, params)
        }
        "groq" -> service.streamOpenAiCompatible(CustomProviderConfig.GROQ_BASE_URL, config.groqApiKey, model, history, prompt, params)
        "together" -> service.streamOpenAiCompatible(CustomProviderConfig.TOGETHER_BASE_URL, config.togetherApiKey, model, history, prompt, params)
        "enclave" -> service.streamOpenAiCompatible(CustomProviderConfig.ENCLAVE_BASE_URL, config.enclaveApiKey, model, history, prompt, params)
        "experiential" -> service.streamOpenAiCompatible(CustomProviderConfig.EXPERIENTIAL_BASE_URL, config.experientialApiKey, model, history, prompt, params)
        "conifer" -> service.streamOpenAiCompatible(CustomProviderConfig.CONIFER_BASE_URL, config.coniferApiKey, model, history, prompt, params)
        "trustedrouter" -> service.streamOpenAiCompatible(CustomProviderConfig.TRUSTEDROUTER_BASE_URL, config.trustedRouterApiKey, model, history, prompt, params)
        "aiapi-network" -> service.streamOpenAiCompatible(CustomProviderConfig.AIAPI_NETWORK_BASE_URL, config.aiApiNetworkApiKey, model, history, prompt, params)
        "tensorx" -> service.streamOpenAiCompatible(CustomProviderConfig.TENSORX_BASE_URL, config.tensorxApiKey, model, history, prompt, params)
        "mistral" -> service.streamOpenAiCompatible(CustomProviderConfig.MISTRAL_BASE_URL, config.mistralApiKey, model, history, prompt, params)
        "cloudflare" -> flow {
            if (config.cloudflareAccountId.isBlank()) error("Cloudflare account ID is missing. Add it under Settings → Custom → Cloudflare Workers AI.")
            emitAll(service.streamOpenAiCompatible(config.cloudflareBaseUrl, config.cloudflareApiKey, model, history, prompt, params))
        }
        "ollama" -> service.streamOllama(config.ollamaBaseUrl, model, history, prompt, params)
        "openai-compatible" -> service.streamOpenAiCompatible(config.openAiBaseUrl, config.openAiCompatibleApiKey, model, history, prompt, params)
        else -> flow { throw Exception("Unknown custom endpoint provider.") }
    }

    fun streamWithTools(provider: String?, config: CustomProviderConfig, model: String, history: List<ChatMessage>, prompt: String, params: InferenceParams, search: suspend (String) -> List<SearchSource>): Flow<StreamChunk> =
        refuseIfDisabled(provider, config) ?: when (provider) {
        "openai" -> service.streamOpenAiResponsesTools(config.openAiApiKey, model, history, prompt, params, search)
        "cerebras" -> service.streamOpenAiTools("https://api.cerebras.ai/v1", config.cerebrasApiKey, model, history, prompt, params, search)
        "sarvam" -> service.streamOpenAiTools(CustomProviderConfig.sarvamBaseUrl(model), config.sarvamApiKey, model, sarvamHistory(model, history), prompt, params, search)
        "xai" -> service.streamOpenAiTools("https://api.x.ai/v1", config.xAiApiKey, model, history, prompt, params, search)
        "vercel" -> service.streamOpenAiTools(CustomProviderConfig.VERCEL_BASE_URL, config.vercelApiKey, model, history, prompt, params, search)
        "neon" -> neon(config) { host ->
            if (NeonGateway.usesResponses(model)) service.streamOpenAiResponsesTools(config.neonApiKey, model, history, prompt, params, search, NeonGateway.responsesEndpoint(host))
            else service.streamOpenAiTools(NeonGateway.chatBaseUrl(host), config.neonApiKey, model, history, prompt, params, search)
        }
        "groq" -> service.streamOpenAiTools(CustomProviderConfig.GROQ_BASE_URL, config.groqApiKey, model, history, prompt, params, search)
        "together" -> service.streamOpenAiTools(CustomProviderConfig.TOGETHER_BASE_URL, config.togetherApiKey, model, history, prompt, params, search)
        "experiential" -> service.streamOpenAiTools(CustomProviderConfig.EXPERIENTIAL_BASE_URL, config.experientialApiKey, model, history, prompt, params, search)
        "conifer" -> service.streamOpenAiTools(CustomProviderConfig.CONIFER_BASE_URL, config.coniferApiKey, model, history, prompt, params, search)
        "trustedrouter" -> service.streamOpenAiTools(CustomProviderConfig.TRUSTEDROUTER_BASE_URL, config.trustedRouterApiKey, model, history, prompt, params, search)
        "aiapi-network" -> service.streamOpenAiTools(CustomProviderConfig.AIAPI_NETWORK_BASE_URL, config.aiApiNetworkApiKey, model, history, prompt, params, search)
        "tensorx" -> service.streamOpenAiTools(CustomProviderConfig.TENSORX_BASE_URL, config.tensorxApiKey, model, history, prompt, params, search)
        "mistral" -> service.streamOpenAiTools(CustomProviderConfig.MISTRAL_BASE_URL, config.mistralApiKey, model, history, prompt, params, search)
        // Workers AI supports tool calls on only a few models, and Enclave doesn't document tool
        // calling, so both keep the plain stream.
        "openai-compatible" -> service.streamOpenAiTools(config.openAiBaseUrl, config.openAiCompatibleApiKey, model, history, prompt, params, search)
        "ollama" -> service.streamOllamaTools(config.ollamaBaseUrl, model, history, prompt, params, search)
        "claude" -> service.streamClaudeTools(config.claudeApiKey, model, history, prompt, params, search)
        "gemini" -> service.streamGeminiTools(config.geminiApiKey, model, history, prompt, params, search)
        else -> stream(provider, config, model, history, prompt, params)
    }

    /** Neon needs both the token and the branch's own gateway host before anything can be sent. */
    private fun neon(config: CustomProviderConfig, stream: (host: String) -> Flow<StreamChunk>): Flow<StreamChunk> = flow {
        if (config.neonApiKey.isBlank()) error("Neon AI Gateway token is missing. Add it under Settings → Custom → Neon AI Gateway.")
        val host = NeonGateway.host(config.neonGatewayUrl)
            ?: error("Neon AI Gateway URL is missing or isn't valid. Add it under Settings → Custom → Neon AI Gateway.")
        emitAll(stream(host))
    }

    /** A turned-off provider never gets the conversation, whoever asks (chat or a schedule). */
    private fun refuseIfDisabled(provider: String?, config: CustomProviderConfig): Flow<StreamChunk>? =
        CustomProviderRouting.disabledMessage(provider, config)?.let { message -> flow { error(message) } }

    /** Schedules and other callers skip ChatViewModel, so the same history rules apply here. */
    private fun sarvamHistory(model: String, history: List<ChatMessage>): List<ChatMessage> =
        LocalLlmPrompting.historyForSarvam(history, model.trim() in CustomProviderConfig.SARVAM_VISION_MODELS)
}
