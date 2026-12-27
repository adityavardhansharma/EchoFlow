package com.echoflow.weave.core

import com.echoflow.weave.core.catalog.BuiltinCatalog
import com.echoflow.weave.core.eval.Session
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.Bounds
import com.echoflow.weave.core.motion.BoxMark
import com.echoflow.weave.core.motion.CameraTarget
import com.echoflow.weave.core.motion.CircleMark
import com.echoflow.weave.core.motion.ConnectMark
import com.echoflow.weave.core.motion.FieldMark
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.LabelMark
import com.echoflow.weave.core.motion.MagicMove
import com.echoflow.weave.core.motion.MotionBeat
import com.echoflow.weave.core.motion.MotionCamera
import com.echoflow.weave.core.motion.MotionCompiler
import com.echoflow.weave.core.motion.MotionGeometryLint
import com.echoflow.weave.core.motion.MotionHandlesController
import com.echoflow.weave.core.motion.MotionParticlesEngine
import com.echoflow.weave.core.motion.MotionPhysicsWorld
import com.echoflow.weave.core.motion.MotionScene
import com.echoflow.weave.core.motion.ParticlesMark
import com.echoflow.weave.core.motion.PlotMark
import com.echoflow.weave.core.motion.Rk4Spring
import com.echoflow.weave.core.motion.SpringLinkMark
import com.echoflow.weave.core.motion.Vec2
import com.echoflow.weave.core.motion.ViewBox
import com.echoflow.weave.core.program.Compiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class MotionEngineTest {

    private fun compileAndSession(src: String): Session {
        val p = Compiler.compile(src, BuiltinCatalog)
        assertEquals("Unexpected compile errors: ${p.errors}", emptyList<String>(), p.errors.map { it.toString() })
        return Session(p, W.ctx())
    }

    @Test
    fun proceduralMotionAndLayoutBuiltinsEvaluateCleanly() {
        val s = compileAndSession(
            """
            ${'$'}t = 0.5
            w = wave(${'$'}t, 1, 10)
            pt = orbit(50, 30, 15, 15, 0)
            pp = pingpong(0, 10, 0.5, 1)
            n = noise(1.2, 3.4)
            e = ease(0.5, "inOut")
            row = rowLayout(3, 6, 26, 88, 2)
            grid = gridLayout(4, 2, 6, 8, 88, 44, 3)
            ring = ringLayout(4, 50, 30, 20)
            tree = treeLayout([1, 2], 6, 8, 88, 44)
            root = Column [
              Text("{round(pp)}|{e}|{len(row)}|{len(grid)}|{len(tree)}|{round(pt.x)}"),
              Canvas(view: [0, 0, 100, 60], label: "Motion", playing: true) [
                map(ring, p => circle(p.x, p.y, 3, fill: primary)),
                plot(fn: x => 30 + sin(x * 0.1) * 12, domain: [10, 90], samples: 20)
              ]
            ]
            """.trimIndent(),
        )
        val tree = s.root()!!
        val summary = (tree.children[0].args["content"] as WStr).v
        assertEquals("10|0.5|3|4|3|65", summary)

        val canvas = tree.children[1]
        assertTrue(MotionCompiler.isAdvanced(canvas))
        val ev = s.evaluator()
        val scene = MotionCompiler.compile(canvas, callFn = { fn, args -> ev.safeCall(fn, args) })
        val circles = scene.marks.filterIsInstance<CircleMark>()
        assertEquals(4, circles.size)
        val plot = scene.marks.filterIsInstance<PlotMark>().single()
        assertEquals(21, plot.points.size)
        assertTrue(plot.points.all { it.y in 17.0..43.0 })
    }

    @Test
    fun magicMoveInterpolatesIdMatchedMarksAndSnapsInReducedMotion() {
        val scene = MotionScene(
            view = ViewBox(0.0, 0.0, 100.0, 60.0),
            playing = true,
            controls = true,
            captions = true,
            physics = false,
            gravity = 0.0,
            interactiveCamera = false,
            loop = true,
            beats = listOf(
                MotionBeat(
                    index = 0,
                    caption = "Start at left",
                    durationMs = 1000L,
                    ease = "linear",
                    marks = listOf(
                        BoxMark(id = "card", x = 10.0, y = 20.0, w = 20.0, h = 14.0, label = "A", tone = "neutral"),
                        LabelMark(id = "old", x = 50.0, y = 10.0, content = "Step 1"),
                    ),
                ),
                MotionBeat(
                    index = 1,
                    caption = "Slide to right",
                    durationMs = 1000L,
                    ease = "linear",
                    marks = listOf(
                        BoxMark(id = "card", x = 60.0, y = 20.0, w = 24.0, h = 14.0, label = "B", tone = "primary"),
                        LabelMark(id = "new", x = 50.0, y = 10.0, content = "Step 2"),
                    ),
                    camera = CameraTarget(focusIds = listOf("card"), zoom = 1.0, pad = 6.0),
                ),
            ),
            marks = emptyList(),
        )

        // Mid-transition into beat 1 (transition window is 450ms -> 225ms is t=0.5)
        val mid = MagicMove.evaluate(scene, timeMs = 1225L, reducedMotion = false)
        assertEquals(1, mid.beatIndex)
        assertEquals("Slide to right", mid.caption)
        val card = mid.marks.filterIsInstance<BoxMark>().single { it.id == "card" }
        assertEquals(35.0, card.x, 1.5)
        assertEquals(22.0, card.w, 0.5)
        assertTrue(mid.marks.any { it.id == "old" && it.opacity < 0.5 })

        // Reduced motion snaps immediately to beat 1 final positions
        val snapped = MagicMove.evaluate(scene, timeMs = 1050L, reducedMotion = true)
        val snappedCard = snapped.marks.filterIsInstance<BoxMark>().single { it.id == "card" }
        assertEquals(60.0, snappedCard.x, 1e-6)
        assertEquals("B", snappedCard.label)
        assertFalse(snapped.marks.any { it.id == "old" })

        // Looping wraps past totalDurationMs (2000ms) back to beat 0
        val wrapped = MagicMove.evaluate(scene, timeMs = 2500L, reducedMotion = true)
        assertEquals(0, wrapped.beatIndex)
    }

    @Test
    fun motionCameraFramesFocusIdsAndInvertsScreenCoordinates() {
        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val cam = MotionCamera(view)
        val bounds = mapOf(
            "a" to Bounds(10.0, 20.0, 30.0, 36.0),
            "b" to Bounds(36.0, 20.0, 56.0, 36.0),
        )
        val target = CameraTarget(focusIds = listOf("a", "b"), pad = 4.0)

        repeat(120) {
            cam.step(1.0 / 60.0, target, view, bounds, reducedMotion = false)
        }
        assertEquals(33.0, cam.center.x, 0.4)
        assertEquals(28.0, cam.center.y, 0.4)
        assertTrue("Expected zoomed-in framing, got ${cam.zoom}", cam.zoom in 1.5..2.2)

        cam.zoomBy(1.5)
        cam.panByViewDelta(4.0, -3.0, view)
        val pt = Vec2(42.5, 19.25)
        val px = cam.viewToScreen(pt, view, 800.0, 480.0)
        val back = cam.screenToView(px.x, px.y, view, 800.0, 480.0)
        assertEquals(pt.x, back.x, 1e-6)
        assertEquals(pt.y, back.y, 1e-6)
    }

    @Test
    fun rk4SpringAnd2DPhysicsBounceCollideLinkAndFling() {
        val spring = Rk4Spring(value = 0.0, stiffness = 220.0, damping = 26.0)
        repeat(120) { spring.step(target = 100.0, dtSec = 1.0 / 60.0) }
        assertEquals(100.0, spring.value, 0.05)

        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val world = MotionPhysicsWorld()
        val anchor = BodyMark(id = "anchor", x = 50.0, y = 10.0, r = 3.0, fixed = true)
        val bob = BodyMark(id = "bob", x = 50.0, y = 45.0, r = 5.0, bounce = 0.85)
        val freeBall = BodyMark(id = "ball", x = 20.0, y = 20.0, r = 5.0, vy = 0.0, bounce = 0.8)
        val link = SpringLinkMark(from = "anchor", to = "bob", rest = 20.0, stiffness = 140.0, damping = 8.0)

        world.sync(listOf(anchor, bob, freeBall))
        var bouncedUp = false
        var hitFloor = false
        repeat(180) {
            world.step(1.0 / 60.0, view, gravity = 90.0, links = listOf(link), fields = emptyList())
            val s = world.bodyState("ball")!!
            if (s.y >= view.h - s.r - 0.5) hitFloor = true
            if (hitFloor && s.vy < -5.0) bouncedUp = true
        }
        assertTrue("Free ball should fall to floor under gravity", hitFloor)
        assertTrue("Free ball should bounce upward off floor", bouncedUp)

        assertEquals(10.0, world.bodyState("anchor")!!.y, 1e-6)
        assertTrue(world.bodyState("bob")!!.y in 25.0..48.0)

        assertTrue(world.grabBody("ball", Vec2(30.0, 30.0)))
        world.moveGrabbed(Vec2(45.0, 25.0), dtSec = 0.05, view = view)
        world.moveGrabbed(Vec2(60.0, 20.0), dtSec = 0.05, view = view)
        world.releaseGrabbed()
        val flung = world.bodyState("ball")!!
        assertTrue("Expected strong rightward fling velocity, got ${flung.vx}", flung.vx > 80.0)
    }

    @Test
    fun motionHandlesConstrainSnapTriggerHapticsAndTakeoverAutoSpin() {
        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val ctrl = MotionHandlesController()
        val orbitHandle = HandleMark(
            id = "theta",
            placeState = "angle",
            x = 70.0,
            y = 30.0,
            constraint = "orbit",
            boundsList = listOf(50.0, 30.0, 20.0),
            snap = 15.0,
            autoSpin = 60.0,
            haptic = true,
        )
        ctrl.sync(listOf(orbitHandle), view)

        val spinUpdates = ctrl.stepAutoSpin(0.5, listOf(orbitHandle), view)
        assertEquals(1, spinUpdates.size)
        assertEquals(30.0, spinUpdates.single().scalarValue, 1.0)

        val u1 = ctrl.beginDrag(orbitHandle, Vec2(70.0, 30.0), view)
        assertEquals(20.0, hypot(u1.pos.x - 50.0, u1.pos.y - 30.0), 1e-4)
        val u2 = ctrl.dragTo(orbitHandle, Vec2(67.0, 40.0), view)
        assertEquals(30.0, u2.scalarValue, 1e-4)
        assertTrue("Crossing 15° snap detent should trigger haptic tick", u2.hapticTick)

        assertTrue(ctrl.stepAutoSpin(0.5, listOf(orbitHandle), view).isEmpty())
        ctrl.endDrag()

        val lineHandle = HandleMark(
            id = "slider",
            placeState = "k",
            x = 50.0,
            y = 50.0,
            constraint = "line",
            boundsList = listOf(10.0, 50.0, 90.0, 50.0),
        )
        ctrl.sync(listOf(lineHandle), view)
        val uLine = ctrl.beginDrag(lineHandle, Vec2(120.0, 20.0), view)
        assertEquals(90.0, uLine.pos.x, 1e-6)
        assertEquals(50.0, uLine.pos.y, 1e-6)
        assertEquals(1.0, uLine.scalarValue, 1e-6)
    }

    @Test
    fun particlesTrailsAndFlowPulsesSimulateDeterministically() {
        val engine = MotionParticlesEngine(seed = 42L)
        val emitter = ParticlesMark(id = "sparks", x = 50.0, y = 30.0, rate = 30.0, speed = 20.0, gravity = 0.0, life = 1.0)
        val field = FieldMark(x = 50.0, y = 30.0, mode = "swirl", strength = 50.0, radius = 40.0, touch = true)
        val a = BoxMark(id = "a", x = 10.0, y = 24.0, w = 20.0, h = 12.0, label = "Client")
        val b = BoxMark(id = "b", x = 70.0, y = 24.0, w = 20.0, h = 12.0, label = "Server")
        val conn = ConnectMark(id = "c1", from = "a", to = "b", curve = 8.0, flow = true)

        repeat(20) { step ->
            val dot = CircleMark(id = "orb", x = 20.0 + step * 3.0, y = 30.0, r = 3.0, trail = 10)
            engine.step(0.05, listOf(emitter, dot, a, b, conn), listOf(field), touchPos = Vec2(60.0, 25.0))
        }

        assertTrue("Emitter should spawn active particles", engine.activeParticles().isNotEmpty())
        val trails = engine.activeTrails(listOf(CircleMark(id = "orb", x = 80.0, y = 30.0, r = 3.0, trail = 10)))
        assertEquals(1, trails.size)
        assertEquals(10, trails.single().points.size)

        val bounds = MotionScene.indexBounds(listOf(a, b))
        val flows = engine.evaluateFlows(timeSec = 0.4, marks = listOf(a, b, conn), boundsById = bounds)
        assertEquals(3, flows.size)
        assertTrue(flows.all { it.x in 28.0..72.0 })
    }

    @Test
    fun motionGeometryLintPassesCleanMobileSceneAndCatchesDefects() {
        val clean = MotionScene(
            view = ViewBox(0.0, 0.0, 100.0, 60.0),
            playing = true,
            controls = true,
            captions = true,
            physics = false,
            gravity = 0.0,
            interactiveCamera = false,
            loop = true,
            beats = listOf(
                MotionBeat(
                    index = 0,
                    caption = "Step 1",
                    durationMs = 1500L,
                    marks = listOf(
                        BoxMark(id = "left", x = 8.0, y = 20.0, w = 32.0, h = 16.0, label = "Input"),
                        BoxMark(id = "right", x = 60.0, y = 20.0, w = 32.0, h = 16.0, label = "Output"),
                        ConnectMark(id = "edge", from = "left", to = "right", flow = true),
                    ),
                ),
                MotionBeat(
                    index = 1,
                    caption = "Step 2",
                    durationMs = 1500L,
                    marks = listOf(
                        BoxMark(id = "left", x = 8.0, y = 20.0, w = 32.0, h = 16.0, label = "Input", tone = "secondary"),
                        BoxMark(id = "right", x = 60.0, y = 20.0, w = 32.0, h = 16.0, label = "Done", tone = "primary"),
                        ConnectMark(id = "edge", from = "left", to = "right", flow = true),
                    ),
                ),
            ),
            marks = emptyList(),
        )
        val cleanReport = MotionGeometryLint.lint(clean)
        assertTrue("Clean scene should pass lint: ${cleanReport.issues}", cleanReport.passed)
        assertTrue("Clean scene should have zero warnings: ${cleanReport.warnings}", cleanReport.warnings.isEmpty())

        val broken = clean.copy(
            beats = listOf(
                MotionBeat(
                    index = 0,
                    caption = "Broken",
                    durationMs = 1000L,
                    marks = listOf(
                        BoxMark(id = "a", x = 10.0, y = 10.0, w = 30.0, h = 15.0, label = "A"),
                        BoxMark(id = "b", x = 20.0, y = 12.0, w = 30.0, h = 15.0, label = "B"),
                        BoxMark(id = "tiny", x = 80.0, y = 10.0, w = 4.0, h = 4.0, label = "TooSmall"),
                        LabelMark(id = "l1", x = 50.0, y = 45.0, content = "Overlap One"),
                        LabelMark(id = "l2", x = 51.0, y = 45.5, content = "Overlap Two"),
                        ConnectMark(id = "bad", from = "a", to = "missing_node"),
                    ),
                ),
            ),
        )
        val brokenReport = MotionGeometryLint.lint(broken)
        assertFalse(brokenReport.passed)
        val codes = brokenReport.issues.map { it.code }.toSet()
        assertTrue("DANGLING_ANCHOR" in codes)
        assertTrue("OVERLAP_BOX" in codes)
        assertTrue("OVERLAP_LABEL" in codes)
        assertTrue("TINY_BOX_TEXT" in codes)
    }

    @Test
    fun greptileReviewRegressionsAreFixed() {
        // 1. constraint: orbit stays a symbol (not WFn) + ImageMark preserved + easeOut/easeInOut respected
        val s = compileAndSession(
            """
            ${'$'}angle = 0
            root = Canvas(view: [0, 0, 100, 60], label: "Orbit", controls: true) [
              beat(caption: "A", duration: 1s, ease: easeOut) [
                handle("h1", value: ${'$'}angle, x: 70, y: 30, constraint: orbit, bounds: [50, 30, 20]),
                image(10, 10, 20, 20, src: "hero.png"),
                group(id: "g1", translate: [50, 0]) [
                  box(id: "child", x: 5, y: 20, w: 20, h: 12, label: "Moved")
                ]
              ],
              beat(caption: "B", duration: 1s, ease: easeInOut) [
                box(id: "child", x: 55, y: 20, w: 20, h: 12, label: "Moved")
              ]
            ]
            """.trimIndent(),
        )
        val scene = MotionCompiler.compile(s.root()!!)
        val h1 = scene.beats[0].marks.filterIsInstance<HandleMark>().single()
        assertEquals("orbit", h1.constraint)
        assertTrue(scene.beats[0].marks.any { it is com.echoflow.weave.core.motion.ImageMark })
        // Grouped child bounds reflect translate [50, 0]
        val idx = MotionScene.indexBounds(scene.beats[0].marks)
        assertEquals(55.0, idx["child"]!!.left, 1e-6)
        // Grouped continuous motion detected by hasContinuousMotion
        val groupedMotionScene = MotionScene(
            view = ViewBox(0.0, 0.0, 100.0, 60.0),
            playing = false, controls = false, captions = false, physics = false, gravity = 0.0, interactiveCamera = false, loop = false,
            beats = emptyList(),
            marks = listOf(com.echoflow.weave.core.motion.GroupMark(id = "g", children = listOf(ParticlesMark(x = 50.0, y = 30.0)))),
        )
        assertTrue(groupedMotionScene.hasContinuousMotion)

        // 2. Path handle moves via autoSpin and snap clamps inside bounds
        val view = ViewBox(0.0, 0.0, 100.0, 60.0)
        val ctrl = MotionHandlesController()
        val pathHandle = HandleMark(id = "p", placeState = "t", x = 10.0, y = 10.0, constraint = "path", boundsList = listOf(10.0, 10.0, 90.0, 10.0), autoSpin = 0.5)
        ctrl.sync(listOf(pathHandle), view)
        val spun = ctrl.stepAutoSpin(1.0, listOf(pathHandle), view).single()
        assertEquals(50.0, spun.pos.x, 1e-4)

        val snapBox = HandleMark(id = "sb", placeState = "v", x = 5.0, y = 5.0, constraint = "box", boundsList = listOf(3.0, 0.0, 7.0, 10.0), snap = 10.0)
        ctrl.sync(listOf(snapBox), view)
        val snapped = ctrl.beginDrag(snapBox, Vec2(7.0, 5.0), view)
        assertTrue("Snapped x must stay within [3, 7], got ${snapped.pos.x}", snapped.pos.x in 3.0..7.0)

        // 3. Physics: oversized body drag does not throw, exact-overlap separates, collisions clamp to walls
        val smallView = ViewBox(0.0, 0.0, 10.0, 10.0)
        val world = MotionPhysicsWorld()
        val huge = BodyMark(id = "huge", x = 5.0, y = 5.0, r = 6.0)
        world.sync(listOf(huge))
        assertTrue(world.grabBody("huge", Vec2(5.0, 5.0)))
        world.moveGrabbed(Vec2(8.0, 8.0), 0.016, smallView)
        world.releaseGrabbed()

        val world2 = MotionPhysicsWorld()
        val b1 = BodyMark(id = "b1", x = 20.0, y = 20.0, r = 5.0)
        val b2 = BodyMark(id = "b2", x = 20.0, y = 20.0, r = 5.0)
        world2.sync(listOf(b1, b2))
        world2.step(0.016, ViewBox(0.0, 0.0, 100.0, 60.0), gravity = 0.0, links = emptyList(), fields = emptyList())
        val s1 = world2.bodyState("b1")!!
        val s2 = world2.bodyState("b2")!!
        assertTrue("Identically placed bodies must separate", hypot(s2.x - s1.x, s2.y - s1.y) > 0.1)

        // Wall clamp after pairwise separation
        val world3 = MotionPhysicsWorld()
        world3.sync(listOf(BodyMark(id = "w1", x = 5.0, y = 30.0, r = 5.0), BodyMark(id = "w2", x = 12.0, y = 30.0, r = 5.0)))
        world3.step(0.016, ViewBox(0.0, 0.0, 100.0, 60.0), gravity = 0.0, links = emptyList(), fields = emptyList())
        assertTrue("Left body must stay inside view wall", world3.bodyState("w1")!!.x >= 5.0 - 1e-6)

        // 4. Path flow produces dots & hidden connectors produce zero dots
        val pe = MotionParticlesEngine()
        val pathFlow = com.echoflow.weave.core.motion.FlowMark(path = "M 10 10 L 90 10", count = 3)
        val pathDots = pe.evaluateFlows(0.25, listOf(pathFlow), emptyMap())
        assertEquals(3, pathDots.size)
        assertTrue(pathDots.all { it.x in 10.0..90.0 && kotlin.math.abs(it.y - 10.0) < 1e-6 })

        val hiddenConn = ConnectMark(id = "hc", from = "a", to = "b", flow = true, opacity = 0.0)
        val hiddenDots = pe.evaluateFlows(0.25, listOf(hiddenConn), mapOf("a" to Bounds(0.0, 0.0, 10.0, 10.0), "b" to Bounds(50.0, 0.0, 60.0, 10.0)))
        assertTrue("Zero-opacity connector should not emit flow dots", hiddenDots.isEmpty())
    }
}
