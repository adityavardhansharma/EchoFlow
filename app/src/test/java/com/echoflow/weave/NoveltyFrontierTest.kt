package com.echoflow.weave

import android.view.Surface
import com.echoflow.weave.compose.WeaveStateInspector
import com.echoflow.weave.compose.motion.MotionCardExporter
import com.echoflow.weave.compose.motion.MotionSoundEngine
import com.echoflow.weave.compose.motion.MotionTiltMapper
import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.EvalContext
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionGeometryLint
import com.echoflow.weave.core.motion.MotionPhysicsWorld
import com.echoflow.weave.core.motion.PhysicsImpact
import com.echoflow.weave.core.motion.ViewBox
import com.echoflow.weave.core.program.Compiler
import com.echoflow.weave.runtime.WeaveStudioTemplates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoveltyFrontierTest {

    @Test
    fun tiltGravityAcceleratesBodiesLaterallyAndDrainsRadiusTaggedImpacts() {
        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val world = MotionPhysicsWorld()
        world.sync(listOf(BodyMark(id = "orb", x = 80.0, y = 30.0, r = 4.0, bounce = 0.9)))

        // Strong rightward tilt gravity pushes orb into the right wall and produces a radius-tagged impact
        val drained = ArrayList<PhysicsImpact>()
        repeat(45) {
            world.step(1.0 / 60.0, view, gravity = 0.0, links = emptyList(), fields = emptyList(), gravityX = 140.0)
            drained += world.drainNewImpacts()
        }
        assertTrue("Expected rightward tilt gravity to cause wall impact", drained.isNotEmpty())
        assertEquals(4.0, drained.first().bodyRadius, 0.05)
        // Second drain immediately after should be empty
        assertTrue(world.drainNewImpacts().isEmpty())
    }

    @Test
    fun tiltMapperHandlesDisplayRotationsCleanly() {
        val portraitUpright = MotionTiltMapper.mapToScreenGravity(0f, 9.81f, Surface.ROTATION_0)
        assertEquals(0.0, portraitUpright.x, 0.01)
        assertEquals(1.0, portraitUpright.y, 0.01)

        // Tilting phone right in portrait produces negative ax -> positive screen gravityX
        val portraitTiltRight = MotionTiltMapper.mapToScreenGravity(-9.81f, 0f, Surface.ROTATION_0)
        assertEquals(1.0, portraitTiltRight.x, 0.01)
        assertEquals(0.0, portraitTiltRight.y, 0.01)

        val rot90 = MotionTiltMapper.mapToScreenGravity(9.81f, 0f, Surface.ROTATION_90)
        assertEquals(0.0, rot90.x, 0.01)
        assertEquals(-1.0, rot90.y, 0.01)
    }

    @Test
    fun pentatonicSoundEngineMapsRadiusToScaleAndRateLimitsBursts() {
        val played = ArrayList<Double>()
        val engine = MotionSoundEngine(minIntervalMs = 80L, maxNotesPerBurst = 2) { f, _, _, _ ->
            played += f
        }
        val smallFreq = MotionSoundEngine.frequencyForRadius(3.5)
        val largeFreq = MotionSoundEngine.frequencyForRadius(8.0)
        assertTrue("Smaller orb ($smallFreq Hz) should chime higher than larger orb ($largeFreq Hz)", smallFreq > largeFreq)

        val impacts = listOf(
            PhysicsImpact(10.0, 20.0, intensity = 0.9, bodyRadius = 3.5),
            PhysicsImpact(30.0, 20.0, intensity = 0.7, bodyRadius = 6.0),
            PhysicsImpact(50.0, 20.0, intensity = 0.5, bodyRadius = 8.0),
        )
        // First burst plays at most maxNotesPerBurst (2)
        assertEquals(2, engine.trigger(impacts, nowMs = 1_000L))
        // Within cooldown window (40ms < 80ms) plays 0
        assertEquals(0, engine.trigger(impacts, nowMs = 1_040L))
        // After cooldown window (100ms >= 80ms) plays again
        assertEquals(2, engine.trigger(impacts, nowMs = 1_100L))
        assertEquals(4, played.size)
    }

    @Test
    fun studioCardExporterRendersHighDpiFramedCardWithLiveMarks() {
        val tpl = WeaveStudioTemplates.all.first { it.id == "studio_tilt_marimba" }
        val program = Compiler.compile(tpl.source, BuiltinCatalog)
        assertEquals(emptyList<String>(), program.errors.map { it.toString() })

        val session = Session(program, EvalContext())
        val cv = session.nodes().first { it.type == "Canvas" }
        val scene = MotionCompiler.compile(cv)
        assertTrue("Tilt Marimba should enable tilt", scene.tilt)
        assertTrue("Tilt Marimba should enable sound", scene.sound)
        assertTrue("Tilt Marimba should pass mobile MotionGeometryLint", MotionGeometryLint.lint(scene).passed)

        val bmp = MotionCardExporter.renderStudioCard(
            scene = scene,
            title = "Tilt Gravity Marimba",
            caption = "5 pentatonic orbs colliding at 120Hz",
            beatBadge = "Live",
            widthPx = 1080,
            heightPx = 760,
            liveMarks = scene.marks,
        )
        assertEquals(1080, bmp.width)
        assertEquals(760, bmp.height)

        // Canvas(tilt: true) with omitted gravity must default to 95.0 (not 0.0)
        val tiltDefaultProg = Compiler.compile(
            """
            @weave 1 id: tilt_def title: "Tilt Default"
            root = Canvas(view: [0, 0, 100, 60], tilt: true) [
              body(id: "b1", x: 50, y: 30, r: 5)
            ]
            """.trimIndent(),
            BuiltinCatalog,
        )
        val tiltScene = MotionCompiler.compile(Session(tiltDefaultProg, EvalContext()).nodes().first { it.type == "Canvas" })
        assertTrue(tiltScene.tilt)
        assertEquals(95.0, tiltScene.gravity, 0.01)
    }

    @Test
    fun stateInspectorSummarizesAllTypesAndSessionTracksRedoSize() {
        val summary = WeaveStateInspector.summarize(
            mapOf(
                "count" to WNum.of(7.0),
                "ready" to WBool.TRUE,
                "name" to WStr("EchoFlow"),
                "items" to WList(listOf(WNum.of(1.0), WNum.of(2.0))),
                "res" to WRec.of("text" to WStr("Hi"), "loading" to WBool.FALSE),
            ),
        )
        assertEquals(5, summary.size)
        val byName = summary.associateBy { it.name }
        assertEquals("num", byName["count"]?.typeTag)
        assertEquals("7", byName["count"]?.preview)
        assertEquals("ai", byName["res"]?.typeTag)
        assertEquals("list[2]", byName["items"]?.typeTag)

        val prog = Compiler.compile(
            """
            @weave 1 id: hist_test title: "History"
            ${'$'}x = 1
            root = Button("Inc", onTap: !inc(${'$'}x))
            """.trimIndent(),
            BuiltinCatalog,
        )
        val s = Session(prog, EvalContext())
        val btn = s.nodes().first { it.type == "Button" }
        s.fire(btn.args["onTap"]!!)
        assertEquals(1, s.historySize)
        assertEquals(0, s.redoSize)
        s.fire(com.echoflow.weave.core.eval.WAction("undo", emptyList(), emptyList(), com.echoflow.weave.core.eval.Scope.EMPTY, com.echoflow.weave.core.parse.Span.NONE))
        assertEquals(0, s.historySize)
        assertEquals(1, s.redoSize)
    }
}
