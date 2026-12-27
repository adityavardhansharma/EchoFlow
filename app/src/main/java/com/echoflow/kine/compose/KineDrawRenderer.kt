package com.echoflow.kine.compose

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.core.KineContour
import com.echoflow.kine.core.KineRng
import com.echoflow.kine.runtime.ActorKind
import com.echoflow.kine.runtime.AnchorKind
import com.echoflow.kine.runtime.BlendKind
import com.echoflow.kine.runtime.EvaluatedActor
import com.echoflow.kine.runtime.KineFrame
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 120fps Hardware-Accelerated Cinema Renderer for KINE.
 *
 * Draws a [KineFrame] onto any Android [Canvas] (both live Compose `DrawScope` and high-res
 * offscreen PNG export), featuring:
 * - Adaptive 180° shutter velocity-driven directional motion blur (Hann-weighted multi-tap smear)
 * - Real optical halation glow & elevation drop shadows (`BlurMaskFilter`)
 * - Blend modes (`add`, `screen`, `multiply`, `overlay`)
 * - Full suite of cinema actors (`morph`, `surface`, `type`, `odometer`, `beam`, `inkwater`,
 *   `aurora`, `grid`, `route_line`, `ring_gauge`, `chart_bar`, `chart_spark`, `particles`, `cursor`)
 * - Post-grade vignette, letterbox & subtle deterministic film grain.
 */
object KineDrawRenderer {

    /** Per-thread scratch paints and paths so offscreen PNG export never collides with 120fps UI drawing. */
    private class RenderScratch {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val scratchPath = Path()
        val trimmedPath = Path()
        val pathMeasure = PathMeasure()
        val rectF = RectF()
    }

    private val scratchTL: ThreadLocal<RenderScratch> = object : ThreadLocal<RenderScratch>() {
        override fun initialValue(): RenderScratch = RenderScratch()
    }
    private val fillPaint: Paint get() = scratchTL.get()!!.fillPaint
    private val strokePaint: Paint get() = scratchTL.get()!!.strokePaint
    private val glowPaint: Paint get() = scratchTL.get()!!.glowPaint
    private val shadowPaint: Paint get() = scratchTL.get()!!.shadowPaint
    private val scratchPath: Path get() = scratchTL.get()!!.scratchPath
    private val trimmedPath: Path get() = scratchTL.get()!!.trimmedPath
    private val pathMeasure: PathMeasure get() = scratchTL.get()!!.pathMeasure
    private val rectF: RectF get() = scratchTL.get()!!.rectF

    data class StageViewport(
        val scale: Float,
        val offsetX: Float,
        val offsetY: Float,
        val stageW: Float,
        val stageH: Float,
    ) {
        fun screenToStage(sx: Float, sy: Float, camX: Double, camY: Double, camZoom: Double, camRollDeg: Double): Pair<Double, Double> {
            val vx = (sx - offsetX) / scale
            val vy = (sy - offsetY) / scale
            val dx = (vx - stageW * 0.5) / camZoom.coerceAtLeast(0.1)
            val dy = (vy - stageH * 0.5) / camZoom.coerceAtLeast(0.1)
            val rad = Math.toRadians(-camRollDeg)
            val rx = dx * cos(rad) - dy * sin(rad)
            val ry = dx * sin(rad) + dy * cos(rad)
            return (camX + rx) to (camY + ry)
        }
    }

    fun computeViewport(widthPx: Float, heightPx: Float, stageW: Float, stageH: Float): StageViewport {
        val sx = widthPx / stageW.coerceAtLeast(1f)
        val sy = heightPx / stageH.coerceAtLeast(1f)
        val scale = min(sx, sy).coerceAtLeast(0.01f)
        val ox = (widthPx - stageW * scale) * 0.5f
        val oy = (heightPx - stageH * scale) * 0.5f
        return StageViewport(scale, ox, oy, stageW, stageH)
    }

