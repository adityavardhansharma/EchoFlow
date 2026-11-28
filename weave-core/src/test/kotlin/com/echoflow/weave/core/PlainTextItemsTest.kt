package com.echoflow.weave.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 04 §2.4 (spec 1.8): plain text of item-based components, and auto-fix S14. */
class PlainTextItemsTest {
    private fun text(root: String, tier: Int = 4): String {
        val s = com.echoflow.weave.core.eval.Session(
            com.echoflow.weave.core.program.Compiler.compile("@weave 1 id: t\n$root", com.echoflow.weave.core.catalog.BuiltinCatalog.restrictedTo(tier, 3)),
            W.ctx(),
        )
        return s.plainText(s.root()!!)
    }

    @Test fun `T-415 timeline items read from their data`() {
        assertEquals("9:00 · Amber Fort\n13:00 · Lunch", text("root = Timeline([{t: \"9:00\", what: \"Amber Fort\"}, {t: \"13:00\", what: \"Lunch\"}], time: i => i.t, render: i => Text(i.what))"))
    }

    @Test fun `T-415 quiz questions and their options`() {
        val t = text("\$a = []\nroot = Quiz(\$a, [{q: \"2 + 2?\", options: [\"3\", \"4\"], answer: 1}, {q: \"Capital of France?\", options: [\"Paris\", \"Rome\"], answer: 0}])")
        assertEquals("2 + 2?\n3  4\n\nCapital of France?\nParis  Rome", t)
    }

    @Test fun `T-415 flashcards, blanks and match`() {
        assertEquals("Hola — Hello\nGracias — Thank you", text("\$p = {}\nroot = Flashcards(\$p, [{front: \"Hola\", back: \"Hello\"}, {front: \"Gracias\", back: \"Thank you\"}])"))
        assertEquals("Water boils at ___ degrees.", text("\$v = []\nroot = Blanks(\$v, \"Water boils at [[100]] degrees.\")"))
        assertEquals("Paris  Rome\nItaly  France", text("\$p = []\nroot = Match(\$p, [\"Paris\", \"Rome\"], [\"Italy\", \"France\"])"))
    }

    @Test fun `T-415 steps, chips, badges and keys`() {
        assertEquals("Cart → Pay", text("root = Steps(0, [\"Cart\", \"Pay\"])"))
        assertTrue(text("root = Row [Chip(\"Vegan\"), Badge(3), Kbd([\"Ctrl\", \"C\"])]").contains("Vegan  3  Ctrl + C"))
    }

    @Test fun `T-088b S14 fn without parameters is a binding`() {
        val p = W.prog("fn total = 2 + 3\nroot = Text(total)")
        assertEquals(listOf("W403"), W.codes(p))
        assertTrue(p.print().contains("total = 2 + 3"))
        assertEquals("5", W.session("fn total = 2 + 3\nroot = Text(total)").let { it.plainText(it.root()!!) })
        // a real function still parses as one
        assertEquals(emptyList<String>(), W.codes("fn twice(x) = x * 2\nroot = Text(twice(2))"))
    }

    @Test fun `T-015h A10 escaped quotes inside an interpolation read as plain quotes`() {
        val src = "\$h = [1, 2]\nroot = Text(\"Guessed: {join(\$h, \\\", \\\")}\")"
        val p = W.prog(src)
        assertEquals(listOf("W403"), W.codes(p))
        assertEquals("Guessed: 1, 2", W.session(src).let { it.plainText(it.root()!!) })
        // an escaped quote in an ordinary string is unchanged
        assertEquals("say \"hi\"", W.session("root = Text(\"say \\\"hi\\\"\")").let { it.plainText(it.root()!!) })
    }

    @Test fun `T-088c S15 borrowed component names map to the catalog's`() {
        val src = "\$bill = 100\nroot = Column [NumberField(\$bill, label: \"Bill amount\"), Switch(\$on, label: \"Tip\")]\n\$on = true"
        val p = com.echoflow.weave.core.program.Compiler.compile(src, com.echoflow.weave.core.catalog.BuiltinCatalog.restrictedTo(2, 3))
        assertTrue(W.codes(p).toString(), W.codes(p).all { it == "W403" })
        assertTrue(p.print(), p.print().contains("TextField(\$bill, label: \"Bill amount\", kind: number)"))
        assertTrue(p.print().contains("Toggle(\$on"))
    }
}
