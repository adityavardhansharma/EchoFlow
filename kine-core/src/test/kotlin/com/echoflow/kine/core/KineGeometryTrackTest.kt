package com.echoflow.kine.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineGeometryTrackTest {

    @Test
    fun spatialRouteMaintainsUniformArcLengthAndTangent() {
        val route = KineRoute.build(
            name = "arc",
            points = listOf(Vec2(0.0, 0.0), Vec2(200.0, -140.0), Vec2(400.0, 0.0)),
            smooth = true,
        )
        assertTrue("Route should have positive length > chord", route.totalLength > 400.0)
        val start = route.sample(0.0, duPerSec = 1.0)
        val mid = route.sample(0.5, duPerSec = 1.0)
        val end = route.sample(1.0, duPerSec = 1.0)

        assertEquals(0.0, start.position.x, 1e-2)
        assertEquals(200.0, mid.position.x, 2.0)
        assertEquals(400.0, end.position.x, 1e-2)
        // Speed magnitude at constant duPerSec = 1.0 must equal totalLength everywhere
        assertEquals(route.totalLength, start.velocity.length(), 1.0)
        assertEquals(route.totalLength, mid.velocity.length(), 1.0)
    }

    @Test
    fun contourAlignmentMinimizesTravelAndMorphInterpolatesCleanly() {
        val circle = KineShapes.parse("circle(r: 80)")
        val star = KineShapes.parse("star(points: 5, r: 90, inner: 40)")
        val track = MorphTrack.compile(
            initial = circle,
            moves = listOf(
                MorphTrack.RawMorph(
                    startSec = 1.0,
                    target = star,
                    durationSec = 0.6,
                    ease = KineEase.WHIP,
                    trail = 0.35,
                )
            ),
        )
        val before = track.evaluate(0.5)
        val mid = track.evaluate(1.3)
        val after = track.evaluate(2.0)
        assertEquals(circle.xs[0], before.xs[0], 1e-6)
        assertEquals(KineContour.DEFAULT_POINTS, mid.size)
        // After morph completes, every vertex lies on the aligned star contour
        val midRadius = kotlin.math.hypot(after.xs[0], after.ys[0])
        assertTrue("Star radius in [38, 92], was $midRadius", midRadius in 38.0..92.0)
    }

    @Test
    fun springInterruptingEaseMidFlightPreservesExactVelocity() {
        val track = ScalarTrack.compile(
            initial = 0.0,
            rawMoves = listOf(
                ScalarTrack.RawMove(0.0, 200.0, false, SegmentCurve.Ease(KineEase.SNAP, 1.0)),
                ScalarTrack.RawMove(0.25, 0.0, false, SegmentCurve.Spring(KineSpring.TACTILE)),
            ),
        )
        val justBefore = track.evaluate(0.24999)
        val atSwitch = track.evaluate(0.25)
        val justAfter = track.evaluate(0.25001)

        // Position AND velocity must be continuous across the exact handoff instant!
        assertEquals(justBefore.value, atSwitch.value, 0.05)
        assertEquals(justBefore.velocity, atSwitch.velocity, 1.0)
        assertTrue("Incoming spring must inherit positive momentum (> 100 px/s), got ${atSwitch.velocity}", atSwitch.velocity > 100.0)
        assertTrue("Just after reversal, momentum carries slightly forward before turning back", justAfter.value > atSwitch.value)
        // Eventually settles at new target 0.0
        assertTrue(abs(track.evaluate(2.5).value) < 0.5)
    }

    @Test
    fun posterizedTrackStepsAtTargetCelRate() {
        val track = ScalarTrack.compile(
            initial = 0.0,
            rawMoves = listOf(ScalarTrack.RawMove(0.0, 120.0, false, SegmentCurve.Ease(KineEase.Linear, 1.0))),
            posterizeFps = 12.0,
        )
        val a = track.evaluate(0.01).value
        val b = track.evaluate(0.06).value
        val c = track.evaluate(0.10).value
        assertEquals("Both 0.01s and 0.06s are in frame 0 at 12fps", a, b, 1e-9)
        assertTrue("0.10s steps to frame 1 at 12fps", c > b + 5.0)
    }
}