    fun render(canvas: Canvas, widthPx: Float, heightPx: Float, frame: KineFrame) {
        val st = frame.stage
        val sw = st.width.toFloat()
        val sh = st.height.toFloat()
        val vp = computeViewport(widthPx, heightPx, sw, sh)

        canvas.save()
        // Clip & fill stage background
        canvas.clipRect(vp.offsetX, vp.offsetY, vp.offsetX + sw * vp.scale, vp.offsetY + sh * vp.scale)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.color = st.background.argb
        canvas.drawRect(vp.offsetX, vp.offsetY, vp.offsetX + sw * vp.scale, vp.offsetY + sh * vp.scale, fillPaint)

        // Move into stage coordinate space
        canvas.translate(vp.offsetX, vp.offsetY)
        canvas.scale(vp.scale, vp.scale)

        // Separate fixed full-frame backdrops (inkwater/aurora) from camera-projected actors
        val shutterSec = (st.shutterDeg / 360.0) / st.grid.safeFps

        // 1. Camera-fixed atmospheric layers (inkwater & aurora sit cleanly beneath camera space)
        for (actor in frame.actors) {
            if (actor.opacity <= 0.002) continue
            if (actor.kind == ActorKind.INKWATER) {
                drawInkWater(canvas, actor, sw, sh, frame.timeSec)
            } else if (actor.kind == ActorKind.AURORA) {
                drawAurora(canvas, actor, sw, sh, frame.timeSec, st.durationSec, st.loop)
            }
        }

        // 2. Apply Cinema Camera Rig projection
        val cam = frame.camera
        canvas.save()
        canvas.translate(sw * 0.5f, sh * 0.5f)
        canvas.rotate(cam.rollDeg.toFloat())
        canvas.scale(cam.zoom.toFloat(), cam.zoom.toFloat())
        canvas.translate(-cam.x.toFloat(), -cam.y.toFloat())

        for (actor in frame.actors) {
            if (actor.opacity <= 0.002) continue
            if (actor.kind == ActorKind.GROUP || actor.kind == ActorKind.INKWATER || actor.kind == ActorKind.AURORA) continue
            drawActorWithMotionBlur(canvas, actor, frame, shutterSec)
        }

        canvas.restore() // end camera projection

        // 3. Cinema Post-Grade Pass: Vignette, Film Grain & Letterbox
        if (st.vignette > 0.005) {
            drawVignette(canvas, sw, sh, st.vignette.toFloat())
        }
        if (st.grain > 0.004) {
            drawFilmGrain(canvas, sw, sh, st.grain.toFloat(), frame.timeSec)
        }
        if (st.letterbox > 0.002) {
            val barH = sh * st.letterbox.toFloat().coerceIn(0f, 0.2f)
            fillPaint.reset()
            fillPaint.color = 0xFF000000.toInt()
            canvas.drawRect(0f, 0f, sw, barH, fillPaint)
            canvas.drawRect(0f, sh - barH, sw, sh, fillPaint)
        }

        canvas.restore()
    }

    /**
     * Adaptive Hann-weighted 180° shutter directional motion blur:
     * when an actor moves > 2.2 stage px during one shutter exposure, integrates 3..7 taps along
     * its exact instantaneous analytic velocity vector `(vx, vy)` so fast `snap`/`whip` moves
     * streak smoothly instead of tele-stuttering.
     */
    private fun drawActorWithMotionBlur(
        canvas: Canvas,
        actor: EvaluatedActor,
        frame: KineFrame,
        shutterSec: Double,
    ) {
        val dx = actor.vx * shutterSec
        val dy = actor.vy * shutterSec
        val travel = hypot(dx, dy)
        val canBlur = shutterSec > 0.0 && travel > 2.2 &&
            actor.kind != ActorKind.GRID && actor.kind != ActorKind.PARTICLES

        if (!canBlur) {
            drawSingleActor(canvas, actor, frame, 0f, 0f, 1f)
            return
        }

        val clampedTravel = min(travel, 88.0)
        val ratio = clampedTravel / travel
        val sdx = dx * ratio
        val sdy = dy * ratio
        val taps = when {
            clampedTravel > 36.0 -> 7
            clampedTravel > 16.0 -> 5
            else -> 3
        }
        // Compute Hann kernel weights centered on current frame
        val weights = FloatArray(taps)
        var wSum = 0f
        for (i in 0 until taps) {
            val u = (i + 1).toFloat() / (taps + 1).toFloat()
            val w = (0.5 * (1.0 - cos(2.0 * PI * u))).toFloat()
            weights[i] = w
            wSum += w
        }
        for (i in 0 until taps) {
            val norm = (i.toFloat() / (taps - 1).toFloat()) - 0.5f // [-0.5, +0.5]
            val ox = (sdx * norm).toFloat()
            val oy = (sdy * norm).toFloat()
            // Boost slightly so additive alpha preserves solid opacity core
            val alphaMul = ((weights[i] / wSum) * 1.45f).coerceIn(0.08f, 0.85f)
            drawSingleActor(canvas, actor, frame, ox, oy, alphaMul)
        }
    }

    private fun drawSingleActor(
        canvas: Canvas,
        actor: EvaluatedActor,
        frame: KineFrame,
        blurDx: Float,
        blurDy: Float,
        alphaMul: Float,
    ) {
        val effectiveAlpha = (actor.opacity.toFloat() * alphaMul).coerceIn(0f, 1f)
        if (effectiveAlpha <= 0.002f) return

        val needsBlendLayer = actor.blend != BlendKind.NORMAL
        if (needsBlendLayer) {
            val layerPaint = Paint().apply {
                alpha = (effectiveAlpha * 255f).roundToInt().coerceIn(0, 255)
                applyBlend(this, actor.blend)
            }
            canvas.saveLayer(null, layerPaint)
        } else {
            canvas.save()
        }

        val drawAlpha = if (needsBlendLayer) 1f else effectiveAlpha

        // Actors drawn in full world space (beam, route_line, grid, particles) handle their own coordinates
        when (actor.kind) {
            ActorKind.BEAM -> drawOpticalBeam(canvas, actor, drawAlpha)
            ActorKind.GRID -> drawStudioGrid(canvas, actor, drawAlpha)
            ActorKind.ROUTE_LINE -> drawRouteLine(canvas, actor, drawAlpha)
            ActorKind.PARTICLES -> drawParticles(canvas, actor, frame, drawAlpha)
            else -> {
                canvas.translate((actor.worldX + blurDx).toFloat(), (actor.worldY + blurDy).toFloat())
                if (actor.rotationDeg != 0.0) canvas.rotate(actor.rotationDeg.toFloat())
                if (actor.scaleX != 1.0 || actor.scaleY != 1.0) {
                    canvas.scale(actor.scaleX.toFloat(), actor.scaleY.toFloat())
                }
                when (actor.kind) {
                    ActorKind.MORPH -> drawMorph(canvas, actor, drawAlpha)
                    ActorKind.SURFACE -> drawSurface(canvas, actor, drawAlpha)
                    ActorKind.TYPE -> KineTypeRenderer.drawType(canvas, actor, drawAlpha)
                    ActorKind.ODOMETER -> KineTypeRenderer.drawOdometer(canvas, actor, drawAlpha)
                    ActorKind.RING_GAUGE -> drawRingGauge(canvas, actor, drawAlpha)
                    ActorKind.CHART_BAR -> drawBarChart(canvas, actor, drawAlpha)
                    ActorKind.CHART_SPARK -> drawSparkChart(canvas, actor, drawAlpha)
                    ActorKind.CURSOR -> drawCursor(canvas, actor, drawAlpha)
                    else -> Unit
                }
            }
        }

        canvas.restore()
    }

