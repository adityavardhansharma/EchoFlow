package com.echoflow.kine.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * Closed-form perceptual spring physics (SwiftUI / Bloodshot `(duration, bounce)` model).
 *
 * Evaluates exact position AND instantaneous velocity in O(1) at any timestamp `t >= 0`,
 * with exact initial velocity inheritance `v0` so interrupting a moving ease or spring
 * NEVER produces a velocity discontinuity or pop.
 */
data class KineSpring(
    val duration: Double,
    val bounce: Double = 0.0,
    val name: String = "custom",
) {
    val safeDuration: Double = duration.coerceIn(0.04, MAX_DURATION_SEC)

    /** Natural angular frequency ω = 2π / duration (rad/s). */
    val omega: Double = (2.0 * PI) / safeDuration

    /** Damping ratio ζ = 1 - bounce (critical when bounce == 0, underdamped when bounce > 0). */
    val zeta: Double = (1.0 - bounce).coerceIn(0.12, 2.5)

    val isPlayfulAccent: Boolean get() = bounce >= 0.45

    /** Result of evaluating a spring at elapsed time [tSec]. */
    data class Sample(val value: Double, val velocity: Double)

    /**
     * Evaluate spring moving from [from] toward [to] with initial velocity [v0] (units/sec)
     * at elapsed time [tSec] >= 0.
     */
    fun evaluate(from: Double, to: Double, v0: Double, tSec: Double): Sample {
        if (tSec <= 0.0) return Sample(from, v0)
        val x0 = from - to // displacement from target
        if (abs(x0) < 1e-9 && abs(v0) < 1e-9) return Sample(to, 0.0)
        val w = omega
        val z = zeta
        val t = tSec

        val (x, v) = when {
            abs(z - 1.0) < 1e-4 -> {
                // Critically damped: x(t) = (A + B*t) * e^(-w*t)
                val a = x0
                val b = v0 + w * x0
                val e = exp(-w * t)
                val pos = (a + b * t) * e
                val vel = (b - w * (a + b * t)) * e
                pos to vel
            }
            z < 1.0 -> {
                // Underdamped: x(t) = e^(-z*w*t) * (A*cos(wd*t) + B*sin(wd*t))
                val wd = w * sqrt(1.0 - z * z)
                val a = x0
                val b = (v0 + z * w * x0) / wd
                val e = exp(-z * w * t)
                val c = cos(wd * t)
                val s = sin(wd * t)
                val pos = e * (a * c + b * s)
                val vel = e * ((-z * w * a + wd * b) * c + (-z * w * b - wd * a) * s)
                pos to vel
            }
            else -> {
                // Overdamped: express strictly via the two negative real roots r1, r2 < 0
                // so exp(r1*t) and exp(r2*t) decay cleanly and never overflow cosh/sinh.
                val disc = w * sqrt(z * z - 1.0)
                val r1 = -z * w + disc // slower negative root
                val r2 = -z * w - disc // faster negative root
                val c1 = (v0 - r2 * x0) / (r1 - r2)
                val c2 = x0 - c1
                val e1 = exp(r1 * t)
                val e2 = exp(r2 * t)
                val pos = c1 * e1 + c2 * e2
                val vel = c1 * r1 * e1 + c2 * r2 * e2
                pos to vel
            }
        }
        return Sample(to + x, v)
    }

    /**
     * Conservative settling duration (seconds) after which a unit step is within [eps] of target.
     * Ensures underdamped springs like [JELLY] keep their full ring-out tail on the timeline.
     */
    fun settlingTimeSec(eps: Double = 0.001): Double {
        val decayRate = if (zeta < 1.0) zeta * omega else (zeta - sqrt((zeta * zeta - 1.0).coerceAtLeast(0.0))) * omega
        val safeDecay = decayRate.coerceAtLeast(0.25)
        val raw = (-ln(eps.coerceIn(1e-6, 0.1)) + 1.5) / safeDecay
        val upper = kotlin.math.max(safeDuration, MAX_SETTLE_SEC)
        return raw.coerceIn(safeDuration, upper)
    }

    companion object {
        const val MAX_DURATION_SEC = 10.0
        private const val MAX_SETTLE_SEC = 12.0
        // ── The House Five (reach for these first) ──────────────────────────────────
        /** Default crisp arrival: critically damped, pairs with `Ease.SNAP`. */
        val SNAPPY = KineSpring(0.34, 0.0, "snappy")

        /** Unhurried critically damped layout move. */
        val SMOOTH = KineSpring(0.48, 0.0, "smooth")

        /** Critically damped cinematic camera glide (push-ins, pans, reframes). */
        val CAMERA = KineSpring(0.56, 0.0, "camera")

        /** Tactile press or toggle with one subtle overshoot. */
        val TACTILE = KineSpring(0.36, 0.14, "tactile")

        /** House settle: 1.5% weight overshoot that reads as mass, not bounce. */
        val SETTLE = KineSpring(0.30, 0.20, "settle")

        // ── Expressive & Specialized Presets ────────────────────────────────────────
        /** Playful 27.5% overshoot — accents/badges/stickers only, never layout/type/camera! */
        val JELLY = KineSpring(0.28, 0.62, "jelly")
        val QUICK = KineSpring(0.24, 0.08, "quick")
        val BOUNCY = KineSpring(0.34, 0.24, "bouncy")
        val CRISP = KineSpring(0.20, 0.0, "crisp")
        val WEIGHTED = KineSpring(0.44, 0.04, "weighted")
        val CALM = KineSpring(0.50, 0.0, "calm")
        val HEAVY = KineSpring(0.68, 0.06, "heavy")

        fun byName(raw: String): KineSpring? = when (raw.trim().lowercase()) {
            "snappy", "default" -> SNAPPY
            "smooth" -> SMOOTH
            "camera", "cam" -> CAMERA
            "tactile", "press" -> TACTILE
            "settle", "land" -> SETTLE
            "jelly", "wiggle" -> JELLY
            "quick", "fast" -> QUICK
            "bouncy", "bounce" -> BOUNCY
            "crisp" -> CRISP
            "weighted", "weight" -> WEIGHTED
            "calm" -> CALM
            "heavy" -> HEAVY
            else -> null
        }
    }
}
