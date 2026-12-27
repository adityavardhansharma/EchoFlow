package com.echoflow.kine.core

import kotlin.math.floor

/**
 * Motion curve spec for a single timeline segment: either an analytic [Ease] over [durationSec],
 * a velocity-inheriting [Spring], or an instantaneous [Hold] / step.
 */
sealed interface SegmentCurve {
    data class Ease(val ease: KineEase, val durationSec: Double) : SegmentCurve
    data class Spring(val spring: KineSpring) : SegmentCurve
    data object Step : SegmentCurve
}

/**
 * Deterministic, velocity-inheriting scalar animation track.
 *
 * When a new segment begins at `startSec` while a prior ease or spring is still in flight,
 * compilation pre-evaluates the exact position AND instantaneous velocity `(from, v0)` at
 * `startSec` so the incoming spring inherits exact momentum with zero velocity jump.
 *
 * Seeking forward, backward, or sampling shutter taps always produces the exact same `(value, velocity)`.
 */
class ScalarTrack private constructor(
    val initial: Double,
    private val segments: List<CompiledSegment>,
    val posterizeFps: Double = 0.0,
    val wiggleFreq: Double = 0.0,
    val wiggleAmp: Double = 0.0,
    val wiggleSeed: Int = 0,
) {
    data class RawMove(
        val startSec: Double,
        val target: Double,
        val relative: Boolean = false,
        val curve: SegmentCurve,
    )

    data class CompiledSegment(
        val startSec: Double,
        val endSec: Double,
        val from: Double,
        val to: Double,
        val v0: Double,
        val curve: SegmentCurve,
    )

    data class Sample(val value: Double, val velocity: Double)

    val endSec: Double = segments.lastOrNull()?.endSec ?: 0.0

    fun evaluate(timeSec: Double): Sample {
        val evalT = if (posterizeFps > 0.0) {
            floor(timeSec * posterizeFps) / posterizeFps
        } else {
            timeSec
        }
        val base = evaluateRaw(evalT)
        if (wiggleAmp == 0.0 || wiggleFreq <= 0.0) return base
        val w = KineNoise.wiggle(evalT, wiggleFreq, wiggleAmp, wiggleSeed)
        // Approximate wiggle velocity via tiny central difference
        val dt = 0.004
        val wVel = (KineNoise.wiggle(evalT + dt, wiggleFreq, wiggleAmp, wiggleSeed) -
            KineNoise.wiggle(evalT - dt, wiggleFreq, wiggleAmp, wiggleSeed)) / (2.0 * dt)
        return Sample(base.value + w, base.velocity + wVel)
    }

    private fun evaluateRaw(t: Double): Sample {
        if (segments.isEmpty() || t < segments[0].startSec) {
            return Sample(initial, 0.0)
        }
        // Binary search for last segment with startSec <= t
        var lo = 0
        var hi = segments.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (segments[mid].startSec <= t) lo = mid else hi = mid - 1
        }
        val seg = segments[lo]
        return evalSegment(seg, t)
    }

    companion object {
        private fun evalSegment(seg: CompiledSegment, t: Double): Sample {
            val dt = (t - seg.startSec).coerceAtLeast(0.0)
            return when (val c = seg.curve) {
                SegmentCurve.Step -> Sample(seg.to, 0.0)
                is SegmentCurve.Ease -> {
                    val dur = c.durationSec.coerceAtLeast(1e-6)
                    val delta = seg.to - seg.from
                    if (dt >= dur) {
                        // Hold the actual eased endpoint (e.g. Hop returns to `from` at u=1)
                        Sample(seg.from + delta * c.ease.value(1.0), 0.0)
                    } else {
                        val u = (dt / dur).coerceIn(0.0, 1.0)
                        val v = seg.from + delta * c.ease.value(u)
                        val vel = (delta / dur) * c.ease.slope(u)
                        Sample(v, vel)
                    }
                }
                is SegmentCurve.Spring -> {
                    val s = c.spring.evaluate(seg.from, seg.to, seg.v0, dt)
                    Sample(s.value, s.velocity)
                }
            }
        }

        fun constant(value: Double): ScalarTrack = ScalarTrack(value, emptyList())

        fun compile(
            initial: Double,
            rawMoves: List<RawMove>,
            posterizeFps: Double = 0.0,
            wiggleFreq: Double = 0.0,
            wiggleAmp: Double = 0.0,
            wiggleSeed: Int = 0,
        ): ScalarTrack {
            if (rawMoves.isEmpty()) {
                return ScalarTrack(initial, emptyList(), posterizeFps, wiggleFreq, wiggleAmp, wiggleSeed)
            }
            val sorted = rawMoves.sortedBy { it.startSec }
            val compiled = ArrayList<CompiledSegment>(sorted.size)
            for (move in sorted) {
                val (curVal, curVel) = if (compiled.isEmpty()) {
                    Sample(initial, 0.0)
                } else {
                    evalSegment(compiled.last(), move.startSec)
                }
                val resolvedTarget = if (move.relative) {
                    // Relative offsets stack cleanly on the prior settled endpoint so chained
                    // relative moves (and non-unit endpoints like Hop) stay consistent
                    val prev = compiled.lastOrNull()
                    val baseTarget = if (prev == null) {
                        initial
                    } else {
                        when (val pc = prev.curve) {
                            is SegmentCurve.Ease -> prev.from + (prev.to - prev.from) * pc.ease.value(1.0)
                            else -> prev.to
                        }
                    }
                    baseTarget + move.target
                } else {
                    move.target
                }
                val dur = when (val c = move.curve) {
                    SegmentCurve.Step -> 0.0
                    is SegmentCurve.Ease -> c.durationSec.coerceAtLeast(0.0)
                    is SegmentCurve.Spring -> c.spring.settlingTimeSec(0.001)
                }
                compiled += CompiledSegment(
                    startSec = move.startSec,
                    endSec = move.startSec + dur,
                    from = curVal,
                    to = resolvedTarget,
                    v0 = curVel,
                    curve = move.curve,
                )
            }
            return ScalarTrack(initial, compiled, posterizeFps, wiggleFreq, wiggleAmp, wiggleSeed)
        }
    }
}

