package com.echoflow.weave.core

import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetProfile.Bar
import com.echoflow.weave.core.widget.WidgetProfile.Dir
import com.echoflow.weave.core.widget.WidgetProfile.Items
import com.echoflow.weave.core.widget.WidgetProfile.Label
import com.echoflow.weave.core.widget.WidgetProfile.Metric
import com.echoflow.weave.core.widget.WidgetProfile.Open
import com.echoflow.weave.core.widget.WidgetProfile.Picture
import com.echoflow.weave.core.widget.WidgetProfile.Spark
import com.echoflow.weave.core.widget.WidgetProfile.Stack
import com.echoflow.weave.core.widget.WidgetProfile.Style
import com.echoflow.weave.core.widget.WidgetProfile.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 05 §16, 07 §6.1: the widget profile. */
class WidgetProfileTest {
    private fun fit(src: String): Pair<WidgetProfile.W, com.echoflow.weave.core.eval.Session> {
        val s = full(src)
        return WidgetProfile.fit(s.root()!!, s) to s
    }

    /** Widgets draw kept blocks of any tier and phase. */
    private fun full(src: String) = com.echoflow.weave.core.eval.Session(
        com.echoflow.weave.core.program.Compiler.compile(src, com.echoflow.weave.core.catalog.BuiltinCatalog), W.ctx())

    private fun kids(w: WidgetProfile.W) = (w as Stack).children

    @Test fun `T-470 a water tracker draws as the widget profile`() {
        val (w, _) = fit("\$n = 3\nroot = Card [Title(\"Water\"), Metric(\"Glasses\", \$n), Progress(\$n / 8), Button(\"+1\", onTap: !inc(\$n))]")
        assertEquals(Dir.COLUMN, (w as Stack).dir)
        val k = kids(w)
        assertEquals(Label("Water", Style.TITLE), k[0])
        assertEquals(Metric("Glasses", "3"), k[1])
        assertEquals(Bar(0.375f, "primary"), k[2])
        assertTrue((k[3] as Tap).local)
        assertEquals("+1", (k[3] as Tap).label)
    }

    @Test fun `T-471 components outside the profile become one Open in EchoFlow`() {
        val (w, _) = fit("\$r = 5\nroot = Column [Text(\"Rate\"), Slider(\$r, min: 0, max: 10), Chart([{x: 1, y: 2}]) [line(x: \"x\", y: \"y\")], Text(\"end\")]")
        val k = kids(w)
        assertEquals(listOf(Label("Rate", Style.BODY), Open, Label("end", Style.BODY)), k)
    }

    @Test fun `T-471b hidden nodes are skipped and stacks keep at most 10 children`() {
        val (hidden, _) = fit("root = Column [Text(\"a\", show: false), Text(\"b\")]")
        assertEquals(listOf(Label("b", Style.BODY)), kids(hidden))
        val (many, _) = fit("root = Column [" + (1..14).joinToString(", ") { "Text(\"t$it\")" } + "]")
        assertEquals(WidgetProfile.MAX_CHILDREN, kids(many).size)
        assertEquals(Open, kids(many).last())
    }

    @Test fun `T-472 only local state actions run on the widget`() {
        val (w, _) = fit("\$n = 0\nroot = Row [Button(\"a\", onTap: !inc(\$n)), Button(\"b\", onTap: !toggle(\$on)), Button(\"c\", onTap: !ask(\"more\")), Button(\"d\", onTap: !share(\"x\"))]\n\$on = false")
        assertEquals(listOf(true, true, false, false), kids(w).map { (it as Tap).local })
    }

    @Test fun `T-472b a tap finds its button by key and writes state`() {
        val (w, s) = fit("\$n = 0\nroot = Column [Text(\"{\$n}\"), Button(\"+1\", onTap: !inc(\$n))]")
        val key = (kids(w)[1] as Tap).key
        s.fire(WidgetProfile.findByKey(s, key)!!.args.getValue("onTap"))
        assertEquals(WNum(1.0), s.state["n"])
    }

    @Test fun `T-473 a list shows at most 10 rows and counts the rest`() {
        val (w, _) = fit("root = List(1..13, render: i => Text(\"row {i}\"))")
        val items = w as Items
        assertEquals(10, items.lines.size)
        assertEquals("row 1", items.lines.first())
        assertEquals(3, items.more)
    }

    @Test fun `T-474 every effects of 15 minutes or more catch up once per period`() {
        val s = full("\$n = 0\n\$m = 0\nroot = Text(\$n)\non every(15m) -> !inc(\$n)\non every(1m) -> !inc(\$m)")
        val min = 60_000L
        // pinned at 0; refreshed at 20 minutes, then at 50
        assertEquals(1, s.catchUpEvery(0, 20 * min, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS))
        assertEquals(2, s.catchUpEvery(20 * min, 50 * min, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS))
        assertEquals(WNum(3.0), s.state["n"])
        assertEquals("a 1-minute every doesn't run in a widget", WNum(0.0), s.state["m"])
    }

    @Test fun `T-474b a long gap catches up at most a day of runs`() {
        val s = full("\$n = 0\nroot = Text(\$n)\non every(15m) -> !inc(\$n)")
        val week = 7 * 24 * 60 * 60_000L
        assertEquals(WidgetProfile.MAX_CATCH_UP_RUNS, s.catchUpEvery(0, week, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS))
        assertEquals(WNum(96.0), s.state["n"])
        // the cap is shared in time order: a 30-minute effect still gets its early runs
        val two = full("\$a = 0\n\$b = 0\nroot = Text(\$a)\non every(15m) -> !inc(\$a)\non every(30m) -> !inc(\$b)")
        two.catchUpEvery(0, week, WidgetProfile.MIN_EVERY_MS, WidgetProfile.MAX_CATCH_UP_RUNS)
        assertEquals(WNum(64.0), two.state["a"])
        assertEquals(WNum(32.0), two.state["b"])
    }

    @Test fun `T-478 sparklines are downsampled and only https images load`() {
        val (w, _) = fit("root = Column [Sparkline(1..500), Image(\"https://example.com/a.png\", alt: \"A cat\"), Image(\"http://example.com/b.png\", alt: \"B\")]")
        val k = kids(w)
        val spark = k[0] as Spark
        assertEquals(WidgetProfile.MAX_SPARK_POINTS, spark.values.size)
        assertTrue(spark.values.first() < spark.values.last())
        assertEquals(Picture("https://example.com/a.png", "A cat"), k[1])
        assertEquals(Label("B", Style.CAPTION), k[2])
        assertFalse(WidgetProfile.isLocal(null))
    }
}
