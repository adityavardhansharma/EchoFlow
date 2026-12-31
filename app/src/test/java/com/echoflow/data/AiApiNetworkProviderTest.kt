package com.echoflow.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.ui.CustomProviderModelCatalog
import com.echoflow.ui.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class AiApiNetworkProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val terra = "gpt-6.1-terra"
    private val flash = "deepseek-v4.1-flash"

    private val config = SettingsRepository(context).getCustomProviderConfigDirect().copy(
        cloudApisEnabled = true,
        aiApiNetworkEnabled = true,
        aiApiNetworkApiKey = "aiapi_key",
        aiApiNetworkModel = terra,
        aiApiNetworkSelectedModels = "$terra\n$flash",
        aiApiNetworkModels = "",
    )

    private val requests = mutableListOf<Request>()

    private fun service(answer: (Request) -> Pair<Int, String>) = CustomProviderService(
        client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            val (code, body) = answer(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Reply")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build(),
    )

    private fun sampling(model: String, baseUrl: String = CustomProviderConfig.AIAPI_NETWORK_BASE_URL): Set<String> {
        val payload = mutableMapOf<String, Any>("temperature" to 0.7f, "top_p" to 0.9f, "max_tokens" to 512)
        CustomProviderCapabilities.dropAiApiNetworkSampling(payload, baseUrl, model)
        return payload.keys.toSet()
    }

    @Test fun `selected models surface once and hide when switched off`() {
        val entries = CustomProviderModelCatalog.entries(config)
        assertEquals(listOf("custom/aiapi-network/$terra", "custom/aiapi-network/$flash"), entries.map { it.id })
        assertTrue(entries.all { it.group == "AI API (aiapi.network)" && !it.isLocalLike })
        assertTrue(CustomProviderModelCatalog.entries(config.copy(aiApiNetworkEnabled = false)).isEmpty())
        assertTrue(CustomProviderModelCatalog.entries(config.copy(cloudApisEnabled = false)).isEmpty())
    }

    @Test fun `settings round trip through a recreated repository`() {
        SettingsRepository(context).saveCustomProviderConfig(config.copy(aiApiNetworkApiKey = "  aiapi_key  "))
        val restored = SettingsRepository(context).getCustomProviderConfigDirect()
        assertTrue(restored.aiApiNetworkEnabled)
        assertEquals("aiapi_key", restored.aiApiNetworkApiKey)
        assertEquals(terra, restored.aiApiNetworkModel)
        assertEquals("$terra\n$flash", restored.aiApiNetworkSelectedModels)
    }

    @Test fun `a picked model takes images and is gated by the switch`() {
        val picked = "custom/aiapi-network/$terra"
        assertEquals("aiapi-network", CustomProviderRouting.providerFor(picked))
        assertEquals(terra, CustomProviderRouting.requestModel("aiapi-network", picked))
        assertTrue(CustomProviderRouting.imagesAllowed("aiapi-network", terra, config))
        assertNull(CustomProviderRouting.disabledMessage("aiapi-network", config))
        assertEquals(
            "AI API (aiapi.network) is turned off. Turn it on in Settings → Custom or choose another model.",
            CustomProviderRouting.disabledMessage("aiapi-network", config.copy(aiApiNetworkEnabled = false)),
        )
    }

    @Test fun `Fetch sends the key and keeps only the text models`() = runTest {
        val service = service { 200 to """{"data":[{"id":"$terra","type":"text"},{"id":"some-image-model","type":"image"},{"id":"$flash","type":"text"}]}""" }
        val result = service.fetchModels(CustomModelProvider.AiApiNetwork, apiKey = " aiapi_key ")
        assertTrue(result.ok)
        assertEquals("$terra\n$flash", result.message)
        assertEquals("https://api.aiapi.network/v1/models", requests.single().url.toString())
        assertEquals("Bearer aiapi_key", requests.single().header("Authorization"))
    }

    @Test fun `Fetch reports a rejected key`() = runTest {
        val result = service { 401 to """{"error":{"message":"bad key"}}""" }.fetchModels(CustomModelProvider.AiApiNetwork, apiKey = "nope")
        assertFalse(result.ok)
        assertEquals("AI API (aiapi.network) rejected the API key or request.", result.message)
    }

    /** Fetches in Settings, saves [change] while the model list is on its way, and returns the message and what is saved after it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun fetchWhileSaving(change: CustomProviderConfig): Pair<String?, CustomProviderConfig> {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val repository = SettingsRepository(context).apply { saveCustomProviderConfig(config) }
            val viewModel = settingsViewModel(repository, service {
                if (it.url.encodedPath == "/v1/models") repository.saveCustomProviderConfig(change)
                200 to """{"data":[{"id":"$flash","type":"text"}]}"""
            })
            viewModel.fetchCustomProviderModels(CustomModelProvider.AiApiNetwork, config)
            val message = viewModel.customProviderFetchMessage.first { it != null }
            return message to SettingsRepository(context).getCustomProviderConfigDirect()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun settingsViewModel(repository: SettingsRepository, service: CustomProviderService): SettingsViewModel {
        val localModels = object : LocalModelDao by dao<LocalModelDao>() {
            override suspend fun getAllLocalModelsSync() = emptyList<LocalModel>()
        }
        return SettingsViewModel(repository, dao(), localModels, ModelDownloadManager(context, localModels), dao(), dao(), dao(), dao(), dao(), dao())
            .also { ReflectionHelpers.setField(it, "customProviderService", service) }
    }

    private inline fun <reified T : Any> dao(): T = ReflectionHelpers.createDeepProxy(T::class.java)

    @Test fun `Fetch keeps settings that were saved while it ran`() = runTest {
        val (message, saved) = fetchWhileSaving(config.copy(aiApiNetworkEnabled = false, coniferApiKey = "conifer-key"))
        assertEquals("Fetched 1 models.", message)
        assertEquals(flash, saved.aiApiNetworkModels)
        assertFalse(saved.aiApiNetworkEnabled)
        assertEquals("conifer-key", saved.coniferApiKey)
    }

    @Test fun `Fetch drops the models of a key that was replaced while it ran`() = runTest {
        val (message, saved) = fetchWhileSaving(config.copy(aiApiNetworkApiKey = "aiapi_new"))
        assertEquals("The AI API (aiapi.network) key changed during the fetch. Fetch the models again.", message)
        assertEquals("aiapi_new", saved.aiApiNetworkApiKey)
        assertEquals("", saved.aiApiNetworkModels)
    }

    @Test fun `chat goes to AI API with its own key`() = runTest {
        val service = service { 200 to "data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\ndata: [DONE]\n\n" }
        val withOtherKeys = config.copy(openAiApiKey = "openai-key", coniferApiKey = "conifer-key")
        val chunks = CustomProviderFlowRouter(service).stream("aiapi-network", withOtherKeys, flash, emptyList(), "Hello", InferenceParams(0.7f, 40, 0.9f, 512)).toList()
        assertEquals(listOf("Hi"), chunks.filterIsInstance<StreamChunk.Content>().map { it.text })
        assertEquals("https://api.aiapi.network/v1/chat/completions", requests.single().url.toString())
        assertEquals("Bearer aiapi_key", requests.single().header("Authorization"))
    }

    @Test fun `sampling is dropped only for models that reject it, and only on AI API`() {
        val all = setOf("temperature", "top_p", "max_tokens")
        assertEquals(setOf("max_tokens"), sampling(terra))
        assertEquals(setOf("max_tokens"), sampling("claude-sonnet-5.6"))
        assertEquals(all, sampling("claude-sonnet-4.6"))
        assertEquals(all, sampling("gpt-oss-120b"))
        assertEquals(all, sampling(flash))
        assertEquals(all, sampling(terra, "http://localhost:1234/v1"))
    }

    @Test fun `web search goes to AI API as a tool call`() = runTest {
        val service = service {
            200 to if (requests.size == 1) {
                """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"web_search","arguments":"{\"query\":\"weather\"}"}}]},"finish_reason":"tool_calls"}]}""" + "\n\ndata: [DONE]\n\n"
            } else {
                """data: {"choices":[{"delta":{"content":"Sunny"}}]}""" + "\n\ndata: [DONE]\n\n"
            }
        }
        val queries = mutableListOf<String>()
        val chunks = CustomProviderFlowRouter(service).streamWithTools("aiapi-network", config, flash, emptyList(), "Hello", InferenceParams(0.7f, 40, 0.9f, 512)) { queries += it; emptyList() }.toList()
        assertEquals(listOf("weather"), queries)
        assertEquals("Sunny", chunks.filterIsInstance<StreamChunk.Content>().joinToString("") { it.text })
        assertEquals(listOf("https://api.aiapi.network/v1/chat/completions"), requests.map { it.url.toString() }.distinct())
        assertEquals(2, requests.size)
    }
}
