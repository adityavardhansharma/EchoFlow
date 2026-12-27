package com.echoflow.kine.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KineMathTest {

    @Test
    fun analyticEaseSlopesMatchFiniteDifferences() {
        val curves = listOf(
            KineEase.Linear,
            KineEase.Smoothstep,
            KineEase.Smoother,
            KineEase.QuadOut,
            KineEase.QuadInOut,
            KineEase.CubicIn,
            KineEase.CubicOut,
            KineEase.CubicInOut,
            KineEase.QuartOut,
            KineEase.QuartInOut,
            KineEase.QuintOut,
            KineEase.QuintInOut,
            KineEase.ExpoIn,
            KineEase.ExpoOut,
            KineEase.ExpoInOut,
            KineEase.CircOut,
            KineEase.CircInOut,
            KineEase.BackOut,
            KineEase.Anticipate,
            KineEase.Hop,
            KineEase.SNAP,
            KineEase.WHIP,
            KineEase.GLIDE,
            KineEase.CRISP,
            KineEase.EXIT,
            KineEase.OVERSHOOT,
            KineEase.CAMERA,
        )
        val eps = 1e-5
        for (curve in curves) {
            assertEquals("${curve.name} start", 0.0, curve.value(0.0), 1e-3)
            val expectedEnd = if (curve === KineEase.Hop) 0.0 else 1.0
            assertEquals("${curve.name} end", expectedEnd, curve.value(1.0), 1e-3)

            for (u in listOf(0.12, 0.31, 0.57, 0.83)) {
                val numeric = (curve.value(u + eps) - curve.value(u - eps)) / (2.0 * eps)
                val analytic = curve.slope(u)
                assertEquals("${curve.name} slope at $u", numeric, analytic, 0.02)
            }
        }
    }

    @Test
    fun springPreservesInitialVelocityAndSettlesCleanly() {
        val presets = listOf(
            KineSpring.SNAPPY,
            KineSpring.SMOOTH,
            KineSpring.CAMERA,
            KineSpring.TACTILE,
            KineSpring.SETTLE,
            KineSpring.JELLY,
            KineSpring.CRISP,
            KineSpring.HEAVY,
        )
        val eps = 1e-5
        for (sp in presets) {
            val start = sp.evaluate(from = 10.0, to = 110.0, v0 = 250.0, tSec = 0.0)
            assertEquals(10.0, start.value, 1e-9)
            assertEquals(250.0, start.velocity, 1e-9)

            // Derivative check mid-flight
            val t = 0.14
            val s0 = sp.evaluate(10.0, 110.0, 250.0, t - eps)
            val s1 = sp.evaluate(10.0, 110.0, 250.0, t + eps)
            val mid = sp.evaluate(10.0, 110.0, 250.0, t)
            val numVel = (s1.value - s0.value) / (2.0 * eps)
            assertEquals("${sp.name} velocity", numVel, mid.velocity, 0.05)

            // Settled at settlingTimeSec
            val end = sp.evaluate(10.0, 110.0, 0.0, sp.settlingTimeSec(0.001))
            assertTrue("${sp.name} settled: ${end.value}", abs(end.value - 110.0) < 1.0)
        }

        // Jelly must overshoot noticeably while SNAPPY must not
        val jellyPeak = (1..100).maxOf { i -> KineSpring.JELLY.evaluate(0.0, 100.0, 0.0, i * 0.005).value }
        val snappyPeak = (1..100).maxOf { i -> KineSpring.SNAPPY.evaluate(0.0, 100.0, 0.0, i * 0.005).value }
        assertTrue("Jelly should overshoot > 120, was $jellyPeak", jellyPeak > 120.0)
        assertTrue("Snappy should not overshoot > 100.1, was $snappyPeak", snappyPeak <= 100.1)
    }

    @Test
    fun oklabColorRoundTripAndPerceptualMix() {
        val coral = KineColor.parse("#FF4D2E")!!
        val lime = KineColor.parse("#C8FF3D")!!
        val roundTrip = KineColor.fromOklab(coral.toOklab())
        assertEquals(coral.red, roundTrip.red, 0.01f)
        assertEquals(coral.green, roundTrip.green, 0.01f)
        assertEquals(coral.blue, roundTrip.blue, 0.01f)

        val mid = KineColor.mix(coral, lime, 0.5)
        // Perceptual OKLab midpoint between coral and lime stays bright & warm, not muddy
        assertTrue("Midpoint should stay bright: r=${mid.red} g=${mid.green}", mid.red > 0.8f && mid.green > 0.65f)
    }

    @Test
    fun beatGridAndNoiseAreDeterministic() {
        val grid = BeatGrid(bpm = 128.0, fps = 60.0)
        assertEquals(60.0 / 128.0 * 4.0, grid.barSec(1.0), 1e-9)
        assertEquals(grid.beatSec(8.0), grid.barSec(2.0), 1e-9)
        val a = KineNoise.wiggle(1.37, 3.0, 12.0, seed = 42)
        val b = KineNoise.wiggle(1.37, 3.0, 12.0, seed = 42)
        assertEquals(a, b, 0.0)
    }
}
