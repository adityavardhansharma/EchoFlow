package com.echoflow.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** What EchoFlow is doing. Each state is the same dots in a different arrangement. */
enum class DotState {
    /** A resting disc, breathing. */
    Wait,

    /** A turning sphere. */
    Think,

    /** Ripples leaving the centre. */
    Search,

    /** A grid scanned from left to right. */
    Tool,

    /** Three clusters in orbit. */
    Delegate,

    /** Dots spiralling inward. */
    Recall,

    /** A travelling wave. */
    Write,
}

/**
 * The dots behind [DotOrb]: where each one belongs in every [DotState], and where it is now.
 *
 * Coordinates run from -1 to 1 across the orb. A state change only moves the targets, so dots
 * always travel from where they are and one arrangement flows into the next. Free of Compose, and
 * allocates nothing per frame.
 */
internal class DotField {
    val count = COUNT
    val x = FloatArray(COUNT)
    val y = FloatArray(COUNT)
    val radius = FloatArray(COUNT)
    val alpha = FloatArray(COUNT)

    /** Strength of the mesh glow, 0 to 1. */
    var glow = 0f
        private set

    private val target = FloatArray(4)

    init {
        // Every orb is born resting, so the first real state is something it moves into.
        snap(DotState.Wait, 0f)
    }

    /** Puts every dot exactly where [state] wants it, for still rendering. */
    fun snap(state: DotState, time: Float) {
        for (i in 0 until COUNT) {
            place(state, i, time, target)
            x[i] = target[0]
            y[i] = target[1]
            radius[i] = target[2]
            alpha[i] = target[3]
        }
        glow = glowOf(state)
    }

    /** Moves every dot toward [state] by [dt] seconds. */
    fun step(state: DotState, time: Float, dt: Float) {
        glow += (glowOf(state) - glow) * min(1f, dt * 3f)
        for (i in 0 until COUNT) {
            place(state, i, time, target)
            // Dots answer at slightly different speeds, which is what makes a change look like a
            // swarm rather than one image sliding into another.
            val follow = 1f - exp(-dt * (7f + (i * 37 % COUNT) / COUNT.toFloat() * 7f))
            if (state == DotState.Recall && hypot(target[0] - x[i], target[1] - y[i]) > RECALL_JUMP) {
                // This dot reached the centre and starts again at the rim: don't draw the trip back.
                x[i] = target[0]
                y[i] = target[1]
                alpha[i] = 0f
            } else {
                x[i] += (target[0] - x[i]) * follow
                y[i] += (target[1] - y[i]) * follow
            }
            radius[i] += (target[2] - radius[i]) * follow
            alpha[i] += (target[3] - alpha[i]) * follow
        }
    }

