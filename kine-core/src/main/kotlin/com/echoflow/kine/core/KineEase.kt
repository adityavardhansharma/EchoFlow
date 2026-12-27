package com.echoflow.kine.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Analytic easing curves for KINE.
 *
 * Every curve provides BOTH its exact normalized value `value(u)` AND its closed-form
 * first derivative `slope(u) = d(value)/du` (bounded by [SLOPE_MAX]). That lets springs
 * interrupting a running ease inherit the exact instantaneous velocity, and lets the
 * 120fps renderer compute true velocity-driven 180° shutter motion blur.
 */
sealed interface KineEase {
    val name: String
    val isFloatyOnSpatial: Boolean get() = false

    /** Evaluate eased progress for normalized time [u] in `[0, 1]`. */
    fun value(u: Double): Double

    /** Exact analytic derivative `d(value)/du` at [u] in `[0, 1]`, clamped to `[-SLOPE_MAX, SLOPE_MAX]`. */
    fun slope(u: Double): Double

    data object Linear : KineEase {
        override val name = "linear"
        override fun value(u: Double) = u.coerceIn(0.0, 1.0)
        override fun slope(u: Double) = if (u in 0.0..1.0) 1.0 else 0.0
    }

    /** Keep for opacity, color, and light — flagged by the linter on spatial position/camera moves. */
    data object Smoothstep : KineEase {
        override val name = "smoothstep"
        override val isFloatyOnSpatial = true
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return t * t * (3.0 - 2.0 * t)
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return 6.0 * t * (1.0 - t)
        }
    }

    /** Ken Perlin's C2 smootherstep — velvet for luminance/glow/opacity, floaty on position. */
    data object Smoother : KineEase {
        override val name = "smoother"
        override val isFloatyOnSpatial = true
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return t * t * t * (t * (t * 6.0 - 15.0) + 10.0)
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return 30.0 * t * t * (1.0 - t) * (1.0 - t)
        }
    }

    data object QuadOut : KineEase {
        override val name = "quad_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            val r = 1.0 - t
            return 1.0 - r * r
        }
        override fun slope(u: Double): Double = 2.0 * (1.0 - u.coerceIn(0.0, 1.0))
    }

    data object QuadInOut : KineEase {
        override val name = "quad_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 2.0 * t * t else 1.0 - (-2.0 * t + 2.0).let { it * it } / 2.0
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 4.0 * t else 4.0 * (1.0 - t)
        }
    }

    data object CubicIn : KineEase {
        override val name = "cubic_in"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return t * t * t
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return 3.0 * t * t
        }
    }

    data object CubicOut : KineEase {
        override val name = "cubic_out"
        override fun value(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 1.0 - r * r * r
        }
        override fun slope(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 3.0 * r * r
        }
    }

    data object CubicInOut : KineEase {
        override val name = "cubic_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 4.0 * t * t * t else 1.0 - (2.0 - 2.0 * t).let { it * it * it } / 2.0
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 12.0 * t * t else 12.0 * (1.0 - t) * (1.0 - t)
        }
    }

    data object QuartOut : KineEase {
        override val name = "quart_out"
        override fun value(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 1.0 - r * r * r * r
        }
        override fun slope(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 4.0 * r * r * r
        }
    }

    data object QuartInOut : KineEase {
        override val name = "quart_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 8.0 * t * t * t * t else 1.0 - (2.0 - 2.0 * t).pow(4.0) / 2.0
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 32.0 * t * t * t else 32.0 * (1.0 - t).pow(3.0)
        }
    }

    data object QuintOut : KineEase {
        override val name = "quint_out"
        override fun value(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 1.0 - r.pow(5.0)
        }
        override fun slope(u: Double): Double {
            val r = 1.0 - u.coerceIn(0.0, 1.0)
            return 5.0 * r.pow(4.0)
        }
    }

    data object QuintInOut : KineEase {
        override val name = "quint_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 16.0 * t.pow(5.0) else 1.0 - (2.0 - 2.0 * t).pow(5.0) / 2.0
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) 80.0 * t.pow(4.0) else 80.0 * (1.0 - t).pow(4.0)
        }
    }

    data object ExpoIn : KineEase {
        override val name = "expo_in"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            if (t <= 0.0) return 0.0
            if (t >= 1.0) return 1.0
            return (2.0.pow(10.0 * t - 10.0) - EXPO_FLOOR) * EXPO_NORM
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return (EXPO_RATE * 2.0.pow(10.0 * t - 10.0) * EXPO_NORM).coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    data object ExpoOut : KineEase {
        override val name = "expo_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            if (t <= 0.0) return 0.0
            if (t >= 1.0) return 1.0
            return (1.0 - 2.0.pow(-10.0 * t)) * EXPO_NORM
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return (EXPO_RATE * 2.0.pow(-10.0 * t) * EXPO_NORM).coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    data object ExpoInOut : KineEase {
        override val name = "expo_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            if (t <= 0.0) return 0.0
            if (t >= 1.0) return 1.0
            return if (t < 0.5) {
                0.5 * (2.0.pow(20.0 * t - 10.0) - EXPO_FLOOR) * EXPO_NORM
            } else {
                1.0 - 0.5 * (2.0.pow(10.0 - 20.0 * t) - EXPO_FLOOR) * EXPO_NORM
            }
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            val s = if (t < 0.5) {
                10.0 * LN2 * 2.0.pow(20.0 * t - 10.0) * EXPO_NORM
            } else {
                10.0 * LN2 * 2.0.pow(10.0 - 20.0 * t) * EXPO_NORM
            }
            return s.coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    data object CircOut : KineEase {
        override val name = "circ_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            val r = t - 1.0
            return sqrt((1.0 - r * r).coerceAtLeast(0.0))
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            val r = 1.0 - t
            val denom = sqrt((1.0 - r * r).coerceAtLeast(0.0))
            return if (denom < 1e-6) SLOPE_MAX else (r / denom).coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    data object CircInOut : KineEase {
        override val name = "circ_in_out"
        override fun value(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            return if (t < 0.5) {
                (1.0 - sqrt((1.0 - 4.0 * t * t).coerceAtLeast(0.0))) * 0.5
            } else {
                val r = -2.0 * t + 2.0
                (sqrt((1.0 - r * r).coerceAtLeast(0.0)) + 1.0) * 0.5
            }
        }
        override fun slope(u: Double): Double {
            val t = u.coerceIn(0.0, 1.0)
            val raw = if (t < 0.5) {
                val d = sqrt((1.0 - 4.0 * t * t).coerceAtLeast(0.0))
                if (d < 1e-6) SLOPE_MAX else (2.0 * t) / d
            } else {
                val r = 2.0 - 2.0 * t
                val d = sqrt((1.0 - r * r).coerceAtLeast(0.0))
                if (d < 1e-6) SLOPE_MAX else r / d
            }
            return raw.coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    /** Calibrated 5.7% overshoot (c1 = 1.25) — reads as physical settle rather than cartoon bounce. */
    data object BackOut : KineEase {
        override val name = "back_out"
        override fun value(u: Double): Double {
            val r = u.coerceIn(0.0, 1.0) - 1.0
            return 1.0 + (BACK_C1 + 1.0) * r * r * r + BACK_C1 * r * r
        }
        override fun slope(u: Double): Double {
            val r = u.coerceIn(0.0, 1.0) - 1.0
            return 3.0 * (BACK_C1 + 1.0) * r * r + 2.0 * BACK_C1 * r
        }
    }

    /** Counter-pose anticipation pull-back followed by an explosive snap arrival. */
    data object Anticipate : KineEase {
        override val name = "anticipate"
        override fun value(u: Double): Double = ANTICIPATE_BEZIER.value(u)
        override fun slope(u: Double): Double = ANTICIPATE_BEZIER.slope(u)
    }

    /** Symmetric hop impulse `sin(pi * u)` — starts at 0, peaks at 1 at midpoint, returns to 0. */
    data object Hop : KineEase {
        override val name = "hop"
        override fun value(u: Double): Double = sin(PI * u.coerceIn(0.0, 1.0))
        override fun slope(u: Double): Double = PI * cos(PI * u.coerceIn(0.0, 1.0))
    }

    /** Exact cubic-bezier(x1, y1, x2, y2) with Newton-Raphson inversion and closed-form dy/dx. */
    data class Bezier(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double,
        override val name: String = "bezier",
    ) : KineEase {
        private val cx1 = x1.coerceIn(0.0, 1.0)
        private val cx2 = x2.coerceIn(0.0, 1.0)

        private fun sampleX(t: Double): Double {
            val u = 1.0 - t
            return 3.0 * u * u * t * cx1 + 3.0 * u * t * t * cx2 + t * t * t
        }

        private fun sampleY(t: Double): Double {
            val u = 1.0 - t
            return 3.0 * u * u * t * y1 + 3.0 * u * t * t * y2 + t * t * t
        }

        private fun sampleDx(t: Double): Double {
            val u = 1.0 - t
            return 3.0 * u * u * cx1 + 6.0 * u * t * (cx2 - cx1) + 3.0 * t * t * (1.0 - cx2)
        }

        private fun sampleDy(t: Double): Double {
            val u = 1.0 - t
            return 3.0 * u * u * y1 + 6.0 * u * t * (y2 - y1) + 3.0 * t * t * (1.0 - y2)
        }

        private fun solveParam(x: Double): Double {
            if (x <= 0.0) return 0.0
            if (x >= 1.0) return 1.0
            var t = x
            // 6 Newton-Raphson iterations
            repeat(6) {
                val err = sampleX(t) - x
                if (abs(err) < 1e-7) return t
                val dx = sampleDx(t)
                if (abs(dx) < 1e-7) return@repeat
                t = (t - err / dx).coerceIn(0.0, 1.0)
            }
            // Bisection fallback for steep handles
            var lo = 0.0
            var hi = 1.0
            t = x
            repeat(20) {
                val cur = sampleX(t)
                if (abs(cur - x) < 1e-7) return t
                if (cur < x) lo = t else hi = t
                t = 0.5 * (lo + hi)
            }
            return t
        }

        override fun value(u: Double): Double {
            val x = u.coerceIn(0.0, 1.0)
            if (x <= 0.0) return 0.0
            if (x >= 1.0) return 1.0
            return sampleY(solveParam(x))
        }

        override fun slope(u: Double): Double {
            val x = u.coerceIn(0.0, 1.0)
            val t = solveParam(x)
            val dx = sampleDx(t)
            val dy = sampleDy(t)
            if (abs(dx) < 1e-6) {
                // Resolve 0/0 limit when a handle coincides with its endpoint (e.g. Bezier(0,0,1,1))
                if (abs(dy) < 1e-6) {
                    val ddx = if (t < 0.5) 6.0 * cx2 else 6.0 * (1.0 - cx1)
                    val ddy = if (t < 0.5) 6.0 * y2 else 6.0 * (1.0 - y1)
                    if (abs(ddx) > 1e-6) return (ddy / ddx).coerceIn(-SLOPE_MAX, SLOPE_MAX)
                    if (abs(ddy) < 1e-6) return 1.0 // degenerate linear Bezier(0,0,1,1) -> slope 1
                    return if (ddy >= 0.0) SLOPE_MAX else -SLOPE_MAX
                }
                return if (dy >= 0.0) SLOPE_MAX else -SLOPE_MAX
            }
            return (dy / dx).coerceIn(-SLOPE_MAX, SLOPE_MAX)
        }
    }

    companion object {
        const val SLOPE_MAX = 64.0
        private const val BACK_C1 = 1.25
        private val LN2 = ln(2.0)
        private val EXPO_RATE = 10.0 * LN2
        private const val EXPO_FLOOR = 0.0009765625 // 2^-10
        private const val EXPO_NORM = 1.0009775171065494 // 1 / (1 - 2^-10)

        /** Default arrival: Apple / Linear feel — 6.25x launch velocity, dead-calm landing. */
        val SNAP = Bezier(0.16, 1.0, 0.30, 1.0, "snap")

        /** After Effects 85/85 speed graph: idles, whips through the middle, brakes smoothly. */
        val WHIP = Bezier(0.85, 0.0, 0.15, 1.0, "whip")

        /** Gentle, unhurried editorial arrival. */
        val GLIDE = Bezier(0.22, 1.0, 0.36, 1.0, "glide")

        /** Hardest launch, long sleek deceleration tail. */
        val CRISP = Bezier(0.10, 1.0, 0.22, 1.0, "crisp")

        /** Clean acceleration off-screen. */
        val EXIT = Bezier(0.70, 0.0, 0.84, 0.0, "exit")

        /** Slight pull-back anticipation then explosive arrival. */
        private val ANTICIPATE_BEZIER = Bezier(0.36, -0.32, 0.16, 1.0, "anticipate")

        /** Confident editorial overshoot. */
        val OVERSHOOT = Bezier(0.18, 1.16, 0.32, 1.0, "overshoot")

        /** Cinematic camera push/pan glide. */
        val CAMERA = Bezier(0.32, 0.0, 0.12, 1.0, "camera")

        fun byName(raw: String): KineEase? = when (raw.trim().lowercase()) {
            "linear", "none" -> Linear
            "snap", "arrive" -> SNAP
            "whip", "rush" -> WHIP
            "glide", "soft" -> GLIDE
            "crisp", "fast" -> CRISP
            "exit", "leave" -> EXIT
            "camera", "cam" -> CAMERA
            "anticipate", "windup" -> Anticipate
            "overshoot", "pop" -> OVERSHOOT
            "hop", "pulse" -> Hop
            "smoothstep", "smooth" -> Smoothstep
            "smoother" -> Smoother
            "quad_out", "quadout" -> QuadOut
            "quad_in_out", "quadinout" -> QuadInOut
            "cubic_in", "cubicin" -> CubicIn
            "cubic_out", "cubicout", "out" -> CubicOut
            "cubic_in_out", "cubicinout", "io", "inout" -> CubicInOut
            "quart_out", "quartout" -> QuartOut
            "quart_in_out", "quartinout" -> QuartInOut
            "quint_out", "quintout" -> QuintOut
            "quint_in_out", "quintinout" -> QuintInOut
            "expo_in", "expoin" -> ExpoIn
            "expo_out", "expoout", "expo" -> ExpoOut
            "expo_in_out", "expoinout" -> ExpoInOut
            "circ_out", "circout" -> CircOut
            "circ_in_out", "circinout" -> CircInOut
            "back_out", "backout", "back" -> BackOut
            else -> null
        }
    }
}
