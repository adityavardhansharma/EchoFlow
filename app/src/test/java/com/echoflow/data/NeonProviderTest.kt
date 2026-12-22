package com.echoflow.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.ui.CustomProviderModelCatalog
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NeonProviderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val host = "br-winter-pond-aptw82ef-api.ai.c-2.us-east-2.aws.neon.tech"
    private val params = InferenceParams(temperature = 0.7f, topK = 40, topP = 0.9f, maxTokens = 1000)

    private val config = SettingsRepository(context).getCustomProviderConfigDirect().copy(
        cloudApisEnabled = true,
        neonEnabled = true,
        neonApiKey = "nt_live_key",
        neonGatewayUrl = "https://$host",
        neonModel = "claude-sonnet-5-5",
        neonSelectedModels = "claude-sonnet-5-5\ngpt-6-luna",
    )

    private val requests = mutableListOf<Request>()
    private val bodies = mutableListOf<JSONObject>()

    /** Answers each request with the next of [replies], keeping what was sent. */
    private fun service(vararg replies: String, code: Int = 200, type: String = "text/event-stream"): CustomProviderService {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            request.body?.let { body -> bodies += JSONObject(Buffer().also(body::writeTo).readUtf8()) }
            val reply = replies[requests.size]
            requests += request
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .body(reply.toResponseBody(type.toMediaType())).build()
        }.build()
        return CustomProviderService(client = client)
    }

    private fun sse(vararg data: String) = data.joinToString("") { "data: $it\n\n" }

    private fun sampling(model: String, baseUrl: String = NeonGateway.chatBaseUrl(host)): Set<String> {
        val payload = mutableMapOf<String, Any>("temperature" to 0.7f, "top_p" to 0.9f)
        NeonGateway.adaptParams(payload, baseUrl, model)
        return payload.keys
    }

    @Test fun `the gateway host is read from whatever was pasted`() {
        assertEquals(host, NeonGateway.host(" https://$host/ "))
        assertEquals(host, NeonGateway.host("https://$host/openai/v1"))
        assertEquals(host, NeonGateway.host("NEON_AI_GATEWAY_BASE_URL=\"https://$host\""))
        assertEquals(host, NeonGateway.host(host))
    }

    @Test fun `other hosts are refused so the token stays with Neon`() {
        assertNull(NeonGateway.host(""))
        assertNull(NeonGateway.host("https://api.example.com/v1"))
        assertNull(NeonGateway.host("https://$host.example.com"))
        assertNull(NeonGateway.host("postgresql://user:pw@ep-cool-sun-123.us-east-2.aws.neon.tech/neondb"))
    }

    @Test fun `settings survive a restart with the URL cleaned up`() {
        SettingsRepository(context).saveCustomProviderConfig(
            config.copy(neonApiKey = " nt_live_key ", neonGatewayUrl = "https://$host/v1/", neonVisionModels = "gpt-6-luna"),
        )
        val restored = SettingsRepository(context).getCustomProviderConfigDirect()
        assertTrue(restored.neonEnabled)
        assertEquals("nt_live_key", restored.neonApiKey)
        assertEquals("https://$host", restored.neonGatewayUrl)
        assertEquals("claude-sonnet-5-5\ngpt-6-luna", restored.neonSelectedModels)
        assertEquals("gpt-6-luna", restored.neonVisionModels)
    }

    @Test fun `selected models surface under the Neon group only while it is on`() {
        val entries = CustomProviderModelCatalog.entries(config)
        assertEquals(listOf("custom/neon/claude-sonnet-5-5", "custom/neon/gpt-6-luna"), entries.map { it.id })
        assertTrue(entries.all { it.group == "Neon AI Gateway" && !it.isLocalLike })
        assertTrue(CustomProviderModelCatalog.entries(config.copy(neonEnabled = false)).isEmpty())
        assertNull(CustomProviderRouting.disabledMessage("neon", config))
        assertEquals(
            "Neon AI Gateway is turned off. Turn it on in Settings → Custom or choose another model.",
            CustomProviderRouting.disabledMessage("neon", config.copy(neonEnabled = false)),
        )
    }

    @Test fun `only GPT and Codex models use Responses`() {
        listOf("gpt-6-astra", "gpt-5-3-codex", "databricks-gpt-5-5-pro").forEach { assertTrue(it, NeonGateway.usesResponses(it)) }
        listOf("gpt-oss-120b", "claude-opus-5-5", "gemini-4-neon", "kimi-k3").forEach { assertFalse(it, NeonGateway.usesResponses(it)) }
    }

    @Test fun `sampling goes only to models that take it`() {
        val both = setOf("temperature", "top_p")
        listOf("gemini-3-flash", "gemini-3-5-flash-lite", "gpt-5-4-mini", "gpt-5-3-codex", "glm-5-3", "gpt-oss-20b")
            .forEach { assertEquals(it, both, sampling(it)) }
        listOf("gemini-3-6-flash", "gemini-4-argon", "gemini-helium", "gpt-5-5-pro", "gpt-6-luna", "claude-opus-4-7", "databricks-claude-fable-5-2")
            .forEach { assertEquals(it, emptySet<String>(), sampling(it)) }
        assertEquals(setOf("temperature"), sampling("claude-sonnet-4-6"))
        assertEquals("other hosts are untouched", both, sampling("gpt-6-luna", "https://api.x.ai/v1"))
    }

    @Test fun `fetching keeps callable chat models and notes which take images`() = runTest {
        fun entry(id: String, input: String, output: String = "\"text\"", enabled: Boolean = true) =
            """{"id":"$id","enabled":$enabled,"architecture":{"input_modalities":[$input],"output_modalities":[$output]}}"""
        val service = service(
            """{"object":"list","data":[
                ${entry("gpt-6-luna", "\"text\",\"image\"", "\"text\",\"image\"")},
                ${entry("glm-5-3", "\"text\"")},
                ${entry("kimi-k3", "\"text\",\"image\"", enabled = false)},
                ${entry("gemini-3-pro-image", "\"text\",\"image\"", "\"text\",\"image\"")},
                ${entry("qwen3-embedding-0-6b", "\"text\"", "\"embeddings\"")}]}""",
            type = "application/json",
        )
        val result = service.fetchModels(CustomModelProvider.Neon, baseUrl = "https://$host", apiKey = " nt_live_key ")
        assertEquals("https://$host/v1/models", requests.single().url.toString())
        assertEquals("Bearer nt_live_key", requests.single().header("Authorization"))
        assertTrue(result.ok)
        assertEquals("gpt-6-luna\nglm-5-3", result.message)
        assertEquals(listOf("gpt-6-luna"), result.visionModels)

        val fetched = config.copy(neonModels = result.message, neonVisionModels = "gpt-6-luna")
        assertTrue(CustomProviderRouting.imagesAllowed("neon", "gpt-6-luna", fetched))
        assertFalse(CustomProviderRouting.imagesAllowed("neon", "glm-5-3", fetched))
        assertTrue("typed by hand", CustomProviderRouting.imagesAllowed("neon", "kimi-k3", fetched))
    }

    @Test fun `an account without credits is told so`() = runTest {
        val service = service("""{"data":[{"id":"kimi-k3","enabled":false}]}""", type = "application/json")
        val result = service.fetchModels(CustomModelProvider.Neon, baseUrl = "https://$host", apiKey = "k")
        assertFalse(result.ok)
        assertTrue(result.message, "Buy AI Gateway credits" in result.message)
    }

    @Test fun `a bad URL sends nothing`() = runTest {
        val result = service().fetchModels(CustomModelProvider.Neon, baseUrl = "https://api.example.com", apiKey = "k")
        assertFalse(result.ok)
        assertEquals(NeonGateway.URL_ERROR, result.message)
        assertTrue(requests.isEmpty())
    }

    @Test fun `errors keep the reason Neon gives`() {
        assertEquals(
            "Neon AI Gateway: credential not authorized for this branch",
            NeonGateway.errorMessage(403, """{"error":{"message":"credential not authorized for this branch"}}"""),
        )
        assertEquals(
            "Neon AI Gateway: Add credits to continue.",
            NeonGateway.errorMessage(429, """{"error_code":"REQUEST_LIMIT_EXCEEDED","message":"Add credits to continue."}"""),
        )
        assertTrue("credits" in NeonGateway.errorMessage(403, """{"message":"Not enabled","unavailable_reason":"paid_plan_required"}"""))
        assertEquals("Neon AI Gateway returned HTTP 502.", NeonGateway.errorMessage(502, "<html>"))
    }

    @Test fun `Claude chats on chat completions and block content still reads as text`() = runTest {
        val service = service(
            sse(
                """{"choices":[{"delta":{"content":[{"type":"reasoning","summary":[{"type":"summary_text","text":"Hmm"}]}]}}]}""",
                """{"choices":[{"delta":{"content":[{"type":"text","text":"Hel"}]}}]}""",
                """{"choices":[{"delta":{"content":"lo"}}]}""",
                """{"choices":[{"delta":{"content":null}}]}""",
            ),
        )
        val chunks = CustomProviderFlowRouter(service).stream("neon", config, "claude-opus-5-5", emptyList(), "", params).toList()
        assertEquals("https://$host/v1/chat/completions", requests.single().url.toString())
        assertFalse(bodies.single().has("temperature"))
        assertEquals(listOf(StreamChunk.Reasoning("Hmm"), StreamChunk.Content("Hel"), StreamChunk.Content("lo")), chunks)
    }

    @Test fun `a GPT tool loop resends the conversation because Neon stores nothing`() = runTest {
        val service = service(
            sse(
                """{"type":"response.created","response":{"id":"r1"}}""",
                """{"type":"response.output_item.done","item":{"id":"rs1","type":"reasoning","summary":[],"encrypted_content":"sealed","status":null}}""",
                """{"type":"response.output_item.added","item":{"id":"f1","type":"function_call","call_id":"c1","name":"web_search","arguments":""}}""",
                """{"type":"response.function_call_arguments.done","item_id":"f1","arguments":"{\"query\":\"neon\"}"}""",
                """{"type":"response.output_item.done","item":{"id":"f1","type":"function_call","call_id":"c1","name":"web_search","arguments":"{\"query\":\"neon\"}","status":"completed"}}""",
            ),
            sse("""{"type":"response.output_text.delta","delta":"Done"}"""),
        )
        val searches = mutableListOf<String>()
        val chunks = CustomProviderFlowRouter(service).streamWithTools(
            "neon", config, "gpt-6-luna",
            listOf(ChatMessage(id = "m", chatId = "c", role = "user", content = "hi", createdAt = 0)), "", params,
        ) { query -> searches += query; emptyList() }.toList()

        assertEquals(listOf("neon"), searches)
        assertTrue(chunks.contains(StreamChunk.Content("Done")))
        assertTrue(requests.all { it.url.toString() == "https://$host/openai/v1/responses" })
        bodies.forEach { body ->
            assertFalse(body.getBoolean("store"))
            assertFalse(body.has("previous_response_id"))
            assertFalse(body.has("temperature"))
            assertEquals("reasoning.encrypted_content", body.getJSONArray("include").getString(0))
        }
        val input = bodies.last().getJSONArray("input")
        assertEquals(4, input.length())
        assertEquals("hi", input.getJSONObject(0).getString("content"))
        assertEquals("sealed", input.getJSONObject(1).getString("encrypted_content"))
        assertFalse(input.getJSONObject(1).has("id"))
        assertEquals("function_call", input.getJSONObject(2).getString("type"))
        assertEquals("function_call_output", input.getJSONObject(3).getString("type"))
        assertEquals("c1", input.getJSONObject(3).getString("call_id"))
    }

    @Test fun `a Gemini tool call goes back with its thought signature`() = runTest {
        val service = service(
            sse("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","thoughtSignature":"signed","function":{"name":"web_search","arguments":"{\"query\":\"neon\"}"}}]}}]}"""),
            sse("""{"choices":[{"delta":{"content":"Done"}}]}"""),
        )
        CustomProviderFlowRouter(service).streamWithTools("neon", config, "gemini-4-neon", emptyList(), "", params) { emptyList() }.toList()
        val call = bodies.last().getJSONArray("messages").getJSONObject(0).getJSONArray("tool_calls").getJSONObject(0)
        assertEquals("signed", call.getString("thoughtSignature"))
        assertEquals("c1", call.getString("id"))
        assertFalse(call.has("index"))
    }
}
