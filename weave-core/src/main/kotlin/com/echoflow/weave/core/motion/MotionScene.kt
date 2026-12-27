package com.echoflow.weave.core.motion

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 2D point or vector in Canvas view units. */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec2(x * s, y * s)
    fun length(): Double = hypot(x, y)
    fun normalized(): Vec2 {
        val len = length()
        return if (len < 1e-9) Vec2(0.0, 0.0) else Vec2(x / len, y / len)
    }
    fun lerp(to: Vec2, t: Double) = Vec2(x + (to.x - x) * t, y + (to.y - y) * t)
}

/** Axis-aligned bounding box in Canvas view units. */
data class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = max(0.0, right - left)
    val height: Double get() = max(0.0, bottom - top)
    val cx: Double get() = (left + right) * 0.5
    val cy: Double get() = (top + bottom) * 0.5
    val center: Vec2 get() = Vec2(cx, cy)

    fun expand(pad: Double) = Bounds(left - pad, top - pad, right + pad, bottom + pad)

    fun union(other: Bounds) = Bounds(
        min(left, other.left),
        min(top, other.top),
        max(right, other.right),
        max(bottom, other.bottom),
    )

    fun intersects(other: Bounds, margin: Double = 0.0): Boolean =
        right - margin > other.left && left + margin < other.right &&
            bottom - margin > other.top && top + margin < other.bottom

    /** Point on this box's border facing [target], inset outward by [clearance]. */
    fun edgeToward(target: Vec2, clearance: Double = 1.2): Vec2 {
        val dx = target.x - cx
        val dy = target.y - cy
        if (abs(dx) < 1e-6 && abs(dy) < 1e-6) return center
        val hw = max(width * 0.5, 0.5)
        val hh = max(height * 0.5, 0.5)
        val tx = if (abs(dx) > 1e-6) hw / abs(dx) else Double.POSITIVE_INFINITY
        val ty = if (abs(dy) > 1e-6) hh / abs(dy) else Double.POSITIVE_INFINITY
        val t = min(tx, ty)
        val dir = Vec2(dx, dy).normalized()
        return Vec2(cx + dx * t + dir.x * clearance, cy + dy * t + dir.y * clearance)
    }
}

data class ViewBox(val x: Double = 0.0, val y: Double = 0.0, val w: Double = 100.0, val h: Double = 60.0) {
    val bounds: Bounds get() = Bounds(x, y, x + w, y + h)
    val center: Vec2 get() = Vec2(x + w * 0.5, y + h * 0.5)
}

data class CameraTarget(
    val focusIds: List<String> = emptyList(),
    val center: Vec2? = null,
    val zoom: Double = 1.0,
    val pad: Double = 8.0,
)

/** Unified mark IR rendered natively by DrawScope and stepped by physics/Magic Move. */
sealed interface MotionMark {
    val id: String?
    val opacity: Double
    val scale: Double
    val rotate: Double
    fun bounds(): Bounds?
}

data class CircleMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val r: Double,
    val fill: String? = "primary",
    val stroke: String? = null,
    val width: Double = 1.0,
    val trim: Double = 1.0,
    val trail: Int = 0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - r * scale, y - r * scale, x + r * scale, y + r * scale)
}

private fun transformedRectBounds(x: Double, y: Double, w: Double, h: Double, scale: Double, rotateDeg: Double): Bounds {
    if (scale == 1.0 && rotateDeg == 0.0) return Bounds(x, y, x + w, y + h)
    val cx = x + w * 0.5
    val cy = y + h * 0.5
    val hw = w * 0.5 * kotlin.math.abs(scale)
    val hh = h * 0.5 * kotlin.math.abs(scale)
    val rad = Math.toRadians(rotateDeg)
    val cosA = kotlin.math.cos(rad)
    val sinA = kotlin.math.sin(rad)
    val corners = listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh).map { (dx, dy) ->
        Vec2(cx + dx * cosA - dy * sinA, cy + dx * sinA + dy * cosA)
    }
    return Bounds(
        corners.minOf { it.x },
        corners.minOf { it.y },
        corners.maxOf { it.x },
        corners.maxOf { it.y },
    )
}

data class RectMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val radius: Double = 0.0,
    val fill: String? = "primary",
    val stroke: String? = null,
    val width: Double = 1.0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = transformedRectBounds(x, y, w, h, scale, rotate)
}

