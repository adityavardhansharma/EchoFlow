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
class TrustedRouterProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sonnet = "anthropic/claude-sonnet-5.6"
    private val glm = "z-ai/glm-5.3"

    private val config = SettingsRepository(context).getCustomProviderConfigDirect().copy(
        cloudApisEnabled = true,
        trustedRouterEnabled = true,
        trustedRouterApiKey = "sk-tr-key",
        trustedRouterModel = sonnet,
        trustedRouterSelectedModels = "$sonnet\n$glm",
        trustedRouterModels = "",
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

    private fun sampling(model: String, baseUrl: String = CustomProviderConfig.TRUSTEDROUTER_BASE_URL): Set<String> {
        val payload = mutableMapOf<String, Any>("temperature" to 0.7f, "top_p" to 0.9f, "max_tokens" to 512)
        CustomProviderCapabilities.dropTrustedRouterSampling(payload, baseUrl, model)
        return payload.keys.toSet()
    }

    @Test fun `selected models surface once and hide when switched off`() {
        val entries = CustomProviderModelCatalog.entries(config)
        assertEquals(listOf("custom/trustedrouter/$sonnet", "custom/trustedrouter/$glm"), entries.map { it.id })
        assertTrue(entries.all { it.group == "TrustedRouter" && !it.isLocalLike })
        assertTrue(CustomProviderModelCatalog.entries(config.copy(trustedRouterEnabled = false)).isEmpty())
        assertTrue(CustomProviderModelCatalog.entries(config.copy(cloudApisEnabled = false)).isEmpty())
    }

    @Test fun `settings round trip through a recreated repository`() {
        SettingsRepository(context).saveCustomProviderConfig(config.copy(trustedRouterApiKey = "  sk-tr-key  "))
        val restored = SettingsRepository(context).getCustomProviderConfigDirect()
        assertTrue(restored.trustedRouterEnabled)
        assertEquals("sk-tr-key", restored.trustedRouterApiKey)
        assertEquals(sonnet, restored.trustedRouterModel)
        assertEquals("$sonnet\n$glm", restored.trustedRouterSelectedModels)
    }

    @Test fun `a picked model keeps its lab slash, takes images and is gated by the switch`() {
        val picked = "custom/trustedrouter/$sonnet"
        assertEquals("trustedrouter", CustomProviderRouting.providerFor(picked))
        assertEquals(sonnet, CustomProviderRouting.requestModel("trustedrouter", picked))
        assertTrue(CustomProviderRouting.imagesAllowed("trustedrouter", sonnet, config))
        assertNull(CustomProviderRouting.disabledMessage("trustedrouter", config))
        assertEquals(
            "TrustedRouter is turned off. Turn it on in Settings → Custom or choose another model.",
            CustomProviderRouting.disabledMessage("trustedrouter", config.copy(trustedRouterEnabled = false)),
        )
    }

    @Test fun `Fetch checks the key, then reads the public list without it`() = runTest {
        val service = service { 200 to if (it.url.encodedPath == "/v1/key") """{"data":{}}""" else """{"data":[{"id":"$sonnet"},{"id":"$glm"}]}""" }
        val result = service.fetchModels(CustomModelProvider.TrustedRouter, apiKey = " sk-tr-key ")
        assertTrue(result.ok)
        assertEquals("$sonnet\n$glm", result.message)
        assertEquals(
            listOf(
                "https://api.trustedrouter.com/v1/key" to "Bearer sk-tr-key",
                "https://api.trustedrouter.com/v1/models?output_modalities=text&view=compact" to null,
            ),
            requests.map { it.url.toString() to it.header("Authorization") },
        )
    }

    @Test fun `Fetch reports a rejected key instead of the public list`() = runTest {
        val result = service { 401 to """{"error":{"message":"bad key"}}""" }.fetchModels(CustomModelProvider.TrustedRouter, apiKey = "nope")
        assertFalse(result.ok)
        assertEquals("TrustedRouter rejected the API key or request.", result.message)
        assertEquals(1, requests.size)
    }

    @Test fun `a failed model list says why, and is still asked for without the key`() = runTest {
        val service = service { if (it.url.encodedPath == "/v1/key") 200 to """{"data":{}}""" else 429 to """{"error":{"message":"Too many requests. Try again in a minute."}}""" }
        val result = service.fetchModels(CustomModelProvider.TrustedRouter, apiKey = "sk-tr-key")
        assertFalse(result.ok)
        assertEquals("Too many requests. Try again in a minute.", result.message)
        assertNull(requests.last().header("Authorization"))
    }

    /** Fetches in Settings, saves [change] while the model list is on its way, and returns the message and what is saved after it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun fetchWhileSaving(change: CustomProviderConfig): Pair<String?, CustomProviderConfig> {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val repository = SettingsRepository(context).apply { saveCustomProviderConfig(config) }
            val viewModel = settingsViewModel(repository, service {
                if (it.url.encodedPath == "/v1/models") repository.saveCustomProviderConfig(change)
                200 to """{"data":[{"id":"$glm"}]}"""
            })
            viewModel.fetchCustomProviderModels(CustomModelProvider.TrustedRouter, config)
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
        val (message, saved) = fetchWhileSaving(config.copy(trustedRouterEnabled = false, coniferApiKey = "conifer-key"))
        assertEquals("Fetched 1 models.", message)
        assertEquals(glm, saved.trustedRouterModels)
        assertFalse(saved.trustedRouterEnabled)
        assertEquals("conifer-key", saved.coniferApiKey)
    }

    @Test fun `Fetch drops the models of a key that was replaced while it ran`() = runTest {
        val (message, saved) = fetchWhileSaving(config.copy(trustedRouterApiKey = "sk-tr-new"))
        assertEquals("The TrustedRouter key changed during the fetch. Fetch the models again.", message)
        assertEquals("sk-tr-new", saved.trustedRouterApiKey)
        assertEquals("", saved.trustedRouterModels)
    }

    @Test fun `chat goes to TrustedRouter with its own key`() = runTest {
        val service = service { 200 to "data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\ndata: [DONE]\n\n" }
        val withOtherKeys = config.copy(openAiApiKey = "openai-key", coniferApiKey = "conifer-key")
        val chunks = CustomProviderFlowRouter(service).stream("trustedrouter", withOtherKeys, glm, emptyList(), "Hello", InferenceParams(0.7f, 40, 0.9f, 512)).toList()
        assertEquals(listOf("Hi"), chunks.filterIsInstance<StreamChunk.Content>().map { it.text })
        assertEquals("https://api.trustedrouter.com/v1/chat/completions", requests.single().url.toString())
        assertEquals("Bearer sk-tr-key", requests.single().header("Authorization"))
    }

    @Test fun `sampling is dropped only for models that do not list it, and only on TrustedRouter`() {
        val all = setOf("temperature", "top_p", "max_tokens")
        assertEquals(setOf("max_tokens"), sampling(sonnet))
        assertEquals(setOf("max_tokens"), sampling("openai/gpt-6.2-sol"))
        assertEquals(setOf("max_tokens"), sampling("trustedrouter/auto"))
        assertEquals(all, sampling("anthropic/claude-sonnet-4.6"))
        assertEquals(all, sampling("openai/gpt-4.1"))
        assertEquals(all, sampling("openai/gpt-oss-120b"))
        assertEquals(all, sampling(glm))
        assertEquals(all, sampling(sonnet, "http://localhost:1234/v1"))
    }
}
