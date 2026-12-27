package com.echoflow.weave.core.motion

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/** Result emitted when a handle moves via user drag or autoSpin. */
data class HandleUpdate(
    val handleId: String,
    val placeState: String?,
    val pos: Vec2,
    /** Primary scalar value (angle in degrees for `orbit`, 0..1 progress for `line`/`path`, or x for `box`). */
    val scalarValue: Double,
    val hapticTick: Boolean,
)

/**
 * Finger-draggable constrained handle controller (`box`, `line`, `orbit`, `path`)
 * with magnetic snapping, haptic detent triggers, and smooth `autoSpin` gesture takeover.
 */
class MotionHandlesController {

    private data class GroupXform(
        val tx: Double,
        val ty: Double,
        val ox: Double,
        val oy: Double,
        val scale: Double,
        val rotateDeg: Double,
    ) {
        fun forward(p: Vec2): Vec2 {
            val dx = (p.x - ox) * scale
            val dy = (p.y - oy) * scale
            val rad = Math.toRadians(rotateDeg)
            val rx = dx * cos(rad) - dy * sin(rad)
            val ry = dx * sin(rad) + dy * cos(rad)
            return Vec2(ox + rx + tx, oy + ry + ty)
        }

        fun inverse(p: Vec2): Vec2 {
            val dx = p.x - tx - ox
            val dy = p.y - ty - oy
            val rad = Math.toRadians(-rotateDeg)
            val rx = dx * cos(rad) - dy * sin(rad)
            val ry = dx * sin(rad) + dy * cos(rad)
            val invScale = if (kotlin.math.abs(scale) > 1e-6) 1.0 / scale else 1.0
            return Vec2(ox + rx * invScale, oy + ry * invScale)
        }
    }

    private data class TrackedHandle(
        val id: String,
        var pos: Vec2,
        var lastDeclaredPos: Vec2,
        var scalar: Double,
        var lastSnapBucket: Long? = null,
        var pauseAutoSpinSec: Double = 0.0,
        var parentChain: List<GroupXform> = emptyList(),
    )

    private val tracked = LinkedHashMap<String, TrackedHandle>()
    var activeHandleId: String? = null
        private set

    fun clear() {
        tracked.clear()
        activeHandleId = null
    }

    fun isDragging(): Boolean = activeHandleId != null

    fun currentPosition(handleId: String): Vec2? = tracked[handleId]?.pos

    /** Syncs tracked handle entries with the compiled marks, preserving active drag & autoSpin state. */
    fun sync(marks: List<MotionMark>, view: ViewBox) {
        val seen = HashSet<String>()
        for ((m, chain) in collectHandlesWithChain(marks)) {
            seen += m.id
            val declaredPos = Vec2(m.x, m.y)
            val existing = tracked[m.id]
            if (existing == null) {
                val initScalar = initialScalar(m, view)
                tracked[m.id] = TrackedHandle(
                    id = m.id,
                    pos = declaredPos,
                    lastDeclaredPos = declaredPos,
                    scalar = initScalar,
                    lastSnapBucket = m.snap?.let { round(initScalar / it).toLong() },
                    parentChain = chain,
                )
            } else {
                existing.parentChain = chain
                val declaredChanged = hypot(declaredPos.x - existing.lastDeclaredPos.x, declaredPos.y - existing.lastDeclaredPos.y) > 1e-4
                if (declaredChanged) {
                    existing.lastDeclaredPos = declaredPos
                    if (activeHandleId != m.id && m.autoSpin == 0.0) {
                        existing.pos = declaredPos
                        val refreshed = initialScalar(m, view)
                        existing.scalar = refreshed
                        existing.lastSnapBucket = m.snap?.let { round(refreshed / it).toLong() }
                    }
                }
            }
        }
        tracked.keys.retainAll(seen)
        if (activeHandleId != null && activeHandleId !in tracked) activeHandleId = null
    }

    private fun toWorld(localPos: Vec2, chain: List<GroupXform>): Vec2 =
        chain.foldRight(localPos) { xf, acc -> xf.forward(acc) }

    private fun toLocal(worldPos: Vec2, chain: List<GroupXform>): Vec2 =
        chain.fold(worldPos) { acc, xf -> xf.inverse(acc) }