data class BoxMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val label: String? = null,
    val sublabel: String? = null,
    val tone: String = "neutral",
    val radius: Double = 3.0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = transformedRectBounds(x, y, w, h, scale, rotate)
}

data class LineMark(
    override val id: String?,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val stroke: String = "onSurface",
    val width: Double = 1.5,
    val dashed: Boolean = false,
    val cap: String = "round",
    val trim: Double = 1.0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
}

data class ArrowMark(
    override val id: String?,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val curve: Double = 0.0,
    val stroke: String = "primary",
    val width: Double = 2.0,
    val dashed: Boolean = false,
    val trim: Double = 1.0,
    val label: String? = null,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
}

data class ConnectMark(
    override val id: String?,
    val from: String,
    val to: String,
    val curve: Double = 0.0,
    val arrow: Boolean = true,
    val flow: Boolean = false,
    val stroke: String = "primary",
    val width: Double = 2.0,
    val dashed: Boolean = false,
    val trim: Double = 1.0,
    val label: String? = null,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class PathMark(
    override val id: String?,
    val d: String,
    val fill: String? = null,
    val stroke: String? = "primary",
    val width: Double = 2.0,
    val trim: Double = 1.0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class PolyMark(
    override val id: String?,
    val points: List<Vec2>,
    val fill: String? = null,
    val stroke: String? = "primary",
    val width: Double = 1.5,
    val closed: Boolean = true,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? {
        if (points.isEmpty()) return null
        return Bounds(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
}

data class LabelMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val content: String,
    val style: String = "labelMedium",
    val tone: String? = null,
    val color: String? = null,
    val anchor: String = "middle",
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds {
        // Conservative approximate width in view units for geometry linting
        val approxW = max(4.0, content.length * 1.9)
        val approxH = 4.2
        val left = when (anchor) {
            "start" -> x
            "end" -> x - approxW
            else -> x - approxW * 0.5
        }
        return Bounds(left, y - approxH * 0.5, left + approxW, y + approxH * 0.5)
    }
}

data class IconMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val name: String,
    val size: String = "m",
    val tone: String? = null,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - 3.0, y - 3.0, x + 3.0, y + 3.0)
}

data class ImageMark(
    override val id: String?,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val src: String,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x, y, x + w, y + h)
}

data class AxesMark(
    override val id: String? = null,
    val xRange: Pair<Double, Double>,
    val yRange: Pair<Double, Double>,
    val origin: Vec2,
    val grid: Boolean = true,
    val ticks: Int = 4,
    val tone: String = "muted",
    val xLabel: String? = null,
    val yLabel: String? = null,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(min(xRange.first, xRange.second), min(yRange.first, yRange.second), max(xRange.first, xRange.second), max(yRange.first, yRange.second))
}

