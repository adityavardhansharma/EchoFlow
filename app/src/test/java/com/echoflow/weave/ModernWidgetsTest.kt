package com.echoflow.weave

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.echoflow.data.AppDatabase
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.program.StateCodec
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import com.echoflow.weave.runtime.AiReply
import com.echoflow.weave.runtime.WeaveTool
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import com.echoflow.weave.widget.WeaveWidget
import com.echoflow.weave.widget.WeaveWidgets
import com.echoflow.weave.widget.WidgetBitmaps
import com.echoflow.weave.widget.WidgetModel
import com.echoflow.weave.widget.WidgetRefresh
import com.echoflow.weave.widget.WidgetStyleTokens
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Robolectric unit tests for PR 5: 5 non-M3 widget styles, responsive sizes, bitmaps, interactive controls, AI/web.fetch refresh, and live-linked chat edits. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ModernWidgetsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun cleanPrefs() {
        WeaveWidgets.prefs(context).edit().clear().commit()
    }

    @After
    fun tearDown() {
        WeaveWidgets.prefs(context).edit().clear().commit()
    }

    private fun countNonTransparentPixels(bmp: Bitmap): Int {
        var count = 0
        for (y in 0 until bmp.height step 3) {
            for (x in 0 until bmp.width step 3) {
                if ((bmp.getPixel(x, y) ushr 24) > 0) count++
            }
        }
        return count
    }

    @Test
    fun allFiveNonM3WidgetStylesProduceDistinctTokensAndShellBackdrops() {
        val oled = WidgetStyleTokens.resolve(context, WidgetStyle.OLED, dark = true)
        assertEquals(0xFF000000.toInt(), oled.shellBg)
        assertFalse(oled.useDotMatrix)

        val dot = WidgetStyleTokens.resolve(context, WidgetStyle.DOT, dark = true)
        assertTrue(dot.useDotMatrix)
        assertTrue(dot.useUppercaseHeaders)

        val glass = WidgetStyleTokens.resolve(context, WidgetStyle.GLASS, dark = true)
        assertTrue("Glass shell should be translucent", (glass.shellBg ushr 24) < 0xFF)

        val editorial = WidgetStyleTokens.resolve(context, WidgetStyle.EDITORIAL, dark = false)
        assertTrue(editorial.useUppercaseHeaders)

        for (style in WidgetStyle.entries) {
            val pal = WidgetStyleTokens.resolve(context, style, dark = true)
            val shell = WidgetStyleTokens.shellBackdrop(pal, 320, 180, 2f)
            assertEquals(320, shell.width)
            assertEquals(180, shell.height)
            assertTrue("Shell backdrop for $style must draw pixels", countNonTransparentPixels(shell) > 200)
        }
    }

    @Test
    fun widgetBitmapsRenderCrispChartsGaugesHeatcalClockShapeAndCanvasSnapshots() {
        val dotPal = WidgetStyleTokens.resolve(context, WidgetStyle.DOT, dark = true)
        val oledPal = WidgetStyleTokens.resolve(context, WidgetStyle.OLED, dark = true)

        for (kind in WidgetProfile.ChartKind.entries) {
            val bmp = WidgetBitmaps.chart(kind, listOf(12.0, 28.0, 19.0, 42.0, 35.0), oledPal, "primary", 320, 120)
            assertTrue("Chart $kind should have drawn pixels", countNonTransparentPixels(bmp) > 40)
        }

        val dotGauge = WidgetBitmaps.gauge(0.72f, "72%", "Focus", dotPal, "primary", 180)
        assertTrue("Dot-matrix gauge should draw dots and text", countNonTransparentPixels(dotGauge) > 40)

        val arcGauge = WidgetBitmaps.gauge(0.65f, "65%", "Goal", oledPal, "positive", 180)
        assertTrue("Thin-arc gauge should draw arc and text", countNonTransparentPixels(arcGauge) > 40)

        val heat = WidgetBitmaps.heatcal(List(28) { (it % 5).toDouble() }, oledPal, "positive", 280, 100)
        assertTrue("Heatcal should draw grid squares", countNonTransparentPixels(heat) > 50)

        val clock = WidgetBitmaps.clock(1_735_272_000_000L, dotPal, 180)
        assertTrue("Analog clock should draw dial and hands", countNonTransparentPixels(clock) > 50)

        val badge = WidgetBitmaps.shape("burst", oledPal, "warning", "NEW", 120)
        assertTrue("Shape badge should draw geometry", countNonTransparentPixels(badge) > 50)

        val p = Compiler.compile("root = Canvas(view: [0, 0, 100, 60], label: \"Orb\") [circle(50, 30, 15, fill: primary)]", BuiltinCatalog)
        val scene = MotionCompiler.compile(Session(p).root()!!)
        val canvasSnap = WidgetBitmaps.canvasSnapshot(scene, oledPal, 240, 144)
        assertTrue("Canvas snapshot should render circle", countNonTransparentPixels(canvasSnap) > 40)
    }

    @Test
    fun widgetControlsToggleStepAndCyclePagerOnSavedState() = runBlocking {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val id = "lib_modern_controls"
        val src = """
            @weave 1 id: hydro title: "Hydration" widgetStyle: dot
            ${'$'}cups = 3
            ${'$'}done = false
            root = Column [
              Stepper(${'$'}cups, min: 0, max: 8, step: 1, label: "Cups"),
              Check(${'$'}done, label: "Daily goal")
            ]
        """.trimIndent()
        val now = System.currentTimeMillis()
        dao.upsert(WeaveLibraryRow(id, "Hydration", "water_drop", src, "{}", "{}", null, now, now))
        WeaveWidgets.prefs(context).edit().putString("w:777", id).commit()

        val model = WidgetModel.load(context, 777)
        assertEquals(WidgetModel.Status.READY, model.status)
        assertEquals(WidgetStyle.DOT, model.style)
        assertEquals(4, model.variants.size)

        val col = model.tree as WidgetProfile.Stack
        val stepper = col.children.filterIsInstance<WidgetProfile.StepControl>().single()
        val check = col.children.filterIsInstance<WidgetProfile.CheckItem>().single()

        assertTrue(WeaveWidget.stepControl(context, id, stepper.key, direction = 1))
        assertTrue(WeaveWidget.toggleControl(context, id, check.key))

        val updated = dao.get(id)!!
        val decoded = StateCodec.decode(updated.stateJson) as WRec
        assertEquals(4.0, (decoded["cups"] as WNum).v, 1e-6)
        assertEquals(true, (decoded["done"] as com.echoflow.weave.core.eval.WBool).v)

        // Local pager cycling wraps around cleanly
        assertEquals(1, WeaveWidgets.stepPager(context, id, "p1", delta = 1, count = 3))
        assertEquals(2, WeaveWidgets.stepPager(context, id, "p1", delta = 1, count = 3))
        assertEquals(0, WeaveWidgets.stepPager(context, id, "p1", delta = 1, count = 3))

        dao.delete(id)
    }

    @Test
    fun widgetRefreshExecutesWebFetchAndConsentedScheduledLocalOrCloudAi() = runBlocking {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val id = "lib_ai_briefing"
        val src = """
            @weave 1 id: brief title: "Morning Brief" widgetStyle: glass
            ${'$'}summary = {value: "", text: "", loading: false, error: null}
            feed = query("web.fetch", {url: "https://api.example.com/status"}, every: 30m)
            root = Column [
              Title("Briefing"),
              Text("{${'$'}summary.text}"),
              Text("{feed.value}")
            ]
            on every(30m) -> !ai("Summarize status", into: ${'$'}summary, engine: local)
        """.trimIndent()
        val t0 = 1_735_200_000_000L
        dao.upsert(WeaveLibraryRow(id, "Morning Brief", "wb_sunny", src, "{}", "{}", null, t0, t0))
        WeaveWidgets.prefs(context).edit().putLong("anchor:$id", t0).putLong("last:$id", t0).commit()
        WeaveWidgets.setConsent(context, id, setOf("web.fetch", "ai.refresh"))

        var aiCalledEngine: String? = null
        val fakeTools = mapOf<String, WeaveTool>(
            "web.fetch" to object : WeaveTool {
                override val name: String = "web.fetch"
                override fun consentText(args: WValue): String = "Fetch public API"
                override suspend fun run(args: WValue): WValue = WStr("22°C Clear")
            },
        )
        val changed = WidgetRefresh.refresh(
            context = context,
            libraryId = id,
            now = t0 + 35 * 60_000L,
            tools = fakeTools,
            aiRunner = { req, _ ->
                aiCalledEngine = req.enginePreference
                AiReply(text = "Sunny day ahead, 22°C.", engine = "local")
            },
        )
        assertTrue("Refresh should report state + query changes", changed)
        assertEquals("local", aiCalledEngine)

        val saved = dao.get(id)!!
        val st = StateCodec.decode(saved.stateJson) as WRec
        val summaryRec = st["summary"] as WRec
        assertEquals("Sunny day ahead, 22°C.", (summaryRec["text"] as WStr).v)
        assertEquals("local", (summaryRec["engine"] as WStr).v)

        val qCache = WeaveWidgets.queryCache(context, id)
        assertNotNull(qCache["feed"])

        dao.delete(id)
    }

    @Test
    fun liveLinkedChatEditPropagatesSourceAndTitleToPinnedLibraryWidget() = runBlocking {
        val dao = AppDatabase.getDatabase(context).weaveLibraryDao()
        val id = "lib_linked_widget"
        val now = System.currentTimeMillis()
        dao.upsert(WeaveLibraryRow(id, "Old Title", "widgets", "root = Text(\"v1\")", "{}", "{}", null, now, now))

        WeaveWidgets.linkChatBlock(context, chatId = "chat-42", blockId = "b1", libraryId = id)
        val count = WeaveWidgets.syncLinkedChatEdit(
            context = context,
            chatId = "chat-42",
            blockId = "b1",
            newSource = "@weave 1 id: b1 title: \"Upgraded\"\nroot = Text(\"v2\")",
            newTitle = "Upgraded",
        )
        assertEquals(1, count)
        val row = dao.get(id)!!
        assertEquals("Upgraded", row.title)
        assertTrue(row.source.contains("v2"))

        dao.delete(id)
    }
}
