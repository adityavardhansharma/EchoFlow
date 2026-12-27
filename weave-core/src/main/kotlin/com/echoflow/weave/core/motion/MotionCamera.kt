package com.echoflow.weave.core.motion

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Smooth spring-damped 2D camera supporting beat-driven `camera(focus: [...])` auto-framing,
 * mobile-safe zoom clamps `[0.5, 4.0]`, and optional interactive pinch-zoom + pan overrides.
 */
class MotionCamera(initialView: ViewBox = ViewBox()) {
    var center: Vec2 = initialView.center
        private set
    var zoom: Double = 1.0
        private set

    private var vx = 0.0
    private var vy = 0.0
    private var vZoom = 0.0

    // Interactive user overrides (applied on top of script camera when interactiveCamera = true)
    var userPan: Vec2 = Vec2(0.0, 0.0)
        private set
    var userZoom: Double = 1.0
        private set

    private var initialized = false

    fun reset(view: ViewBox) {
        center = view.center
        zoom = 1.0
        vx = 0.0
        vy = 0.0
        vZoom = 0.0
        userPan = Vec2(0.0, 0.0)
        userZoom = 1.0
        initialized = true
    }

    fun resetUserOverride() {
        userPan = Vec2(0.0, 0.0)
        userZoom = 1.0
    }

    /** Applies an interactive finger pan delta in Canvas view units. */
    fun panByViewDelta(dx: Double, dy: Double, view: ViewBox) {
        val maxPanX = view.w * 0.85
        val maxPanY = view.h * 0.85
        userPan = Vec2(
            (userPan.x - dx).coerceIn(-maxPanX, maxPanX),
            (userPan.y - dy).coerceIn(-maxPanY, maxPanY),
        )
    }

    /** Applies an interactive pinch zoom multiplier around the current view center. */
    fun zoomBy(factor: Double) {
        if (!factor.isFinite() || factor <= 0.0) return
        userZoom = (userZoom * factor).coerceIn(0.5, 4.0)
    }

    /** Resolves the target (center, zoom) for a [CameraTarget] against [boundsById]. */
    fun resolveTarget(
        target: CameraTarget?,
        view: ViewBox,
        boundsById: Map<String, Bounds>,
    ): Pair<Vec2, Double> {
        if (target == null) return view.center to 1.0
        if (target.focusIds.isNotEmpty()) {
            val matched = target.focusIds.mapNotNull { boundsById[it] }
            if (matched.isNotEmpty()) {
                val union = matched.reduce { acc, b -> acc.union(b) }.expand(target.pad)
                val sx = if (union.width > 1e-3) view.w / union.width else 1.0
                val sy = if (union.height > 1e-3) view.h / union.height else 1.0
                val fitZoom = min(sx, sy).coerceIn(0.5, 4.0)
                val finalZoom = (fitZoom * target.zoom).coerceIn(0.5, 4.0)
                return union.center to finalZoom
            }
        }
        val c = target.center ?: view.center
        val z = target.zoom.coerceIn(0.5, 4.0)
        return c to z
    }

    /** Steps the critically-damped camera spring forward by [dtSec]. */
    fun step(
        dtSec: Double,
        target: CameraTarget?,
        view: ViewBox,
        boundsById: Map<String, Bounds>,
        reducedMotion: Boolean = false,
    ) {
        val (goalCenter, goalZoom) = resolveTarget(target, view, boundsById)
        if (!initialized || reducedMotion || dtSec <= 0.0) {
            center = goalCenter
            zoom = goalZoom
            vx = 0.0
            vy = 0.0
            vZoom = 0.0
            initialized = true
            return
        }

        val dt = dtSec.coerceIn(0.0005, 0.05)
        val k = 140.0
        val d = 23.5

        val ax = (goalCenter.x - center.x) * k - vx * d
        val ay = (goalCenter.y - center.y) * k - vy * d
        val az = (goalZoom - zoom) * k - vZoom * d

        vx += ax * dt
        vy += ay * dt
        vZoom += az * dt

        center = Vec2(center.x + vx * dt, center.y + vy * dt)
        zoom = (zoom + vZoom * dt).coerceIn(0.4, 4.5)

        if (abs(goalCenter.x - center.x) < 1e-3 && abs(vx) < 1e-3 &&
            abs(goalCenter.y - center.y) < 1e-3 && abs(vy) < 1e-3
        ) {
            center = goalCenter
            vx = 0.0
            vy = 0.0
        }
        if (abs(goalZoom - zoom) < 1e-4 && abs(vZoom) < 1e-4) {
            zoom = goalZoom
            vZoom = 0.0
        }
    }

    /** Effective camera center combining animated script camera + interactive user pan. */
    fun effectiveCenter(): Vec2 = center + userPan

    /** Effective camera zoom combining animated script camera + interactive pinch zoom. */
    fun effectiveZoom(): Double = (zoom * userZoom).coerceIn(0.5, 4.5)

    /** Uniform pixel scale mapping 1 Canvas view unit → pixels inside a `[canvasW × canvasH]` viewport. */
    fun pixelsPerUnit(view: ViewBox, canvasW: Double, canvasH: Double, cover: Boolean = false): Double {
        if (canvasW <= 0.0 || canvasH <= 0.0) return 1.0
        val sx = canvasW / view.w.coerceAtLeast(1e-3)
        val sy = canvasH / view.h.coerceAtLeast(1e-3)
        val base = if (cover) max(sx, sy) else min(sx, sy)
        return base * effectiveZoom()
    }

    /** Maps a point in Canvas view units to screen pixels. */
    fun viewToScreen(pt: Vec2, view: ViewBox, canvasW: Double, canvasH: Double, cover: Boolean = false): Vec2 {
        val ppu = pixelsPerUnit(view, canvasW, canvasH, cover)
        val c = effectiveCenter()
        return Vec2(
            canvasW * 0.5 + (pt.x - c.x) * ppu,
            canvasH * 0.5 + (pt.y - c.y) * ppu,
        )
    }

    /** Maps a screen pixel position back into Canvas view units (exact inverse of [viewToScreen]). */
    fun screenToView(px: Double, py: Double, view: ViewBox, canvasW: Double, canvasH: Double, cover: Boolean = false): Vec2 {
        val ppu = pixelsPerUnit(view, canvasW, canvasH, cover).coerceAtLeast(1e-6)
        val c = effectiveCenter()
        return Vec2(
            c.x + (px - canvasW * 0.5) / ppu,
            c.y + (py - canvasH * 0.5) / ppu,
        )
    }
}