    companion object {
        private const val RINGS = 4

        /** A centre dot and four hexagonal rings: 1 + 6 + 12 + 18 + 24. */
        const val COUNT = 61
        private const val TAU = (2 * PI).toFloat()
        private const val GOLDEN = 2.39996f
        private const val GRID = 7
        private const val RECALL_JUMP = 0.6f

        private val ring = IntArray(COUNT)
        private val angle = FloatArray(COUNT)

        init {
            var i = 1
            for (r in 1..RINGS) {
                for (j in 0 until 6 * r) {
                    ring[i] = r
                    angle[i] = j / (6f * r) * TAU
                    i++
                }
            }
        }

        fun glowOf(state: DotState): Float = when (state) {
            DotState.Wait -> 0.25f
            DotState.Think -> 1f
            DotState.Search -> 0.7f
            DotState.Tool -> 0.6f
            DotState.Delegate -> 0.8f
            DotState.Recall -> 0.6f
            DotState.Write -> 0.35f
        }

        /** Writes x, y, radius and alpha of dot [i] at [t] seconds into [out]. */
        fun place(state: DotState, i: Int, t: Float, out: FloatArray) {
            when (state) {
                DotState.Wait -> {
                    val breath = 0.5f + 0.5f * sin(t * 1.6f - ring[i] * 0.5f)
                    val r = ring[i] * 0.5f / RINGS
                    out.set(cos(angle[i]) * r, sin(angle[i]) * r, 0.034f + 0.016f * breath, 0.4f + 0.4f * breath)
                }
                DotState.Think -> {
                    val y0 = 1f - 2f * (i + 0.5f) / COUNT
                    val q = sqrt(1f - y0 * y0)
                    val a = i * GOLDEN + t * 0.55f
                    val px = q * cos(a)
                    val pz = q * sin(a)
                    val noise = sin(px * 2.3f + t * 1.1f) * cos(y0 * 2.7f - t * 0.8f) + sin(pz * 2.1f + t * 0.7f) * 0.6f
                    val swell = 0.66f + 0.13f * noise
                    // Tilted toward the viewer, so the turn reads as a globe and not a spinning disc.
                    val ty = y0 * TILT_COS - pz * TILT_SIN
                    val depth = (y0 * TILT_SIN + pz * TILT_COS + 1f) / 2f
                    out.set(px * swell, ty * swell, 0.021f + 0.049f * depth, 0.22f + 0.78f * depth)
                }
                DotState.Search -> {
                    val r = ring[i] / RINGS.toFloat() * 0.82f
                    val wave = (0.5f + 0.5f * cos(r * 7.5f - t * 4.2f)).pow(3)
                    out.set(cos(angle[i]) * r, sin(angle[i]) * r, 0.029f + 0.047f * wave, 0.32f + 0.68f * wave)
                }
                DotState.Tool -> {
                    val col = i % GRID
                    val row = i / GRID
                    if (row >= GRID) {
                        out.set(0f, 0f, 0f, 0f) // the dots left over from a 7 by 7 grid
                    } else {
                        // Leaves on the right as it returns on the left, so the grid is never idle.
                        val head = (t * 0.8f % 1f) * GRID
                        val behind = (head - col + GRID) % GRID
                        val lit = exp(-behind * 0.55f) * if (i * 7919 % 11 < 7) 1f else 0.4f
                        val step = 1.24f / (GRID - 1)
                        val mid = (GRID - 1) / 2f
                        out.set((col - mid) * step, (row - mid) * step, 0.044f + 0.04f * lit, 0.42f + 0.58f * lit)
                    }
                }
                DotState.Delegate -> {
                    val member = i / 3
                    val place = member / (COUNT / 3f)
                    val orbit = t * 0.9f + (i % 3) * TAU / 3f
                    val r = sqrt(place) * 0.27f
                    val a = member * GOLDEN - t * 1.4f
                    out.set(
                        cos(orbit) * 0.47f + cos(a) * r,
                        sin(orbit) * 0.47f + sin(a) * r,
                        0.054f - 0.024f * place,
                        1f - 0.5f * place,
                    )
                }
                DotState.Recall -> {
                    val raw = i / COUNT.toFloat() + t * 0.16f
                    val p = raw - floor(raw)
                    val r = 0.85f * (1f - p)
                    val a = i * GOLDEN + p * 3.4f
                    val fade = min(1f, p * 3f) * min(1f, (1f - p) * 20f)
                    out.set(cos(a) * r, sin(a) * r, 0.022f + 0.036f * p, fade * (0.3f + 0.7f * p))
                }
                DotState.Write -> {
                    val u = i / (COUNT - 1f)
                    val taper = abs(sin(u * PI.toFloat()))
                    out.set(
                        (u - 0.5f) * 1.6f,
                        (sin(u * 9f - t * 4f) * 0.17f + sin(u * 17f - t * 2.4f) * 0.06f) * taper,
                        0.03f + 0.018f * taper,
                        0.35f + 0.65f * taper,
                    )
                }
            }
        }

        private const val TILT_COS = 0.921f
        private const val TILT_SIN = 0.389f

        private fun FloatArray.set(x: Float, y: Float, radius: Float, alpha: Float) {
            this[0] = x
            this[1] = y
            this[2] = radius
            this[3] = alpha
        }
    }
}
