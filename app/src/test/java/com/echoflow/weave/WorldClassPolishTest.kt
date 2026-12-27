package com.echoflow.weave

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionGeometryLint
import com.echoflow.weave.core.motion.MotionHandlesController
import com.echoflow.weave.core.motion.MotionPhysicsWorld
import com.echoflow.weave.core.motion.ViewBox
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WValue
import com.echoflow.data.AppDatabase
import com.echoflow.weave.runtime.WeaveStudioTemplates
import com.echoflow.weave.runtime.WeaveTool
import com.echoflow.weave.runtime.storage.WeaveLibraryRow
import com.echoflow.weave.widget.WeaveWidgets
import com.echoflow.weave.widget.WidgetBitmaps
import com.echoflow.weave.widget.WidgetRefresh
import com.echoflow.weave.widget.WidgetStyleTokens
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorldClassPolishTest {

    @Test
    fun allSixStudioTemplatesCompilePassMobileMotionLintAndFitAllWidgetSizes() {
        assertEquals(15, WeaveStudioTemplates.all.size)
        for (tpl in WeaveStudioTemplates.all) {
            val program = Compiler.compile(tpl.source, BuiltinCatalog)
            assertEquals("Template '${tpl.id}' compile errors: ${program.errors}", emptyList<String>(), program.errors.map { it.toString() })

            val session = Session(program, EvalContext())
            val root = session.root()
            assertNotNull("Template '${tpl.id}' must produce a root node", root)

            // Every Canvas in any Studio template must compile and pass 360dp/412dp mobile geometry lint
            val canvases = session.nodes().filter { it.type == "Canvas" }
            val ev = session.evaluator()
            for (cv in canvases) {
                assertTrue("Canvas in '${tpl.id}' should be an advanced MotionScene", MotionCompiler.isAdvanced(cv))
                val scene = MotionCompiler.compile(cv, callFn = { fn, args -> ev.safeCall(fn, args) })
                val lint = MotionGeometryLint.lint(scene)
                assertTrue("Template '${tpl.id}' failed MotionGeometryLint: ${lint.errors}", lint.passed)
            }

            // Every template must fit WidgetProfile across all 4 responsive widget size classes
            for (sc in WidgetSizeClass.entries) {
                val ws = Session(program, EvalContext(widgetSize = sc.id))
                assertNotNull("Template '${tpl.id}' failed WidgetProfile.fitSession for $sc", WidgetProfile.fitSession(ws, sc))
            }
        }
    }

    @Test
    fun physicsWorldEmitsAndDecaysImpactShockwavesOnBouncesAndCollisions() {
        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val world = MotionPhysicsWorld()
        world.sync(
            listOf(
                BodyMark(id = "a", x = 20.0, y = 30.0, r = 5.0, vx = 60.0, vy = 0.0, bounce = 0.9),
                BodyMark(id = "b", x = 34.0, y = 30.0, r = 5.0, vx = -60.0, vy = 0.0, bounce = 0.9),
            ),
        )
        var sawImpact = false
        repeat(40) {
            world.step(1.0 / 60.0, view, gravity = 0.0, links = emptyList(), fields = emptyList())
            if (world.activeImpacts().isNotEmpty()) sawImpact = true
        }
        assertTrue("Expected elastic collision to record at least one PhysicsImpact shockwave", sawImpact)

        // Advance time AFTER removing every body so shockwaves still decay and prune cleanly
        world.sync(emptyList())
        repeat(40) {
            world.step(1.0 / 60.0, view, gravity = 0.0, links = emptyList(), fields = emptyList())
        }
        assertTrue("All expired shockwaves should prune cleanly even with zero bodies", world.activeImpacts().isEmpty())
    }

    @Test
    fun unitCircleTemplateHandleMatchesOrbitCoordinatesWithoutJumpingAcrossAxis() {
        val tpl = WeaveStudioTemplates.all.first { it.id == "studio_unit_circle" }
        val program = Compiler.compile(tpl.source, BuiltinCatalog)
        val session = Session(program, EvalContext())
        val cv = session.nodes().first { it.type == "Canvas" }
        val ev = session.evaluator()
        val scene = MotionCompiler.compile(cv, callFn = { fn, args -> ev.safeCall(fn, args) })
        val handle = scene.allMarks().filterIsInstance<HandleMark>().first()

        val handles = MotionHandlesController()
        handles.sync(scene.marks, scene.view)
        val updates = handles.stepAutoSpin(0.05, scene.marks, scene.view)
        assertEquals(1, updates.size)
        val nextPos = updates.first().pos
        val dist = hypot(nextPos.x - handle.x, nextPos.y - handle.y)
        assertTrue("First autoSpin step should move smoothly (< 2 view units), got $dist", dist < 2.0)
    }

    @Test
    fun manualWidgetRefreshRerunsNonPeriodicConsentedQueryAndUpdatesDataTimestamp() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getDatabase(ctx)
        val libId = "polish_manual_refresh_test"
        val src = """
            @weave 1 id: polish_manual_refresh title: "Live Ping"
            res = query("web.fetch", { url: "https://example.com/ping" })
            root = Metric("Calls", res.value)
        """.trimIndent()
        db.weaveLibraryDao().upsert(
            WeaveLibraryRow(
                id = libId,
                title = "Live Ping",
                icon = "bolt",
                source = src,
                stateJson = "{}",
                lazyJson = "{}",
                pinnedWidgetId = null,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        try {
            WeaveWidgets.setConsent(ctx, libId, setOf("web.fetch"))
            var calls = 0
            val fakeFetch = object : WeaveTool {
                override val name: String = "web.fetch"
                override fun consentText(args: WValue): String = "Fetch test"
                override suspend fun run(args: WValue): WValue {
                    calls++
                    return WNum.of(calls.toDouble())
                }
            }

            // First scheduled refresh runs the query once
            assertTrue(WidgetRefresh.refresh(ctx, libId, now = 10_000L, tools = mapOf("web.fetch" to fakeFetch)))
            assertEquals(1, calls)

            // Second scheduled refresh skips the non-periodic query
            assertTrue(!WidgetRefresh.refresh(ctx, libId, now = 20_000L, tools = mapOf("web.fetch" to fakeFetch)))
            assertEquals(1, calls)
            assertEquals(10_000L, WeaveWidgets.prefs(ctx).getLong("dataAt:$libId", 0L))

            // Manual refresh (forceQueries = true) re-runs the consented query and updates dataAt
            assertTrue(WidgetRefresh.refresh(ctx, libId, now = 30_000L, tools = mapOf("web.fetch" to fakeFetch), forceQueries = true))
            assertEquals(2, calls)
            assertEquals(30_000L, WeaveWidgets.prefs(ctx).getLong("dataAt:$libId", 0L))
        } finally {
            db.weaveLibraryDao().delete(libId)
        }
    }

    @Test
    fun upgradedWidgetBitmapsAndShellBackdropsRenderCleanlyAcrossAllFiveStyles() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        for (style in WidgetStyle.entries) {
            for (dark in listOf(false, true)) {
                val p = WidgetStyleTokens.resolve(ctx, style, dark = dark)
                val shell = WidgetStyleTokens.shellBackdrop(p, 360, 200, density = 2f)
                assertEquals(360, shell.width)
                assertEquals(200, shell.height)

                val spark = WidgetBitmaps.spark(listOf(2.0, 5.0, 3.5, 8.0, 7.2, 10.0), 220, 60, 4f)
                assertEquals(220, spark.width)

                val gauge = WidgetBitmaps.gauge(0.76f, "76%", "Goal", p, "primary", 180)
                assertEquals(180, gauge.width)

                val clock = WidgetBitmaps.clock(1_735_296_000_000L, p, 160, zoneId = "Asia/Tokyo")
                assertEquals(160, clock.width)
            }
        }
    }
}
