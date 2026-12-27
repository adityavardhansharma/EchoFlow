package com.echoflow.weave.core

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.AnimSpec
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.program.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for `WAnimated` (`spring`/`tween`) metadata and dynamic UI components/actions. */
class DynamicUiTest {

    @Test fun `spring and tween attach AnimSpec to WNode while staying transparent in math`() {
        val src = """
            ${'$'}x = 20
            doubled = spring(${'$'}x, bouncy) * 2
            negated = -spring(${'$'}x, bouncy)
            fallback = spring(null, smooth) ?? 5
            root = Column [
              Metric("Score", spring(${'$'}x, bouncy)),
              Canvas(view: [0, 0, 100, 60], label: "Ball") [
                circle(spring(${'$'}x, bouncy), tween(30, slow), 6, fill: primary)
              ],
              Text("{doubled}|{negated}|{fallback}")
            ]
        """.trimIndent()
        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        val s = Session(p, W.ctx())
        val root = s.root()!!
        val metric = root.children[0]
        assertEquals(WNum(20.0), metric.args["value"])
        assertEquals(AnimSpec("spring", "bouncy"), metric.anims["value"])

        val circle = root.children[1].children[0]
        assertEquals(WNum(20.0), circle.args["x"])
        assertEquals(WNum(30.0), circle.args["y"])
        assertEquals(AnimSpec("spring", "bouncy"), circle.anims["x"])
        assertEquals(AnimSpec("tween", "slow"), circle.anims["y"])

        val text = root.children[2]
        assertEquals(WStr("40|-20|5"), text.args["content"])
    }

    @Test fun `Knob, NavBar, VoiceInput, PhotoPick and audio actions compile cleanly`() {
        val src = """
            ${'$'}bpm = 120
            ${'$'}tab = 0
            ${'$'}voice = ""
            ${'$'}img = null
            root = NavBar(${'$'}tab, labels: ["Studio", "Speak"], icons: ["tune", "mic"]) [
              Column(gap: m) [
                Knob(${'$'}bpm, min: 40, max: 220, step: 1, label: "BPM", suffix: " bpm"),
                Button("Beep", onTap: !tone(440, dur: 200ms, wave: triangle))
              ],
              Column(gap: m) [
                VoiceInput(${'$'}voice, label: "Dictate"),
                PhotoPick(${'$'}img, label: "Snap"),
                Button("Read", onTap: !speak(${'$'}voice, lang: "en-US", rate: 1.1))
              ]
            ]
        """.trimIndent()
        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        val s = Session(p, W.ctx())
        val nav = s.root()!!
        assertEquals("NavBar", nav.type)
        val beepBtn = nav.children[0].children[1]
        s.fire(beepBtn.args["onTap"]!!)
        val tone = s.outbox.single()
        assertEquals("tone", tone.kind)
        assertEquals(WNum(440.0), tone.args[0])
        assertEquals(WSym("triangle"), tone.named["wave"])

        s.outbox.clear()
        val readBtn = nav.children[1].children[2]
        s.fire(readBtn.args["onTap"]!!)
        val speak = s.outbox.single()
        assertEquals("speak", speak.kind)
        assertEquals(WStr("en-US"), speak.named["lang"])
    }

    @Test fun `interactive Shader accepts plasma, field, interactive and intensity props`() {
        val src = """
            ${'$'}energy = 0.8
            root = Shader(plasma, interactive: true, intensity: ${'$'}energy, h: m) [
              Title("Touch the glow")
            ]
        """.trimIndent()
        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        val s = Session(p, W.ctx())
        val shader = s.root()!!
        assertEquals(WSym("plasma"), shader.args["kind"])
        assertTrue(shader.args["interactive"] == com.echoflow.weave.core.eval.WBool.TRUE)
        assertEquals(WNum(0.8), shader.args["intensity"])
    }
}