    /** Hit-tests all handles in view coordinates (accounting for parent [GroupMark] transforms). */
    fun hitTest(viewPos: Vec2, marks: List<MotionMark>, minHitRadius: Double = 8.0): HandleMark? {
        var best: HandleMark? = null
        var bestDist = Double.POSITIVE_INFINITY
        for ((h, chain) in collectHandlesWithChain(marks)) {
            val localPos = tracked[h.id]?.pos ?: Vec2(h.x, h.y)
            val worldPos = toWorld(localPos, chain)
            val d = hypot(viewPos.x - worldPos.x, viewPos.y - worldPos.y)
            val scaleFactor = chain.fold(1.0) { acc, xf -> acc * kotlin.math.abs(xf.scale) }.coerceAtLeast(0.1)
            val rad = max(h.r * scaleFactor * 1.8, minHitRadius)
            if (d <= rad && d < bestDist) {
                best = h
                bestDist = d
            }
        }
        return best
    }

    /** Begins dragging [handle] under the user's finger. */
    fun beginDrag(handle: HandleMark, viewPos: Vec2, view: ViewBox): HandleUpdate {
        activeHandleId = handle.id
        return dragTo(handle, viewPos, view)
    }

    /** Updates the actively dragged handle to [viewPos], applying inverse group transform, constraints, and magnetic snap. */
    fun dragTo(handle: HandleMark, viewPos: Vec2, view: ViewBox): HandleUpdate {
        val t = tracked.getOrPut(handle.id) {
            val d = Vec2(handle.x, handle.y)
            TrackedHandle(handle.id, d, d, initialScalar(handle, view))
        }
        t.pauseAutoSpinSec = 1.25

        val localViewPos = toLocal(viewPos, t.parentChain)
        val (constrainedPos, rawScalar) = constrain(handle, localViewPos, view)
        var finalPos = constrainedPos
        var finalScalar = rawScalar
        var haptic = false

        val snap = handle.snap
        if (snap != null && snap > 0.0) {
            val bucket = round(rawScalar / snap).toLong()
            val snappedUnclamped = bucket * snap
            finalScalar = clampScalar(handle, snappedUnclamped, view)
            finalPos = positionFromScalar(handle, finalScalar, constrainedPos, view)
            val clampedBucket = round(finalScalar / snap).toLong()
            if (t.lastSnapBucket != null && t.lastSnapBucket != clampedBucket && handle.haptic) {
                haptic = true
            }
            t.lastSnapBucket = clampedBucket
        }

        t.pos = finalPos
        t.scalar = finalScalar
        return HandleUpdate(handle.id, handle.placeState, finalPos, finalScalar, haptic)
    }

    /** Ends the active finger drag. */
    fun endDrag() {
        activeHandleId = null
    }

    /**
     * Advances any handle with `autoSpin != 0.0` (e.g., unit-circle explorer spinning smoothly
     * until the user grabs it with a finger). Returns updates for handles whose state changed.
     */
    fun stepAutoSpin(dtSec: Double, marks: List<MotionMark>, view: ViewBox): List<HandleUpdate> {
        if (dtSec <= 0.0) return emptyList()
        val updates = ArrayList<HandleUpdate>()
        for (h in collectHandles(marks)) {
            if (h.autoSpin == 0.0) continue
            if (activeHandleId == h.id) continue
            val t = tracked.getOrPut(h.id) {
                val d = Vec2(h.x, h.y)
                TrackedHandle(h.id, d, d, initialScalar(h, view))
            }
            if (t.pauseAutoSpinSec > 0.0) {
                t.pauseAutoSpinSec = (t.pauseAutoSpinSec - dtSec).coerceAtLeast(0.0)
                continue
            }
            val nextScalar = when (h.constraint) {
                "orbit" -> ((t.scalar + h.autoSpin * dtSec) % 360.0 + 360.0) % 360.0
                "line", "path" -> {
                    val v = (t.scalar + h.autoSpin * dtSec) % 1.0
                    if (v < 0.0) v + 1.0 else v
                }
                else -> clampScalar(h, t.scalar + h.autoSpin * dtSec, view)
            }
            val nextPos = positionFromScalar(h, nextScalar, t.pos, view)
            t.scalar = nextScalar
            t.pos = nextPos
            updates += HandleUpdate(h.id, h.placeState, nextPos, nextScalar, hapticTick = false)
        }
        return updates
    }

