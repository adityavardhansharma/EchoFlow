package com.echoflow.weave.core

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernWidgetProfileTest {

    @Test
    fun headerParsesWidgetStyleAndDedicatedWidgetBindingAdaptsToWidgetSize() {
        val src = """
            @weave 1 id: hydro title: "Hydration" widgetStyle: oled
            ${'$'}cups = 5
            ${'$'}done = false
            root = Card [
              Title("Full Hydration App"),
              Stepper(${'$'}cups, min: 0, max: 12, label: "Cups")
            ]
            widget = Column [
              Title("Hydro"),
              device.widgetSize == "small"
                ? Metric("Cups", ${'$'}cups)
                : Row [
                    Metric("Cups", ${'$'}cups, tone: primary),
                    Gauge(${'$'}cups, min: 0, max: 8, label: "Goal"),
                    Check(${'$'}done, label: "Goal hit")
                  ]
            ]
        """.trimIndent()

        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        assertEquals("oled", p.header.widgetStyle)
        assertEquals(WidgetStyle.OLED, WidgetStyle.fromId(p.header.widgetStyle))
        // CanonicalPrinter round-trip must preserve widgetStyle across edits
        val reprinted = Compiler.compile(p.print(BuiltinCatalog), BuiltinCatalog)
        assertEquals("oled", reprinted.header.widgetStyle)

        val smallSession = Session(p, EvalContext(widgetSize = WidgetSizeClass.SMALL.id))
        val smallTree = WidgetProfile.fitSession(smallSession, WidgetSizeClass.SMALL) as WidgetProfile.Stack
        assertTrue(smallTree.children.any { it is WidgetProfile.Metric })
        assertTrue(smallTree.children.none { it is WidgetProfile.Stack })

        val wideSession = Session(p, EvalContext(widgetSize = WidgetSizeClass.WIDE.id))
        val wideTree = WidgetProfile.fitSession(wideSession, WidgetSizeClass.WIDE) as WidgetProfile.Stack
        val row = wideTree.children.filterIsInstance<WidgetProfile.Stack>().single()
        assertTrue(row.children.any { it is WidgetProfile.GaugeCard })
        val check = row.children.filterIsInstance<WidgetProfile.CheckItem>().single()
        assertEquals("Goal hit", check.label)
        assertNotNull("findByKey should resolve nodes inside dedicated widget binding", WidgetProfile.findByKey(wideSession, check.key))
    }

    @Test
    fun expandedWidgetProfileMapsChartsHeatcalCanvasClockShapeControlsAndQuickInputs() {
        val src = """
            @weave 1 id: dash title: "Pulse" widgetStyle: dot
            ${'$'}n = 3
            ${'$'}on = true
            ${'$'}page = 0
            ${'$'}note = ""
            ${'$'}voice = ""
            ${'$'}snap = null
            data = [{d: "Mon", v: 4}, {d: "Tue", v: 7}, {d: "Wed", v: 9}]
            heat = [{date: today(), value: 5}, {date: today() - 1d, value: 2}, {date: today() - 2d, value: 8}]
            root = Column [
              BarChart(data, x: "d", y: "v", tone: primary),
              Heatcal(heat, tone: positive),
              Canvas(view: [0, 0, 100, 60], label: "Wave") [
                circle(50, 30, 12, fill: primary)
              ],
              Toggle(${'$'}on, label: "Focus"),
              Stepper(${'$'}n, min: 0, max: 10, step: 1, label: "Reps"),
              TextField(${'$'}note, label: "Quick note", placeholder: "Log thought"),
              VoiceInput(${'$'}voice, label: "Voice log"),
              PhotoPick(${'$'}snap, label: "Scan receipt"),
              Pager(${'$'}page) [
                Text("Page 1"),
                Text("Page 2")
              ]
            ]
        """.trimIndent()

        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        val s = Session(p, EvalContext(widgetSize = WidgetSizeClass.LARGE.id))
        val tree = WidgetProfile.fitSession(s, WidgetSizeClass.LARGE) as WidgetProfile.Stack

        assertTrue(tree.children.any { it is WidgetProfile.ChartCard && it.kind == WidgetProfile.ChartKind.BAR })
        val grid = tree.children.filterIsInstance<WidgetProfile.HeatGrid>().single()
        assertEquals(28, grid.values.size)
        assertEquals(5.0, grid.values[27], 1e-6)
        assertEquals(2.0, grid.values[26], 1e-6)
        assertEquals(8.0, grid.values[25], 1e-6)
        assertEquals(0.0, grid.values[0], 1e-6)
        assertTrue(tree.children.any { it is WidgetProfile.CanvasCard })
        assertTrue(tree.children.any { it is WidgetProfile.CheckItem && it.isToggle && it.checked })
        assertTrue(tree.children.any { it is WidgetProfile.StepControl && it.label == "Reps" })
        val inputs = tree.children.filterIsInstance<WidgetProfile.QuickInput>()
        assertEquals(listOf(WidgetProfile.InputMode.TEXT, WidgetProfile.InputMode.VOICE, WidgetProfile.InputMode.PHOTO), inputs.map { it.mode })
        val pager = tree.children.filterIsInstance<WidgetProfile.PagerDeck>().single()
        assertEquals(2, pager.pages.size)
    }

    @Test
    fun widgetProfileBlocksSecretFieldsKeepsOpenStepperBoundsAndPreservesClockZone() {
        val src = """
            @weave 1 id: safe title: "Safe"
            ${'$'}pw = ""
            ${'$'}cnt = -5
            root = Column [
              TextField(${'$'}pw, label: "Password", placeholder: "Enter OTP"),
              Stepper(${'$'}cnt, label: "Temp"),
              Clock(style: analog, zone: "Asia/Tokyo")
            ]
        """.trimIndent()
        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals(emptyList<String>(), p.errors.map { it.toString() })
        val s = Session(p, EvalContext(widgetSize = WidgetSizeClass.LARGE.id))
        val tree = WidgetProfile.fitSession(s, WidgetSizeClass.LARGE) as WidgetProfile.Stack

        assertTrue("Secret-shaped TextField must not become QuickInput", tree.children.none { it is WidgetProfile.QuickInput })
        assertTrue("Secret-shaped TextField should degrade to Open", tree.children.any { it == WidgetProfile.Open })
        val step = tree.children.filterIsInstance<WidgetProfile.StepControl>().single()
        assertEquals(null, step.min)
        assertEquals(null, step.max)
        val clock = tree.children.filterIsInstance<WidgetProfile.ClockCard>().single()
        assertEquals("Asia/Tokyo", clock.zoneId)
    }
}
