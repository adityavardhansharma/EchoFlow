package com.echoflow.weave

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionGeometryLint
import com.echoflow.weave.core.motion.MotionPhysicsWorld
import com.echoflow.weave.core.motion.ViewBox
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.core.widget.WidgetSizeClass
import com.echoflow.weave.core.widget.WidgetStyle
import com.echoflow.weave.runtime.WeaveStudioTemplates
import com.echoflow.weave.widget.WidgetBitmaps
import com.echoflow.weave.widget.WidgetStyleTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorldClassPolishTest {

    @Test
    fun allSixStudioTemplatesCompilePassMobileMotionLintAndFitAllWidgetSizes() {
        assertEquals(6, WeaveStudioTemplates.all.size)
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

        // Advance time with slow motion so impacts decay and prune cleanly
        world.sync(listOf(BodyMark(id = "still", x = 50.0, y = 30.0, r = 4.0, fixed = true)))
        repeat(40) {
            world.step(1.0 / 60.0, view, gravity = 0.0, links = emptyList(), fields = emptyList())
        }
        assertTrue("All expired shockwaves should prune cleanly", world.activeImpacts().isEmpty())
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