    /** Replaces handle positions in [marks] with live tracked positions. */
    fun applyToMarks(marks: List<MotionMark>): List<MotionMark> = marks.map { m ->
        when (m) {
            is HandleMark -> {
                val p = tracked[m.id]?.pos
                if (p != null) m.copy(x = p.x, y = p.y) else m
            }
            is GroupMark -> m.copy(children = applyToMarks(m.children))
            else -> m
        }
    }

    private fun collectHandles(marks: List<MotionMark>): List<HandleMark> =
        collectHandlesWithChain(marks).map { it.first }

    private fun collectHandlesWithChain(marks: List<MotionMark>): List<Pair<HandleMark, List<GroupXform>>> {
        val out = ArrayList<Pair<HandleMark, List<GroupXform>>>()
        fun walk(list: List<MotionMark>, chain: List<GroupXform>) {
            for (m in list) {
                when (m) {
                    is HandleMark -> out += m to chain
                    is GroupMark -> walk(m.children, chain + GroupXform(m.tx, m.ty, m.ox, m.oy, m.scale, m.rotate))
                    else -> Unit
                }
            }
        }
        walk(marks, emptyList())
        return out
    }

    private fun initialScalar(h: HandleMark, view: ViewBox): Double {
        val (_, scalar) = constrain(h, Vec2(h.x, h.y), view)
        return scalar
    }

    private fun constrain(h: HandleMark, p: Vec2, view: ViewBox): Pair<Vec2, Double> {
        val b = h.boundsList
        return when (h.constraint) {
            "orbit" -> {
                val cx = b.getOrElse(0) { view.center.x }
                val cy = b.getOrElse(1) { view.center.y }
                val rad = b.getOrElse(2) { min(view.w, view.h) * 0.35 }.coerceAtLeast(2.0)
                val angleRad = atan2(p.y - cy, p.x - cx)
                val deg = ((angleRad * 180.0 / PI) % 360.0 + 360.0) % 360.0
                Vec2(cx + cos(angleRad) * rad, cy + sin(angleRad) * rad) to deg
            }
            "line" -> {
                val x1 = b.getOrElse(0) { view.x + view.w * 0.1 }
                val y1 = b.getOrElse(1) { h.y }
                val x2 = b.getOrElse(2) { view.x + view.w * 0.9 }
                val y2 = b.getOrElse(3) { h.y }
                val dx = x2 - x1
                val dy = y2 - y1
                val lenSq = (dx * dx + dy * dy).coerceAtLeast(1e-6)
                val t = (((p.x - x1) * dx + (p.y - y1) * dy) / lenSq).coerceIn(0.0, 1.0)
                Vec2(x1 + dx * t, y1 + dy * t) to t
            }
            "path" -> {
                val pts = ArrayList<Vec2>()
                var i = 0
                while (i + 1 < b.size) {
                    pts += Vec2(b[i], b[i + 1])
                    i += 2
                }
                if (pts.size < 2) {
                    val x = p.x.coerceIn(view.x, view.x + view.w)
                    val y = p.y.coerceIn(view.y, view.y + view.h)
                    return Vec2(x, y) to ((x - view.x) / view.w.coerceAtLeast(1e-3)).coerceIn(0.0, 1.0)
                }
                var bestPt = pts.first()
                var bestD = Double.POSITIVE_INFINITY
                var totalLen = 0.0
                val segLens = DoubleArray(pts.size - 1)
                for (s in 0 until pts.lastIndex) {
                    segLens[s] = (pts[s + 1] - pts[s]).length()
                    totalLen += segLens[s]
                }
                var bestAlong = 0.0
                var acc = 0.0
                for (s in 0 until pts.lastIndex) {
                    val a = pts[s]
                    val c = pts[s + 1]
                    val dx = c.x - a.x
                    val dy = c.y - a.y
                    val l2 = (dx * dx + dy * dy).coerceAtLeast(1e-6)
                    val u = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
                    val proj = Vec2(a.x + dx * u, a.y + dy * u)
                    val d = (p - proj).length()
                    if (d < bestD) {
                        bestD = d
                        bestPt = proj
                        bestAlong = acc + segLens[s] * u
                    }
                    acc += segLens[s]
                }
                val prog = if (totalLen > 1e-6) (bestAlong / totalLen).coerceIn(0.0, 1.0) else 0.0
                bestPt to prog
            }
            else -> { // "box"
                val minX = b.getOrElse(0) { view.x + h.r }
                val minY = b.getOrElse(1) { view.y + h.r }
                val maxX = b.getOrElse(2) { view.x + view.w - h.r }
                val maxY = b.getOrElse(3) { view.y + view.h - h.r }
                val cx = p.x.coerceIn(min(minX, maxX), max(minX, maxX))
                val cy = p.y.coerceIn(min(minY, maxY), max(minY, maxY))
                Vec2(cx, cy) to cx
            }
        }
    }

