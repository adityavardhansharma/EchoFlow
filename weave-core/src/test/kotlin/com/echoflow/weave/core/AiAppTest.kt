package com.echoflow.weave.core

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.program.AiSchema
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.prompt.EchoUiPrompt
import com.echoflow.weave.core.prompt.EchoUiTiers
import com.echoflow.weave.core.prompt.HiddenPrompts
import com.echoflow.weave.core.prompt.IntelligentUiLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for self-contained `!ai` apps, `AiSchema` parsing, continuations and explicit triggers. */
class AiAppTest {

    @Test fun `ai action compiles and emits outbox effect with place string and continuations`() {
        val src = """
            @weave 1 id: translate title: "Translator"
            ${'$'}input = "Hello"
            ${'$'}lang = "Japanese"
            ${'$'}out = null
            ${'$'}history = []
            root = Card [
              TextField(${'$'}input, label: "Text"),
              Button(
                "Translate",
                onTap: !ai(
                  "Translate to {${'$'}lang}: {${'$'}input}",
                  into: ${'$'}out,
                  schema: {translation: "str", romanization: "str"},
                  engine: local,
                  then: !push(${'$'}history, ${'$'}input),
                  onError: !toast("Failed")
                )
              )
            ]
        """.trimIndent()
        val program = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), program.errors.map { it.toString() })
        val session = Session(program, W.ctx())
        val btn = session.root()!!.children[1]
        session.fire(btn.args["onTap"]!!)
        val effect = session.outbox.single()
        assertEquals("ai", effect.kind)
        assertEquals(WStr("Translate to Japanese: Hello"), effect.args.first())
        assertEquals(WStr("\$out"), effect.named["into"])
        assertEquals(WSym("local"), effect.named["engine"])
        assertNotNull(effect.named["then"])
        assertNotNull(effect.named["onError"])
    }

    @Test fun `ai autofixes string literal state place`() {
        val src = """
            ${'$'}out = null
            root = Button("Go", onTap: !ai("hi", into: "${'$'}out"))
        """.trimIndent()
        val program = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), program.errors.map { it.toString() })
        assertTrue(program.diagnostics.any { it.code == "W403" })
        val session = Session(program, W.ctx())
        session.fire(session.root()!!.args["onTap"]!!)
        assertEquals(WStr("\$out"), session.outbox.single().named["into"])
    }

    @Test fun `completeAsync writes state and runs then or onError continuation`() {
        val src = """
            ${'$'}out = null
            ${'$'}doneCount = 0
            ${'$'}errCount = 0
            root = Button(
              "Run",
              onTap: !ai("hi", into: ${'$'}out, then: !inc(${'$'}doneCount), onError: !inc(${'$'}errCount))
            )
        """.trimIndent()
        val session = Session(Compiler.compile(src, BuiltinCatalog), W.ctx())
        session.fire(session.root()!!.args["onTap"]!!)
        val e = session.outbox.single()
        val place = session.parsePlace((e.named["into"] as WStr).v)!!

        val okRec = WRec.of("value" to WStr("Konnichiwa"), "text" to WStr("Konnichiwa"), "loading" to WBool.FALSE, "error" to WNull)
        session.completeAsync(place, okRec, e.named["then"], e.named["onError"])
        assertEquals(okRec, session.state["out"])
        assertEquals(WNum.of(1), session.state["doneCount"])
        assertEquals(WNum.of(0), session.state["errCount"])

        val errRec = WRec.of("value" to WNull, "text" to WStr(""), "loading" to WBool.FALSE, "error" to WStr("Offline"))
        session.completeAsync(place, errRec, e.named["then"], e.named["onError"])
        assertEquals(WNum.of(1), session.state["doneCount"])
        assertEquals(WNum.of(1), session.state["errCount"])
    }

    @Test fun `AiSchema extracts fenced json and coerces fields`() {
        val schema = WRec.of(
            "translation" to WStr("str"),
            "confidence" to WStr("num"),
            "formal" to WStr("bool"),
            "notes" to WStr("list"),
        )
        val raw = "Sure!\n```json\n{\"translation\": \"こんにちは\", \"confidence\": \"0.95\", \"formal\": 1, \"notes\": [\"polite\"]}\n```"
        val parsed = AiSchema.parseResponse(raw, schema) as WRec
        assertEquals(WStr("こんにちは"), parsed["translation"])
        assertEquals(WNum(0.95), parsed["confidence"])
        assertEquals(WBool.TRUE, parsed["formal"])
        assertEquals(WList(listOf(WStr("polite"))), parsed["notes"])
    }

    @Test fun `AiSchema falls back cleanly to plain string when no schema or invalid json`() {
        assertEquals(WStr("Bonjour"), AiSchema.parseResponse("  Bonjour  ", null))
        val schema = WRec.of("answer" to WStr("str"))
        assertEquals(WStr("Not JSON at all"), AiSchema.parseResponse("Not JSON at all", schema))
        assertTrue(AiSchema.describe(schema).contains("\"answer\": \"string\""))
        assertTrue(HiddenPrompts.aiSystemPrompt(null, AiSchema.describe(schema)).contains("ONLY valid JSON"))
    }

    @Test fun `prompts teach ai action at tier 2 and explicit triggers catch app and animation requests`() {
        val t2 = EchoUiPrompt.section(2, IntelligentUiLevel.BALANCED)
        assertTrue(t2.contains("!ai(prompt, into:"))
        assertTrue(t2.contains("Never use `!say` for in-app work"))
        val t1 = EchoUiPrompt.section(1, IntelligentUiLevel.BALANCED)
        assertFalse(t1.contains("!ai(prompt"))

        listOf(
            "make me a translate app",
            "build a Japanese translator",
            "create an animation of binary search",
            "animate how gravity bends light",
            "build a currency converter",
            "create an interactive explainer of Fourier transforms",
        ).forEach { assertTrue(it, EchoUiTiers.isExplicitUiRequest(it)) }
    }
}
