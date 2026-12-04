package com.echoflow.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.ui.CustomProviderModelCatalog
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TensorXProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    // Start from the saved defaults so the test names only the fields it cares about.
    private val config = SettingsRepository(context).getCustomProviderConfigDirect().copy(
        cloudApisEnabled = true,
        tensorxEnabled = true,
        tensorxApiKey = "tx_key",
        tensorxModel = "deepseek/deepseek-v4-flash-0731",
        tensorxSelectedModels = "deepseek/deepseek-v4-flash-0731\nz-ai/glm-5.3",
    )

    @Test fun `selected TensorX models surface once under the TensorX group`() {
        val entries = CustomProviderModelCatalog.entries(config)
        assertEquals(listOf("custom/tensorx/deepseek/deepseek-v4-flash-0731", "custom/tensorx/z-ai/glm-5.3"), entries.map { it.id })
        assertTrue(entries.all { it.group == "TensorX" && !it.isLocalLike })
    }

    @Test fun `TensorX models stay hidden when the brand or cloud APIs are off`() {
        assertTrue(CustomProviderModelCatalog.entries(config.copy(tensorxEnabled = false)).isEmpty())
        assertTrue(CustomProviderModelCatalog.entries(config.copy(cloudApisEnabled = false)).isEmpty())
    }

    @Test fun `TensorX points at its OpenAI-compatible API with native tools`() {
        assertEquals("https://api.tensorx.ai/v1", CustomProviderConfig.TENSORX_BASE_URL)
        assertTrue(CustomProviderCapabilities.hasNativeToolCalling("tensorx"))
    }

    @Test fun `a TensorX model keeps its lab slash in the API model id`() {
        val picked = "custom/tensorx/deepseek/deepseek-v4-flash-0731"
        assertEquals("tensorx", CustomProviderRouting.providerFor(picked))
        assertEquals("deepseek/deepseek-v4-flash-0731", CustomProviderRouting.requestModel("tensorx", picked))
    }

    @Test fun `TensorX takes images only on vision models and is gated by its switch`() {
        assertFalse(CustomProviderRouting.imagesAllowed("tensorx", "deepseek/deepseek-v4-flash-0731", config))
        assertTrue(CustomProviderRouting.imagesAllowed("tensorx", "qwen/qwen3-vl-235b", config))
        assertNull(CustomProviderRouting.disabledMessage("tensorx", config))
        assertEquals(
            "TensorX is turned off. Turn it on in Settings → Custom or choose another model.",
            CustomProviderRouting.disabledMessage("tensorx", config.copy(tensorxEnabled = false)),
        )
    }

    @Test fun `Fetch models lists every TensorX chat model from v1 models with the bearer key`() = runTest {
        var url = ""
        var auth = ""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            url = request.url.toString()
            auth = request.header("Authorization").orEmpty()
            val body = """{"object":"list","data":[
                {"id":"deepseek/deepseek-v4-flash-0731"},{"id":"z-ai/glm-5.3"},
                {"id":"qwen/qwen3-embedding-8b"},{"id":"bge-reranker-v3"},{"id":"openai/whisper-large-v3"}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = CustomProviderService(client = client).fetchModels(CustomModelProvider.TensorX, apiKey = " tx_key ")
        assertEquals("https://api.tensorx.ai/v1/models", url)
        assertEquals("Bearer tx_key", auth)
        assertTrue(result.ok)
        assertEquals("deepseek/deepseek-v4-flash-0731\nz-ai/glm-5.3", result.message)
    }
}