    // ── Atmospheric & Optical Actors ────────────────────────────────────────────────

    private fun drawInkWater(canvas: Canvas, actor: EvaluatedActor, sw: Float, sh: Float, timeSec: Double) {
        val alpha = actor.opacity.toFloat().coerceIn(0f, 1f)
        val ground = actor.secondaryColor
        val tint = actor.fill

        // Deep subtle radial ground gradient
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        val cx = actor.worldX.toFloat()
        val cy = actor.worldY.toFloat()
        val maxR = hypot(sw.toDouble(), sh.toDouble()).toFloat() * 0.85f
        val subtleGlow = tint.multiplyAlpha(0.14f * alpha).argb
        fillPaint.shader = RadialGradient(
            cx, cy, maxR.coerceAtLeast(10f),
            intArrayOf(subtleGlow, ground.multiplyAlpha(alpha).argb),
            floatArrayOf(0f, 0.72f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, sw, sh, fillPaint)
        fillPaint.shader = null

        // Subtle ambient breathing ripple around drop center
        val ambientR = 70f + (sin(timeSec * 1.4) * 14.0).toFloat()
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 1.2f
        strokePaint.color = tint.multiplyAlpha(0.12f * alpha).argb
        canvas.drawCircle(cx, cy, ambientR, strokePaint)

        // Concentric fluid interference rings from each active pulse
        for (pulse in actor.activePulses) {
            val age = pulse.ageSec
            val decay = exp(-1.35 * age).toFloat() * pulse.strength.toFloat().coerceIn(0.1f, 2f) * alpha
            if (decay <= 0.008f) continue
            val px = pulse.x.toFloat()
            val py = pulse.y.toFloat()

            // Primary shockwave crest + 2 trailing harmonic waves
            for (harm in 0..2) {
                val hAge = age - harm * 0.14
                if (hAge <= 0.0) continue
                val r = (hAge * 310.0).toFloat()
                val hFade = decay * (1f - harm * 0.28f)
                val bandW = (28f - harm * 7f) * (0.4f + 0.6f * (1f - (hAge / 2.8).toFloat().coerceIn(0f, 1f)))

                // Soft luminous wave halo
                strokePaint.reset()
                strokePaint.isAntiAlias = true
                strokePaint.style = Paint.Style.STROKE
                strokePaint.strokeWidth = bandW
                strokePaint.color = tint.multiplyAlpha(0.24f * hFade).argb
                strokePaint.maskFilter = BlurMaskFilter((bandW * 0.7f).coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
                canvas.drawCircle(px, py, r, strokePaint)

                // Crisp specular water rim crest
                strokePaint.maskFilter = null
                strokePaint.strokeWidth = (2.4f - harm * 0.6f).coerceAtLeast(0.8f)
                val crestColor = KineColor.mix(tint, KineColor.WHITE, 0.55).multiplyAlpha(0.72f * hFade)
                strokePaint.color = crestColor.argb
                canvas.drawCircle(px, py, r, strokePaint)
            }
        }
    }

    private fun drawAurora(canvas: Canvas, actor: EvaluatedActor, sw: Float, sh: Float, timeSec: Double, durSec: Double, loop: Boolean) {
        val alpha = actor.opacity.toFloat().coerceIn(0f, 1f)
        val phase = if (loop && durSec > 0.1) (timeSec / durSec) * 2.0 * PI else timeSec * 0.7
        val c1 = actor.fill
        val c2 = actor.secondaryColor
        val c3 = KineColor.mix(c1, KineColor.WHITE, 0.35)

        val blobs = listOf(
            Triple(sw * (0.30f + 0.16f * cos(phase).toFloat()), sh * (0.35f + 0.12f * sin(phase).toFloat()), c1),
            Triple(sw * (0.72f + 0.14f * sin(phase + 1.4).toFloat()), sh * (0.62f + 0.14f * cos(phase + 0.8).toFloat()), c2),
            Triple(sw * (0.50f + 0.18f * cos(phase * 2.0 + 2.1).toFloat()), sh * (0.48f + 0.12f * sin(phase * 2.0).toFloat()), c3),
        )
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        for ((bx, by, col) in blobs) {
            val r = max(sw, sh) * 0.56f
            fillPaint.shader = RadialGradient(
                bx, by, r,
                intArrayOf(col.multiplyAlpha(0.42f * alpha).argb, col.withAlpha(0f).argb),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, sw, sh, fillPaint)
        }
        fillPaint.shader = null
    }

    private fun drawStudioGrid(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val w = actor.width.toFloat()
        val h = actor.height.toFloat()
        val step = actor.radius.toFloat().coerceIn(20f, 160f)
        val col = actor.fill.multiplyAlpha(alpha)
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxDist = hypot(cx.toDouble(), cy.toDouble()).toFloat().coerceAtLeast(1f)

        var x = cx % step
        while (x <= w) {
            val dist = kotlin.math.abs(x - cx) / maxDist
            val fade = (1f - dist * 1.15f).coerceIn(0f, 1f)
            val isAxis = kotlin.math.abs(x - cx) < 1f
            strokePaint.strokeWidth = if (isAxis) 1.4f else 0.8f
            strokePaint.color = col.multiplyAlpha(if (isAxis) fade * 1.8f else fade).argb
            canvas.drawLine(x, 0f, x, h, strokePaint)
            x += step
        }
        var y = cy % step
        while (y <= h) {
            val dist = kotlin.math.abs(y - cy) / maxDist
            val fade = (1f - dist * 1.15f).coerceIn(0f, 1f)
            val isAxis = kotlin.math.abs(y - cy) < 1f
            strokePaint.strokeWidth = if (isAxis) 1.4f else 0.8f
            strokePaint.color = col.multiplyAlpha(if (isAxis) fade * 1.8f else fade).argb
            canvas.drawLine(0f, y, w, y, strokePaint)
            y += step
        }
    }

    private fun drawOpticalBeam(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val power = (actor.intensity.toFloat() * alpha).coerceIn(0f, 2f)
        if (power <= 0.005f) return

        val x0 = actor.worldX.toFloat()
        val y0 = actor.worldY.toFloat()
        val x1 = actor.toX.toFloat()
        val y1 = actor.toY.toFloat()
        val dx = x1 - x0
        val dy = y1 - y0
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len

        val halfNear = (actor.width.toFloat() * 0.14f).coerceAtLeast(4f)
        val halfFar = (actor.width.toFloat() * 0.5f).coerceAtLeast(18f)
        val tint = actor.fill
        val coreColor = KineColor.mix(tint, KineColor.WHITE, 0.72)

        // Outer volumetric halation cone
        scratchPath.reset()
        scratchPath.moveTo(x0 + nx * halfNear, y0 + ny * halfNear)
        scratchPath.lineTo(x1 + nx * halfFar, y1 + ny * halfFar)
        scratchPath.lineTo(x1 - nx * halfFar, y1 - ny * halfFar)
        scratchPath.lineTo(x0 - nx * halfNear, y0 - ny * halfNear)
        scratchPath.close()

        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(
                tint.multiplyAlpha(0.55f * min(power, 1f)).argb,
                tint.multiplyAlpha(0.24f * min(power, 1f)).argb,
                tint.withAlpha(0f).argb,
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        fillPaint.maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(scratchPath, fillPaint)

        // Hot inner optical spine
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = (halfNear * 0.75f).coerceIn(3f, 24f)
        strokePaint.shader = LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(
                coreColor.multiplyAlpha(0.92f * min(power, 1f)).argb,
                tint.multiplyAlpha(0.65f * min(power, 1f)).argb,
                tint.withAlpha(0f).argb,
            ),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
        strokePaint.maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawLine(x0, y0, x1, y1, strokePaint)

        // Impact bloom at destination
        fillPaint.maskFilter = null
        val bloomR = halfFar * 0.72f
        fillPaint.shader = RadialGradient(
            x1, y1, bloomR.coerceAtLeast(6f),
            intArrayOf(
                coreColor.multiplyAlpha(0.55f * min(power, 1f)).argb,
                tint.multiplyAlpha(0.22f * min(power, 1f)).argb,
                tint.withAlpha(0f).argb,
            ),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x1, y1, bloomR, fillPaint)
        fillPaint.shader = null
        strokePaint.shader = null
    }

    // ── Vector Morph, Surface, Routes, Gauges, Charts, Particles & Cursor ───────────

    private fun drawMorph(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val contour = actor.contour ?: return
        if (contour.size < 2) return
        buildContourPath(contour, scratchPath)

        val isTrimmed = actor.trimStart > 0.001 || actor.trimEnd < 0.999
        val drawPath = if (isTrimmed) {
            trimmedPath.reset()
            pathMeasure.setPath(scratchPath, contour.closed)
            val len = pathMeasure.length
            val s = (actor.trimStart * len).toFloat()
            val e = (actor.trimEnd * len).toFloat()
            if (e > s) pathMeasure.getSegment(s, e, trimmedPath, true)
            trimmedPath
        } else {
            scratchPath
        }

        // Drop shadow
        if (actor.shadowBlur > 0.5 && actor.shadowColor.alpha > 0.01f && !isTrimmed) {
            shadowPaint.reset()
            shadowPaint.isAntiAlias = true
            shadowPaint.style = Paint.Style.FILL
            shadowPaint.color = actor.shadowColor.multiplyAlpha(alpha).argb
            shadowPaint.maskFilter = BlurMaskFilter(actor.shadowBlur.toFloat(), BlurMaskFilter.Blur.NORMAL)
            canvas.save()
            canvas.translate(actor.shadowDx.toFloat(), actor.shadowDy.toFloat())
            canvas.drawPath(drawPath, shadowPaint)
            canvas.restore()
        }

        // Optical Glow Halo
        if (actor.glowRadius > 0.5) {
            glowPaint.reset()
            glowPaint.isAntiAlias = true
            glowPaint.style = if (isTrimmed || actor.fill.alpha < 0.02f) Paint.Style.STROKE else Paint.Style.FILL
            glowPaint.strokeWidth = max(actor.strokeWidth.toFloat() * 2.2f, 6f)
            glowPaint.color = actor.glowColor.multiplyAlpha(0.55f * alpha).argb
            glowPaint.maskFilter = BlurMaskFilter(actor.glowRadius.toFloat(), BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(drawPath, glowPaint)
        }

        // Main Fill (skip if trimmed open stroke)
        if (!isTrimmed && actor.fill.alpha > 0.01f && contour.closed) {
            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.style = Paint.Style.FILL
            fillPaint.color = actor.fill.multiplyAlpha(alpha).argb
            canvas.drawPath(drawPath, fillPaint)
        }

        // Stroke
        if (actor.strokeWidth > 0.05 && actor.stroke.alpha > 0.01f) {
            strokePaint.reset()
            strokePaint.isAntiAlias = true
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeCap = Paint.Cap.ROUND
            strokePaint.strokeJoin = Paint.Join.ROUND
            strokePaint.strokeWidth = actor.strokeWidth.toFloat()
            strokePaint.color = actor.stroke.multiplyAlpha(alpha).argb
            canvas.drawPath(drawPath, strokePaint)
        }
    }

    private fun drawSurface(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val w = actor.width.toFloat().coerceAtLeast(8f)
        val h = actor.height.toFloat().coerceAtLeast(8f)
        val r = actor.radius.toFloat().coerceIn(0f, min(w, h) * 0.5f)
        val left = when (actor.anchor) {
            AnchorKind.LEFT, AnchorKind.TOP_LEFT -> 0f
            AnchorKind.RIGHT -> -w
            AnchorKind.CENTER -> -w * 0.5f
        }
        val top = when (actor.anchor) {
            AnchorKind.TOP_LEFT -> 0f
            else -> -h * 0.5f
        }
        rectF.set(left, top, left + w, top + h)

        // Soft elevation shadow
        val shBlur = if (actor.shadowBlur > 0.5) actor.shadowBlur.toFloat() else 18f
        val shColor = if (actor.shadowColor.alpha > 0.01f) actor.shadowColor else KineColor(0x66000000)
        shadowPaint.reset()
        shadowPaint.isAntiAlias = true
        shadowPaint.color = shColor.multiplyAlpha(alpha).argb
        shadowPaint.maskFilter = BlurMaskFilter(shBlur, BlurMaskFilter.Blur.NORMAL)
        canvas.save()
        canvas.translate(actor.shadowDx.toFloat(), if (actor.shadowDy != 0.0) actor.shadowDy.toFloat() else 10f)
        canvas.drawRoundRect(rectF, r, r, shadowPaint)
        canvas.restore()

        // Glow halo if set
        if (actor.glowRadius > 0.5) {
            glowPaint.reset()
            glowPaint.isAntiAlias = true
            glowPaint.style = Paint.Style.STROKE
            glowPaint.strokeWidth = 3f
            glowPaint.color = actor.glowColor.multiplyAlpha(0.55f * alpha).argb
            glowPaint.maskFilter = BlurMaskFilter(actor.glowRadius.toFloat(), BlurMaskFilter.Blur.NORMAL)
            canvas.drawRoundRect(rectF, r, r, glowPaint)
        }

        // Tonal gradient surface fill (subtle top-lit editorial craft)
        val topFill = KineColor.mix(actor.fill, KineColor.WHITE, 0.06).multiplyAlpha(alpha)
        val botFill = actor.fill.multiplyAlpha(alpha)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = LinearGradient(
            left, top, left, top + h,
            topFill.argb, botFill.argb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(rectF, r, r, fillPaint)
        fillPaint.shader = null

        // Crisp hairline border + top specular edge highlight
        val borderCol = if (actor.stroke.alpha > 0.01f) actor.stroke else KineColor(0x28FFFFFF)
        val borderW = if (actor.strokeWidth > 0.1) actor.strokeWidth.toFloat() else 1.1f
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = borderW
        strokePaint.color = borderCol.multiplyAlpha(alpha).argb
        canvas.drawRoundRect(rectF, r, r, strokePaint)

        // Subtle top bevel glint line
        strokePaint.strokeWidth = 1f
        strokePaint.shader = LinearGradient(
            left + r, top, left + w - r, top,
            intArrayOf(0x00FFFFFF, KineColor.WHITE.multiplyAlpha(0.28f * alpha).argb, 0x00FFFFFF),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawLine(left + r.coerceAtLeast(8f), top + 0.8f, left + w - r.coerceAtLeast(8f), top + 0.8f, strokePaint)
        strokePaint.shader = null

        // Optional surface title & subtitle
        if (actor.text.isNotEmpty()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = KineColor(0xFFF5F2EB.toInt()).multiplyAlpha(alpha).argb
                textSize = (h * (if (actor.subtitle.isNotEmpty()) 0.28f else 0.36f)).coerceIn(12f, 26f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.03f
            }
            val cx = left + w * 0.5f
            val baseY = if (actor.subtitle.isNotEmpty()) {
                top + h * 0.44f - (tp.ascent() + tp.descent()) * 0.5f
            } else {
                top + h * 0.5f - (tp.ascent() + tp.descent()) * 0.5f
            }
            canvas.drawText(actor.text, cx, baseY, tp)

            if (actor.subtitle.isNotEmpty()) {
                tp.color = KineColor(0xFF9E9DB0.toInt()).multiplyAlpha(alpha).argb
                tp.textSize = (h * 0.21f).coerceIn(10f, 18f)
                tp.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                val subY = top + h * 0.72f - (tp.ascent() + tp.descent()) * 0.5f
                canvas.drawText(actor.subtitle, cx, subY, tp)
            }
        }
    }

    private fun drawRouteLine(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val pts = actor.routePolyline
        if (pts.size < 2) return
        scratchPath.reset()
        scratchPath.moveTo(pts[0].x.toFloat(), pts[0].y.toFloat())
        for (i in 1 until pts.size) {
            scratchPath.lineTo(pts[i].x.toFloat(), pts[i].y.toFloat())
        }
        val lineCol = if (actor.stroke.alpha > 0.01f) actor.stroke else actor.fill
        val w = if (actor.strokeWidth > 0.1) actor.strokeWidth.toFloat() else 3.2f

        // Soft glowing trail halo
        val gRadius = if (actor.glowRadius > 0.5) actor.glowRadius.toFloat() else 14f
        glowPaint.reset()
        glowPaint.isAntiAlias = true
        glowPaint.style = Paint.Style.STROKE
        glowPaint.strokeCap = Paint.Cap.ROUND
        glowPaint.strokeJoin = Paint.Join.ROUND
        glowPaint.strokeWidth = w * 2.6f
        glowPaint.color = lineCol.multiplyAlpha(0.45f * alpha).argb
        glowPaint.maskFilter = BlurMaskFilter(gRadius, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(scratchPath, glowPaint)

        // Crisp core wire
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeWidth = w
        strokePaint.color = lineCol.multiplyAlpha(alpha).argb
        canvas.drawPath(scratchPath, strokePaint)

        // Hot packet head at the leading point of the trimmed route
        val head = pts.last()
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.color = KineColor.mix(lineCol, KineColor.WHITE, 0.65).multiplyAlpha(alpha).argb
        canvas.drawCircle(head.x.toFloat(), head.y.toFloat(), w * 1.45f, fillPaint)
    }

    private fun drawRingGauge(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val r = actor.radius.toFloat().coerceAtLeast(12f)
        val strokeW = if (actor.strokeWidth > 0.5) actor.strokeWidth.toFloat() else (r * 0.14f).coerceIn(5f, 18f)
        rectF.set(-r, -r, r, r)

        // Background track
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = strokeW
        strokePaint.color = KineColor(0x26FFFFFF).multiplyAlpha(alpha).argb
        canvas.drawArc(rectF, 0f, 360f, false, strokePaint)

        val sweep = (actor.progress.toFloat().coerceIn(0f, 1f) * 360f)
        if (sweep > 0.5f) {
            // Glow
            if (actor.glowRadius > 0.5) {
                glowPaint.reset()
                glowPaint.isAntiAlias = true
                glowPaint.style = Paint.Style.STROKE
                glowPaint.strokeCap = Paint.Cap.ROUND
                glowPaint.strokeWidth = strokeW * 1.6f
                glowPaint.color = actor.fill.multiplyAlpha(0.5f * alpha).argb
                glowPaint.maskFilter = BlurMaskFilter(actor.glowRadius.toFloat(), BlurMaskFilter.Blur.NORMAL)
                canvas.drawArc(rectF, -90f, sweep, false, glowPaint)
            }
            // Active sweep
            strokePaint.color = actor.fill.multiplyAlpha(alpha).argb
            canvas.drawArc(rectF, -90f, sweep, false, strokePaint)

            // Luminous tip cap
            val tipRad = Math.toRadians((-90f + sweep).toDouble())
            val tx = (cos(tipRad) * r).toFloat()
            val ty = (sin(tipRad) * r).toFloat()
            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.color = KineColor.mix(actor.fill, KineColor.WHITE, 0.7).multiplyAlpha(alpha).argb
            canvas.drawCircle(tx, ty, strokeW * 0.45f, fillPaint)
        }
    }

    private fun drawBarChart(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val vals = actor.dataValues
        if (vals.isEmpty()) return
        val w = actor.width.toFloat().coerceAtLeast(40f)
        val h = actor.height.toFloat().coerceAtLeast(30f)
        val left = -w * 0.5f
        val top = -h * 0.5f
        val baseline = top + h - 22f
        val chartH = (h - 40f).coerceAtLeast(16f)
        val maxVal = (vals.maxOrNull() ?: 1.0).coerceAtLeast(1e-6)

        // Common zero baseline rule
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.strokeWidth = 1.2f
        strokePaint.color = KineColor(0x38FFFFFF).multiplyAlpha(alpha).argb
        canvas.drawLine(left, baseline, left + w, baseline, strokePaint)

        val count = vals.size
        val slotW = w / count
        val barW = (slotW * 0.58f).coerceAtLeast(6f)
        val corner = (barW * 0.22f).coerceIn(3f, 12f)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        for (i in vals.indices) {
            // Subtle built-in per-bar stagger for crisp overlapping arrival
            val delay = if (count > 1) (i.toDouble() / (count - 1)) * 0.25 else 0.0
            val localP = ((actor.progress - delay) / (1.0 - delay).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            val bh = (vals[i] / maxVal * chartH * localP).toFloat().coerceAtLeast(1f)
            val cx = left + slotW * (i + 0.5f)
            val bx0 = cx - barW * 0.5f
            val by0 = baseline - bh

            val barColor = if (i == vals.lastIndex && actor.secondaryColor.alpha > 0.01f && actor.secondaryColor != KineColor(0xFF09090F.toInt())) {
                actor.secondaryColor
            } else {
                actor.fill
            }
            rectF.set(bx0, by0, bx0 + barW, baseline)

            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.shader = LinearGradient(
                bx0, by0, bx0, baseline,
                barColor.multiplyAlpha(alpha).argb,
                barColor.multiplyAlpha(0.35f * alpha).argb,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(rectF, corner, corner, fillPaint)
            fillPaint.shader = null

            // Label beneath baseline
            actor.dataLabels.getOrNull(i)?.let { lbl ->
                labelPaint.color = KineColor(0xFF9E9DB0.toInt()).multiplyAlpha(alpha).argb
                canvas.drawText(lbl, cx, baseline + 16f, labelPaint)
            }
        }
    }

    private fun drawSparkChart(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val vals = actor.dataValues
        if (vals.size < 2) return
        val w = actor.width.toFloat().coerceAtLeast(40f)
        val h = actor.height.toFloat().coerceAtLeast(24f)
        val left = -w * 0.5f
        val top = -h * 0.5f
        val minV = vals.minOrNull() ?: 0.0
        val maxV = vals.maxOrNull() ?: 1.0
        val range = (maxV - minV).coerceAtLeast(1e-6)

        val xs = FloatArray(vals.size) { i -> left + (i.toFloat() / (vals.size - 1)) * w }
        val ys = FloatArray(vals.size) { i -> top + h - ((vals[i] - minV) / range * (h - 16f) + 8f).toFloat() }

        scratchPath.reset()
        scratchPath.moveTo(xs[0], ys[0])
        for (i in 1 until vals.size) {
            val midX = (xs[i - 1] + xs[i]) * 0.5f
            scratchPath.cubicTo(midX, ys[i - 1], midX, ys[i], xs[i], ys[i])
        }

        // Progressive reveal via clip
        val revealW = (w * actor.progress.toFloat().coerceIn(0f, 1f))
        canvas.save()
        canvas.clipRect(left - 8f, top - 16f, left + revealW + 8f, top + h + 16f)

        // Area fill beneath curve
        val areaPath = Path(scratchPath)
        areaPath.lineTo(xs.last(), top + h)
        areaPath.lineTo(xs.first(), top + h)
        areaPath.close()
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = LinearGradient(
            0f, top, 0f, top + h,
            actor.fill.multiplyAlpha(0.32f * alpha).argb,
            actor.fill.withAlpha(0f).argb,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(areaPath, fillPaint)
        fillPaint.shader = null

        // Glowing sparkline stroke
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = if (actor.strokeWidth > 0.1) actor.strokeWidth.toFloat() else 3f
        strokePaint.color = actor.fill.multiplyAlpha(alpha).argb
        canvas.drawPath(scratchPath, strokePaint)
        canvas.restore()

        // Leading glowing bead at current progress
        pathMeasure.setPath(scratchPath, false)
        val pos = FloatArray(2)
        if (pathMeasure.getPosTan((pathMeasure.length * actor.progress).toFloat(), pos, null)) {
            glowPaint.reset()
            glowPaint.isAntiAlias = true
            glowPaint.color = actor.fill.multiplyAlpha(0.65f * alpha).argb
            glowPaint.maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawCircle(pos[0], pos[1], 7f, glowPaint)

            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.color = KineColor.WHITE.multiplyAlpha(alpha).argb
            canvas.drawCircle(pos[0], pos[1], 4f, fillPaint)
        }
    }

    private fun drawParticles(canvas: Canvas, actor: EvaluatedActor, frame: KineFrame, alpha: Float) {
        val rng = KineRng(actor.particleSeed)
        val sw = frame.stage.width.toFloat()
        val sh = frame.stage.height.toFloat()
        val t = frame.timeSec
        val dur = frame.stage.durationSec.coerceAtLeast(0.5)
        val loopPhase = (t / dur) * 2.0 * PI

        fillPaint.reset()
        fillPaint.isAntiAlias = true
        for (i in 0 until actor.particleCount) {
            val baseX = rng.range(0.0, sw.toDouble())
            val baseY = rng.range(0.0, sh.toDouble())
            val rad = rng.range(1.2, 4.4).toFloat()
            val orbitR = rng.range(12.0, 56.0) * actor.particleSpeed
            val p0 = rng.range(0.0, 2.0 * PI)
            val freq = if (frame.stage.loop) (1 + (i % 3)).toDouble() else rng.range(0.6, 2.2)

            val x = (baseX + cos(loopPhase * freq + p0) * orbitR).toFloat()
            val y = (baseY + sin(loopPhase * freq + p0 * 1.3) * orbitR * 0.7).toFloat()
            val twinkle = (0.45 + 0.55 * sin(loopPhase * (freq + 1.0) + p0 * 2.0)).toFloat()
            val col = if (i % 4 == 0 && actor.secondaryColor != KineColor(0xFF09090F.toInt())) {
                actor.secondaryColor
            } else {
                actor.fill
            }
            fillPaint.color = col.multiplyAlpha(twinkle * 0.72f * alpha).argb
            canvas.drawCircle(x, y, rad, fillPaint)
        }
    }

    private fun drawCursor(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val press = actor.press.toFloat().coerceIn(0f, 1f)
        // Click ripple ring radiates while press > 0
        if (press > 0.02f) {
            val rippleR = 8f + press * 36f
            strokePaint.reset()
            strokePaint.isAntiAlias = true
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeWidth = 2.5f * (1f - press * 0.6f)
            strokePaint.color = actor.fill.multiplyAlpha((1f - press * 0.75f) * alpha).argb
            canvas.drawCircle(0f, 0f, rippleR, strokePaint)
        }

        // Tactile scale compression on press
        val s = 1f - press * 0.16f
        canvas.save()
        canvas.scale(s, s)
        scratchPath.reset()
        scratchPath.moveTo(0f, 0f)
        scratchPath.lineTo(0f, 26f)
        scratchPath.lineTo(7.5f, 19.5f)
        scratchPath.lineTo(13.5f, 30f)
        scratchPath.lineTo(17.5f, 28f)
        scratchPath.lineTo(11.5f, 17.5f)
        scratchPath.lineTo(20.5f, 17.5f)
        scratchPath.close()

        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.color = KineColor(0xFF101018.toInt()).multiplyAlpha(alpha).argb
        canvas.drawPath(scratchPath, fillPaint)

        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 2.2f
        strokePaint.color = KineColor.WHITE.multiplyAlpha(alpha).argb
        canvas.drawPath(scratchPath, strokePaint)
        canvas.restore()
    }

    // ── Post-Grade & Helpers ────────────────────────────────────────────────────────

    private fun drawVignette(canvas: Canvas, sw: Float, sh: Float, strength: Float) {
        val cx = sw * 0.5f
        val cy = sh * 0.5f
        val r = hypot(cx.toDouble(), cy.toDouble()).toFloat().coerceAtLeast(10f)
        fillPaint.reset()
        fillPaint.isAntiAlias = true
        fillPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(0x00000000, 0x00000000, KineColor.BLACK.withAlpha(strength.coerceIn(0f, 0.85f)).argb),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, sw, sh, fillPaint)
        fillPaint.shader = null
    }

    private fun drawFilmGrain(canvas: Canvas, sw: Float, sh: Float, amount: Float, timeSec: Double) {
        // Subtle 24fps-stepped cinema grain speckles
        val frameSeed = (timeSec * 24.0).toInt() * 7919 + 13
        val rng = KineRng(frameSeed)
        val specks = (amount * 1400f).toInt().coerceIn(20, 320)
        fillPaint.reset()
        fillPaint.isAntiAlias = false
        val a = (amount * 0.55f).coerceIn(0.01f, 0.12f)
        for (i in 0 until specks) {
            val gx = rng.range(0.0, sw.toDouble()).toFloat()
            val gy = rng.range(0.0, sh.toDouble()).toFloat()
            fillPaint.color = (if (i % 2 == 0) KineColor.WHITE else KineColor.BLACK).withAlpha(a).argb
            canvas.drawRect(gx, gy, gx + 1.5f, gy + 1.5f, fillPaint)
        }
    }

    private fun buildContourPath(contour: KineContour, path: Path) {
        path.reset()
        path.moveTo(contour.xs[0].toFloat(), contour.ys[0].toFloat())
        for (i in 1 until contour.size) {
            path.lineTo(contour.xs[i].toFloat(), contour.ys[i].toFloat())
        }
        if (contour.closed) path.close()
    }

    private fun applyBlend(paint: Paint, blend: BlendKind) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode = when (blend) {
                BlendKind.ADD -> android.graphics.BlendMode.PLUS
                BlendKind.SCREEN -> android.graphics.BlendMode.SCREEN
                BlendKind.MULTIPLY -> android.graphics.BlendMode.MULTIPLY
                BlendKind.OVERLAY -> android.graphics.BlendMode.OVERLAY
                BlendKind.NORMAL -> android.graphics.BlendMode.SRC_OVER
            }
        } else {
            val mode = when (blend) {
                BlendKind.ADD -> PorterDuff.Mode.ADD
                BlendKind.SCREEN -> PorterDuff.Mode.SCREEN
                BlendKind.MULTIPLY -> PorterDuff.Mode.MULTIPLY
                BlendKind.OVERLAY -> PorterDuff.Mode.OVERLAY
                BlendKind.NORMAL -> PorterDuff.Mode.SRC_OVER
            }
            paint.xfermode = PorterDuffXfermode(mode)
        }
    }
}