data class PlotMark(
    override val id: String?,
    val points: List<Vec2>,
    val stroke: String = "primary",
    val width: Double = 2.0,
    val trim: Double = 1.0,
    val fill: String? = null,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? {
        if (points.isEmpty()) return null
        return Bounds(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }
}

data class BracketMark(
    override val id: String?,
    val from: String,
    val to: String,
    val label: String? = null,
    val side: String = "bottom",
    val tone: String = "secondary",
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class PointerMark(
    override val id: String?,
    val to: String,
    val label: String? = null,
    val side: String = "top",
    val tone: String = "primary",
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class SpotlightMark(
    override val id: String? = null,
    val target: String,
    val pad: Double = 3.0,
    val tone: String = "primary",
    val pulse: Boolean = true,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class HandleMark(
    override val id: String,
    val placeState: String?,
    val x: Double,
    val y: Double,
    val constraint: String = "box",
    val boundsList: List<Double> = emptyList(),
    val snap: Double? = null,
    val autoSpin: Double = 0.0,
    val r: Double = 4.0,
    val tone: String = "primary",
    val label: String? = null,
    val haptic: Boolean = true,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - r, y - r, x + r, y + r)
}

data class BodyMark(
    override val id: String,
    val x: Double,
    val y: Double,
    val r: Double = 5.0,
    val vx: Double = 0.0,
    val vy: Double = 0.0,
    val mass: Double = 1.0,
    val bounce: Double = 0.82,
    val fixed: Boolean = false,
    val fill: String = "primary",
    val label: String? = null,
    val trail: Int = 0,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - r, y - r, x + r, y + r)
}

data class SpringLinkMark(
    override val id: String? = null,
    val from: String,
    val to: String,
    val rest: Double = 20.0,
    val stiffness: Double = 120.0,
    val damping: Double = 8.0,
    val stroke: String = "secondary",
    val width: Double = 1.5,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class FlowMark(
    override val id: String? = null,
    val from: String? = null,
    val to: String? = null,
    val path: String? = null,
    val count: Int = 4,
    val speed: Double = 0.6,
    val r: Double = 1.6,
    val tone: String = "primary",
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds(): Bounds? = null
}

data class ParticlesMark(
    override val id: String? = null,
    val x: Double,
    val y: Double,
    val rate: Double = 16.0,
    val spreadDeg: Double = 360.0,
    val speed: Double = 18.0,
    val gravity: Double = 20.0,
    val life: Double = 1.2,
    val tone: String = "primary",
    val r: Double = 1.5,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - 4.0, y - 4.0, x + 4.0, y + 4.0)
}

data class FieldMark(
    override val id: String? = null,
    val x: Double = 50.0,
    val y: Double = 30.0,
    val mode: String = "swirl",
    val strength: Double = 40.0,
    val radius: Double = 35.0,
    val touch: Boolean = true,
    override val opacity: Double = 1.0,
    override val scale: Double = 1.0,
    override val rotate: Double = 0.0,
) : MotionMark {
    override fun bounds() = Bounds(x - radius, y - radius, x + radius, y + radius)
}

data class GroupMark(
    override val id: String?,
    val tx: Double = 0.0,
    val ty: Double = 0.0,
    val ox: Double = 0.0,
    val oy: Double = 0.0,
    override val rotate: Double = 0.0,
    override val scale: Double = 1.0,
    override val opacity: Double = 1.0,
    val children: List<MotionMark>,
) : MotionMark {
    override fun bounds(): Bounds? {
        val b = children.mapNotNull { it.bounds() }
        return if (b.isEmpty()) null else b.reduce { acc, r -> acc.union(r) }
    }
}

data class MotionBeat(
    val index: Int,
    val caption: String,
    val durationMs: Long,
    val ease: String = "spring",
    val marks: List<MotionMark>,
    val camera: CameraTarget? = null,
)

/** A compiled, immutable Canvas scene ready for 120fps DrawScope rendering & testing. */
data class MotionScene(
    val view: ViewBox,
    val playing: Boolean,
    val controls: Boolean,
    val captions: Boolean,
    val physics: Boolean,
    val gravity: Double,
    val interactiveCamera: Boolean,
    val loop: Boolean,
    val beats: List<MotionBeat>,
    val marks: List<MotionMark>,
    val camera: CameraTarget? = null,
    val tilt: Boolean = false,
    val sound: Boolean = false,
) {
    val totalDurationMs: Long get() = beats.sumOf { it.durationMs }.coerceAtLeast(0L)
    val hasBeats: Boolean get() = beats.isNotEmpty()
    val hasContinuousMotion: Boolean
        get() = playing || physics || tilt || hasBeats ||
            allMarks().any {
                it is ParticlesMark || it is FlowMark || it is BodyMark || it is FieldMark ||
                    (it is ConnectMark && it.flow) ||
                    (it is CircleMark && it.trail > 0) ||
                    (it is HandleMark && it.autoSpin != 0.0) ||
                    (it is SpotlightMark && it.pulse)
            }

    /** Recursively collects all marks including children nested inside [GroupMark]s. */
    fun allMarks(): List<MotionMark> {
        val out = ArrayList<MotionMark>()
        fun walk(list: List<MotionMark>) {
            for (m in list) {
                out += m
                if (m is GroupMark) walk(m.children)
            }
        }
        walk(marks)
        for (b in beats) walk(b.marks)
        return out
    }

    companion object {
        internal data class GroupTransform(
            val tx: Double = 0.0,
            val ty: Double = 0.0,
            val ox: Double = 0.0,
            val oy: Double = 0.0,
            val scale: Double = 1.0,
            val rotateDeg: Double = 0.0,
        ) {
            fun apply(p: Vec2): Vec2 {
                val dx = (p.x - ox) * scale
                val dy = (p.y - oy) * scale
                val rad = Math.toRadians(rotateDeg)
                val rx = dx * kotlin.math.cos(rad) - dy * kotlin.math.sin(rad)
                val ry = dx * kotlin.math.sin(rad) + dy * kotlin.math.cos(rad)
                return Vec2(ox + rx + tx, oy + ry + ty)
            }

            fun inverse(p: Vec2): Vec2 {
                val dx = p.x - tx - ox
                val dy = p.y - ty - oy
                val rad = Math.toRadians(-rotateDeg)
                val rx = dx * kotlin.math.cos(rad) - dy * kotlin.math.sin(rad)
                val ry = dx * kotlin.math.sin(rad) + dy * kotlin.math.cos(rad)
                val invScale = if (kotlin.math.abs(scale) > 1e-6) 1.0 / scale else 1.0
                return Vec2(ox + rx * invScale, oy + ry * invScale)
            }
        }

        internal fun applyChain(p: Vec2, chain: List<GroupTransform>): Vec2 =
            chain.foldRight(p) { t, acc -> t.apply(acc) }

        internal fun inverseChain(p: Vec2, chain: List<GroupTransform>): Vec2 =
            chain.fold(p) { acc, t -> t.inverse(acc) }

        internal fun chainScale(chain: List<GroupTransform>): Double =
            chain.fold(1.0) { acc, t -> acc * kotlin.math.abs(t.scale) }.coerceAtLeast(0.05)

        internal fun chainRotateDeg(chain: List<GroupTransform>): Double =
            chain.sumOf { it.rotateDeg }

        private fun transformBounds(b: Bounds, chain: List<GroupTransform>): Bounds {
            if (chain.isEmpty()) return b
            val corners = listOf(
                Vec2(b.left, b.top),
                Vec2(b.right, b.top),
                Vec2(b.right, b.bottom),
                Vec2(b.left, b.bottom),
            ).map { pt -> chain.foldRight(pt) { t, acc -> t.apply(acc) } }
            return Bounds(
                corners.minOf { it.x },
                corners.minOf { it.y },
                corners.maxOf { it.x },
                corners.maxOf { it.y },
            )
        }

        /** Flattens all marks recursively while returning each mark's view-space transformed [Bounds]. */
        fun flattenWithBounds(marks: List<MotionMark>): List<Pair<MotionMark, Bounds?>> {
            val out = ArrayList<Pair<MotionMark, Bounds?>>(marks.size)
            fun walk(list: List<MotionMark>, chain: List<GroupTransform>) {
                for (m in list) {
                    val b = m.bounds()?.let { transformBounds(it, chain) }
                    out += m to b
                    if (m is GroupMark) {
                        val nextChain = chain + GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate)
                        walk(m.children, nextChain)
                    }
                }
            }
            walk(marks, emptyList())
            return out
        }

        /** Computes an id → transformed [Bounds] lookup table for auto-anchored marks (`connect`, `bracket`, `pointer`, `spotlight`, `camera`). */
        fun indexBounds(marks: List<MotionMark>): Map<String, Bounds> {
            val out = LinkedHashMap<String, Bounds>()
            for ((m, b) in flattenWithBounds(marks)) {
                if (m.id != null && b != null) out[m.id!!] = b
            }
            return out
        }

        /** Collects all [FieldMark]s transformed into Canvas world space (handling nested [GroupMark]s). */
        fun worldFields(marks: List<MotionMark>): List<FieldMark> {
            val out = ArrayList<FieldMark>()
            fun walk(list: List<MotionMark>, chain: List<GroupTransform>) {
                for (m in list) {
                    when (m) {
                        is FieldMark -> {
                            if (chain.isEmpty()) {
                                out += m
                            } else {
                                val wp = applyChain(Vec2(m.x, m.y), chain)
                                val ws = chainScale(chain)
                                out += m.copy(x = wp.x, y = wp.y, radius = m.radius * ws)
                            }
                        }
                        is GroupMark -> walk(m.children, chain + GroupTransform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate))
                        else -> Unit
                    }
                }
            }
            walk(marks, emptyList())
            return out
        }
    }
}