    private fun clampScalar(h: HandleMark, scalar: Double, view: ViewBox): Double {
        val b = h.boundsList
        return when (h.constraint) {
            "orbit" -> ((scalar % 360.0) + 360.0) % 360.0
            "line", "path" -> scalar.coerceIn(0.0, 1.0)
            "box" -> {
                val minX = b.getOrElse(0) { view.x + h.r }
                val maxX = b.getOrElse(2) { view.x + view.w - h.r }
                scalar.coerceIn(min(minX, maxX), max(minX, maxX))
            }
            else -> scalar
        }
    }

    private fun positionFromScalar(h: HandleMark, scalar: Double, fallback: Vec2, view: ViewBox): Vec2 {
        val b = h.boundsList
        return when (h.constraint) {
            "orbit" -> {
                val cx = b.getOrElse(0) { view.center.x }
                val cy = b.getOrElse(1) { view.center.y }
                val rad = b.getOrElse(2) { min(view.w, view.h) * 0.35 }.coerceAtLeast(2.0)
                val radAngle = scalar * PI / 180.0
                Vec2(cx + cos(radAngle) * rad, cy + sin(radAngle) * rad)
            }
            "line" -> {
                val x1 = b.getOrElse(0) { view.x + view.w * 0.1 }
                val y1 = b.getOrElse(1) { h.y }
                val x2 = b.getOrElse(2) { view.x + view.w * 0.9 }
                val y2 = b.getOrElse(3) { h.y }
                val t = scalar.coerceIn(0.0, 1.0)
                Vec2(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)
            }
            "path" -> {
                val pts = ArrayList<Vec2>()
                var i = 0
                while (i + 1 < b.size) {
                    pts += Vec2(b[i], b[i + 1])
                    i += 2
                }
                if (pts.size < 2) {
                    val x = view.x + view.w * scalar.coerceIn(0.0, 1.0)
                    return Vec2(x, fallback.y)
                }
                val segLens = DoubleArray(pts.size - 1) { s -> (pts[s + 1] - pts[s]).length() }
                val totalLen = segLens.sum()
                if (totalLen <= 1e-6) return pts.first()
                var target = scalar.coerceIn(0.0, 1.0) * totalLen
                for (s in segLens.indices) {
                    val segLen = segLens[s]
                    if (target <= segLen || s == segLens.lastIndex) {
                        val u = if (segLen > 1e-6) (target / segLen).coerceIn(0.0, 1.0) else 0.0
                        return pts[s].lerp(pts[s + 1], u)
                    }
                    target -= segLen
                }
                pts.last()
            }
            "box" -> {
                val minX = b.getOrElse(0) { view.x + h.r }
                val minY = b.getOrElse(1) { view.y + h.r }
                val maxX = b.getOrElse(2) { view.x + view.w - h.r }
                val maxY = b.getOrElse(3) { view.y + view.h - h.r }
                Vec2(
                    scalar.coerceIn(min(minX, maxX), max(minX, maxX)),
                    fallback.y.coerceIn(min(minY, maxY), max(minY, maxY)),
                )
            }
            else -> fallback
        }
    }
}