/** Deterministic perceptual OKLab color track. */
class ColorTrack private constructor(
    val initial: KineColor,
    private val segments: List<ColorSegment>,
) {
    data class RawMove(
        val startSec: Double,
        val target: KineColor,
        val durationSec: Double,
        val ease: KineEase,
    )

    private data class ColorSegment(
        val startSec: Double,
        val durationSec: Double,
        val from: KineColor,
        val to: KineColor,
        val ease: KineEase,
    )

    fun evaluate(timeSec: Double): KineColor {
        if (segments.isEmpty() || timeSec < segments[0].startSec) return initial
        var lo = 0
        var hi = segments.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (segments[mid].startSec <= timeSec) lo = mid else hi = mid - 1
        }
        return evalSeg(segments[lo], timeSec)
    }

    companion object {
        private fun evalSeg(seg: ColorSegment, t: Double): KineColor {
            val dt = (t - seg.startSec).coerceAtLeast(0.0)
            if (seg.durationSec <= 1e-6 || dt >= seg.durationSec) return seg.to
            val u = (dt / seg.durationSec).coerceIn(0.0, 1.0)
            return KineColor.mix(seg.from, seg.to, seg.ease.value(u))
        }

        fun constant(color: KineColor) = ColorTrack(color, emptyList())

        fun compile(initial: KineColor, moves: List<RawMove>): ColorTrack {
            if (moves.isEmpty()) return constant(initial)
            val sorted = moves.sortedBy { it.startSec }
            val compiled = ArrayList<ColorSegment>(sorted.size)
            for (m in sorted) {
                val cur = if (compiled.isEmpty()) initial else evalSeg(compiled.last(), m.startSec)
                compiled += ColorSegment(m.startSec, m.durationSec.coerceAtLeast(0.0), cur, m.target, m.ease)
            }
            return ColorTrack(initial, compiled)
        }
    }
}

/**
 * Deterministic contour-aligned shape morphing track (`MorphTrack`).
 * Automatically aligns every consecutive shape contour to minimize squared vertex travel,
 * and supports per-move directional vertex trail lag (`trail`).
 */
class MorphTrack private constructor(
    val initial: KineContour,
    private val segments: List<MorphSegment>,
) {
    data class RawMorph(
        val startSec: Double,
        val target: KineContour,
        val durationSec: Double,
        val ease: KineEase,
        val trail: Double = 0.0,
    )

    private data class MorphSegment(
        val startSec: Double,
        val durationSec: Double,
        val from: KineContour,
        val to: KineContour,
        val ease: KineEase,
        val trail: Double,
        val trailAngleRad: Double,
    )

    fun evaluate(timeSec: Double): KineContour {
        if (segments.isEmpty() || timeSec < segments[0].startSec) return initial
        var lo = 0
        var hi = segments.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (segments[mid].startSec <= timeSec) lo = mid else hi = mid - 1
        }
        return evalSeg(segments[lo], timeSec)
    }

    companion object {
        private fun evalSeg(seg: MorphSegment, t: Double): KineContour {
            val dt = (t - seg.startSec).coerceAtLeast(0.0)
            if (seg.durationSec <= 1e-6 || dt >= seg.durationSec) return seg.to
            val u = (dt / seg.durationSec).coerceIn(0.0, 1.0)
            return seg.from.morphTo(seg.to, u, seg.ease, seg.trail, seg.trailAngleRad)
        }

        fun constant(contour: KineContour) = MorphTrack(contour, emptyList())

        fun compile(initial: KineContour, moves: List<RawMorph>): MorphTrack {
            if (moves.isEmpty()) return constant(initial)
            val sorted = moves.sortedBy { it.startSec }
            val compiled = ArrayList<MorphSegment>(sorted.size)
            for ((idx, m) in sorted.withIndex()) {
                val cur = if (compiled.isEmpty()) initial else evalSeg(compiled.last(), m.startSec)
                val aligned = cur.alignTarget(m.target)
                // Golden-angle rotation of trail direction so consecutive morphs feel organic
                val angle = (idx * 2.399963229728653) % (2.0 * Math.PI)
                compiled += MorphSegment(
                    startSec = m.startSec,
                    durationSec = m.durationSec.coerceAtLeast(0.0),
                    from = cur,
                    to = aligned,
                    ease = m.ease,
                    trail = m.trail.coerceIn(0.0, 0.7),
                    trailAngleRad = angle,
                )
            }
            return MorphTrack(initial, compiled)
        }
    }
}
