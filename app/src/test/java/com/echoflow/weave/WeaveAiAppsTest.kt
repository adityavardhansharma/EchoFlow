package com.echoflow.weave

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.echoflow.data.AppDatabase
import com.echoflow.weave.compose.render.Registry
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.runtime.AiReply
import com.echoflow.weave.runtime.AiRequest
import com.echoflow.weave.runtime.HiddenModel
import com.echoflow.weave.runtime.ModelLoop
import com.echoflow.weave.runtime.WeaveAppAi
import com.echoflow.weave.runtime.WeaveRuntime
import com.echoflow.weave.runtime.WeaveTools
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** End-to-end tests for self-contained `!ai` apps, local routing, continuations and `web.fetch`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeaveAiAppsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val runtime = WeaveRuntime(db, Registry.names)
    private val seenRequests = ArrayList<AiRequest>()
    private var aiHandler: suspend (AiRequest, (String) -> Unit) -> AiReply = { _, _ -> AiReply("ok", "cloud") }
    private var cloudAvailable = true
    private var aiReady = true

    private val model = object : HiddenModel {
        override suspend fun complete(systemPrompt: String, userText: String, timeoutMs: Long, onPartial: (String) -> Unit): String? = null
        override val available: Boolean get() = cloudAvailable
        override val aiAvailable: Boolean get() = aiReady
        override suspend fun completeAi(request: AiRequest, onPartial: (String) -> Unit): AiReply {
            seenRequests += request
            return aiHandler(request, onPartial)
        }
    }

    init {
        runtime.modelLoop = ModelLoop(runtime, model, mapOf("web.fetch" to WeaveTools.webFetch), { false }, { 4 })
    }

    @After fun close() { runtime.close(); db.close() }

    private fun idle() = repeat(6) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }

    private fun block(src: String) = runtime.controller(null, null, src.hashCode()).also {
        runBlocking { it.update(src, true, EvalContext()) }
        idle()
    }

    @Test fun `translate app runs self-contained ai stream and fires then without chat spam`() {
        aiHandler = { _, onPartial ->
            onPartial("Kon")
            onPartial("Konnichiwa")
            AiReply("Konnichiwa", "cloud")
        }
        val c = block(
            """
            @weave 1 id: translator title: "Translator"
            ${'$'}input = "Hello"
            ${'$'}out = null
            ${'$'}history = []
            root = Column [
              Button("Translate", onTap: !ai("Translate to Japanese: {${'$'}input}", into: ${'$'}out, stream: true, then: !push(${'$'}history, ${'$'}input)))
            ]
            """.trimIndent(),
        )
        c.fire(c.root()!!.children[0].args["onTap"]!!)
        idle()

        assertEquals(1, seenRequests.size)
        val out = c.session!!.state["out"] as WRec
        assertEquals(WStr("Konnichiwa"), out["value"])
        assertEquals(WStr("Konnichiwa"), out["text"])
        assertEquals(WBool.FALSE, out["loading"])
        assertEquals(WNull, out["error"])
        assertEquals(WStr("cloud"), out["engine"])
        assertEquals(WList(listOf(WStr("Hello"))), c.session!!.state["history"])
        assertEquals(0, c.aiActiveCount)
    }

    @Test fun `structured ai parses json schema into typed record`() {
        aiHandler = { req, _ ->
            assertTrue(req.systemPrompt.contains("ONLY valid JSON"))
            AiReply("```json\n{\"translation\": \"こんにちは\", \"romanization\": \"Konnichiwa\", \"politeness\": 4}\n```", "cloud")
        }
        val c = block(
            """
            ${'$'}res = null
            root = Button("Go", onTap: !ai("Translate hello", into: ${'$'}res, schema: {translation: "str", romanization: "str", politeness: "num"}))
            """.trimIndent(),
        )
        c.fire(c.root()!!.args["onTap"]!!)
        idle()

        val res = c.session!!.state["res"] as WRec
        val value = res["value"] as WRec
        assertEquals(WStr("こんにちは"), value["translation"])
        assertEquals(WStr("Konnichiwa"), value["romanization"])
        assertEquals(WNum(4.0), value["politeness"])
    }

    @Test fun `local engine runs ai inside app even when cloud authoring is unavailable`() {
        cloudAvailable = false
        aiReady = true
        aiHandler = { req, _ ->
            assertEquals("local", req.enginePreference)
            AiReply("Hola", "local")
        }
        val c = block(
            """
            ${'$'}res = null
            root = Button("Go", onTap: !ai("Say hi in Spanish", into: ${'$'}res, engine: local))
            """.trimIndent(),
        )
        c.fire(c.root()!!.args["onTap"]!!)
        idle()

        val res = c.session!!.state["res"] as WRec
        assertEquals(WStr("Hola"), res["value"])
        assertEquals(WStr("local"), res["engine"])
    }

    @Test fun `ai error triggers onError continuation`() {
        aiHandler = { _, _ -> AiReply(null, "cloud", "Network offline") }
        val c = block(
            """
            ${'$'}res = null
            ${'$'}errCount = 0
            root = Button("Go", onTap: !ai("Hi", into: ${'$'}res, onError: !inc(${'$'}errCount)))
            """.trimIndent(),
        )
        c.fire(c.root()!!.args["onTap"]!!)
        idle()

        val res = c.session!!.state["res"] as WRec
        assertEquals(WStr("Network offline"), res["error"])
        assertEquals(WNum.of(1), c.session!!.state["errCount"])
    }

    @Test fun `webFetch rejects non-https and private hosts and parses json`() {
        assertTrue(WeaveTools.isPrivateHost("localhost"))
        assertTrue(WeaveTools.isPrivateHost("127.0.0.1"))
        assertTrue(WeaveTools.isPrivateHost("192.168.1.5"))
        assertFalse(WeaveTools.isPrivateHost("api.github.com"))

        val err = runBlocking { runCatching { WeaveTools.webFetch.run(WRec.of("url" to WStr("http://example.com/a.json"))) }.exceptionOrNull() }
        assertNotNull(err)
        val privErr = runBlocking { runCatching { WeaveTools.webFetch.run(WRec.of("url" to WStr("https://127.0.0.1/secret"))) }.exceptionOrNull() }
        assertNotNull(privErr)

        val parsed = WeaveTools.parseJsonValue("""{"rates": {"INR": 84.5}}""") as WRec
        assertEquals(WNum(84.5), (parsed["rates"] as WRec)["INR"])
    }

    @Test fun `WeaveAppAi buildHistory keeps private messages and multimodal image attachment`() {
        val history = WeaveAppAi.buildHistory(
            AiRequest(
                prompt = "What dish is this?",
                systemPrompt = "Translate menus.",
                messages = listOf("user" to "Hi", "assistant" to "Hello!"),
                imageUri = "file:///cache/menu.png",
            ),
        )
        assertEquals(3, history.size)
        assertEquals("user", history[0].role)
        assertEquals("assistant", history[1].role)
        assertEquals("file:///cache/menu.png", history[2].localAttachmentUri)
        assertEquals("image/png", history[2].localAttachmentMimeType)
    }
}
