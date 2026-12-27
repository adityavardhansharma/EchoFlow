package com.echoflow.kine.core

import kotlin.math.atan2
import kotlin.math.hypot

/** 2D point or vector in stage coordinates. */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec2(x * s, y * s)
    fun length(): Double = hypot(x, y)
    fun normalized(): Vec2 {
        val len = length()
        return if (len < 1e-9) ZERO else Vec2(x / len, y / len)
    }

    companion object {
        val ZERO = Vec2(0.0, 0.0)
    }
}

/**
 * Spatial arc-length parameterized route (`PointTrack`).
 *
 * Separates the geometric **route** from its temporal **speed**: waypoints are joined by
 * smooth Catmull-Rom / AutoBezier or linear segments and re-parameterized via a flat
 * Gauss-Legendre arc-length table so temporal easings (`snap`, `whip`, springs) control
 * exact physical distance along the curve.
 */
class KineRoute private constructor(
    val name: String,
    val closed: Boolean,
    private val segments: List<CubicSeg>,
    val totalLength: Double,
    private val arcTable: DoubleArray, // cumulative arc length at every sample
    private val samplesPerSegment: Int,
) {
    private data class CubicSeg(
        val p0: Vec2,
        val p1: Vec2,
        val p2: Vec2,
        val p3: Vec2,
        val length: Double,
    ) {
        fun point(t: Double): Vec2 {
            val u = 1.0 - t
            val tt = t * t
            val uu = u * u
            val uuu = uu * u
            val ttt = tt * t
            return Vec2(
                x = uuu * p0.x + 3.0 * uu * t * p1.x + 3.0 * u * tt * p2.x + ttt * p3.x,
                y = uuu * p0.y + 3.0 * uu * t * p1.y + 3.0 * u * tt * p2.y + ttt * p3.y,
            )
        }

        fun derivative(t: Double): Vec2 {
            val u = 1.0 - t
            val dx = 3.0 * u * u * (p1.x - p0.x) +
                6.0 * u * t * (p2.x - p1.x) +
                3.0 * t * t * (p3.x - p2.x)
            val dy = 3.0 * u * u * (p1.y - p0.y) +
                6.0 * u * t * (p2.y - p1.y) +
                3.0 * t * t * (p3.y - p2.y)
            return Vec2(dx, dy)
        }
    }

    data class Pose(
        val position: Vec2,
        val tangent: Vec2,
        val angleDeg: Double,
        val velocity: Vec2,
    )

    /**
     * Sample the route at normalized arc-length fraction [u] in `[0, 1]`, with instantaneous
     * normalized speed [duPerSec] (from the temporal ease or spring derivative).
     */
    fun sample(u: Double, duPerSec: Double = 0.0): Pose {
        if (segments.isEmpty()) {
            return Pose(Vec2.ZERO, Vec2(1.0, 0.0), 0.0, Vec2.ZERO)
        }
        val clampedU = if (closed) {
            ((u % 1.0) + 1.0) % 1.0
        } else {
            u.coerceIn(0.0, 1.0)
        }
        val targetDist = clampedU * totalLength
        if (totalLength < 1e-9) {
            val p = segments.first().p0
            return Pose(p, Vec2(1.0, 0.0), 0.0, Vec2.ZERO)
        }

        // Binary search in flat arc table
        var lo = 0
        var hi = arcTable.lastIndex
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (arcTable[mid] <= targetDist) lo = mid else hi = mid
        }
        val d0 = arcTable[lo]
        val d1 = arcTable[hi]
        val frac = if (d1 > d0 + 1e-9) ((targetDist - d0) / (d1 - d0)).coerceIn(0.0, 1.0) else 0.0

        val segIdx = (lo / samplesPerSegment).coerceIn(0, segments.lastIndex)
        val localStep = lo % samplesPerSegment
        val t = ((localStep + frac) / samplesPerSegment.toDouble()).coerceIn(0.0, 1.0)

        val seg = segments[segIdx]
        val pos = seg.point(t)
        val deriv = seg.derivative(t)
        val dir = deriv.normalized()
        val angleDeg = Math.toDegrees(atan2(dir.y, dir.x))
        val speedPxPerSec = totalLength * duPerSec
        return Pose(
            position = pos,
            tangent = dir,
            angleDeg = angleDeg,
            velocity = dir * speedPxPerSec,
        )
    }

    /** Sample polyline points along the route for rendering visual guide trails or ribbons. */
    fun samplePolyline(steps: Int = 64, startU: Double = 0.0, endU: Double = 1.0): List<Vec2> {
        val n = steps.coerceIn(2, 512)
        val a = startU.coerceIn(0.0, 1.0)
        val b = endU.coerceIn(0.0, 1.0)
        return List(n) { i ->
            val u = a + (b - a) * (i.toDouble() / (n - 1).toDouble())
            sample(u).position
        }
    }

    companion object {
        private const val SAMPLES_PER_SEG = 32
        // 3-point Gauss-Legendre quadrature weights & nodes on [-1, 1]
        private val GL_X = doubleArrayOf(-0.7745966692414834, 0.0, 0.7745966692414834)
        private val GL_W = doubleArrayOf(0.5555555555555556, 0.8888888888888888, 0.5555555555555556)

        private fun segmentLength(seg: CubicSeg, t0: Double, t1: Double): Double {
            val half = 0.5 * (t1 - t0)
            val mid = 0.5 * (t0 + t1)
            var sum = 0.0
            for (k in 0..2) {
                val d = seg.derivative(mid + half * GL_X[k])
                sum += GL_W[k] * d.length()
            }
            return sum * half
        }

        /**
         * Build an arc-length parameterized route from [points].
         * When [smooth] is true, computes Bloodshot-style continuous AutoBezier handles
         * (chord-aligned tangents taking 1/3 of each neighbor chord) to avoid loops on sharp turns.
         */
        fun build(
            name: String,
            points: List<Vec2>,
            smooth: Boolean = true,
            closed: Boolean = false,
            tension: Double = 1.0 / 3.0,
        ): KineRoute {
            if (points.size < 2) {
                val p = points.firstOrNull() ?: Vec2.ZERO
                val seg = CubicSeg(p, p, p, p, 0.0)
                return KineRoute(name, closed, listOf(seg), 0.0, DoubleArray(SAMPLES_PER_SEG + 1), SAMPLES_PER_SEG)
            }
            val n = points.size
            val segCount = if (closed) n else n - 1
            val outgoing = Array(n) { Vec2.ZERO }
            val incoming = Array(n) { Vec2.ZERO }

            if (smooth) {
                for (i in 0 until n) {
                    val prev = when {
                        i > 0 -> points[i - 1]
                        closed -> points[n - 1]
                        else -> points[i]
                    }
                    val curr = points[i]
                    val next = when {
                        i < n - 1 -> points[i + 1]
                        closed -> points[0]
                        else -> points[i]
                    }
                    val chord = next - prev
                    val dir = chord.normalized()
                    val distPrev = (curr - prev).length()
                    val distNext = (next - curr).length()
                    incoming[i] = dir * (-distPrev * tension)
                    outgoing[i] = dir * (distNext * tension)
                }
            }

            val segments = ArrayList<CubicSeg>(segCount)
            val totalSamples = segCount * SAMPLES_PER_SEG
            val arcTable = DoubleArray(totalSamples + 1)
            var acc = 0.0
            var tableIdx = 0
            arcTable[0] = 0.0

            for (s in 0 until segCount) {
                val i0 = s
                val i1 = (s + 1) % n
                val p0 = points[i0]
                val p3 = points[i1]
                val p1 = if (smooth) p0 + outgoing[i0] else p0 + (p3 - p0) * (1.0 / 3.0)
                val p2 = if (smooth) p3 + incoming[i1] else p3 + (p0 - p3) * (1.0 / 3.0)
                val tmp = CubicSeg(p0, p1, p2, p3, 0.0)
                var segLen = 0.0
                for (step in 0 until SAMPLES_PER_SEG) {
                    val t0 = step.toDouble() / SAMPLES_PER_SEG
                    val t1 = (step + 1).toDouble() / SAMPLES_PER_SEG
                    val dl = segmentLength(tmp, t0, t1)
                    segLen += dl
                    acc += dl
                    tableIdx++
                    arcTable[tableIdx] = acc
                }
                segments += tmp.copy(length = segLen)
            }

            return KineRoute(
                name = name,
                closed = closed,
                segments = segments,
                totalLength = acc,
                arcTable = arcTable,
                samplesPerSegment = SAMPLES_PER_SEG,
            )
        }
    }
}
