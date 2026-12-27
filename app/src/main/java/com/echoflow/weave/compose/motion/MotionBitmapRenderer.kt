package com.echoflow.weave.compose.motion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.PathParser
import com.echoflow.weave.core.motion.ArrowMark
import com.echoflow.weave.core.motion.AxesMark
import com.echoflow.weave.core.motion.BodyMark
import com.echoflow.weave.core.motion.BoxMark
import com.echoflow.weave.core.motion.BracketMark
import com.echoflow.weave.core.motion.CircleMark
import com.echoflow.weave.core.motion.ConnectMark
import com.echoflow.weave.core.motion.FieldMark
import com.echoflow.weave.core.motion.FlowMark
import com.echoflow.weave.core.motion.GroupMark
import com.echoflow.weave.core.motion.HandleMark
import com.echoflow.weave.core.motion.IconMark
import com.echoflow.weave.core.motion.ImageMark
import com.echoflow.weave.core.motion.LabelMark
import com.echoflow.weave.core.motion.LineMark
import com.echoflow.weave.core.motion.MagicMove
import com.echoflow.weave.core.motion.MotionCamera
import com.echoflow.weave.core.motion.MotionMark
import com.echoflow.weave.core.motion.MotionParticlesEngine
import com.echoflow.weave.core.motion.MotionScene
import com.echoflow.weave.core.motion.ParticlesMark
import com.echoflow.weave.core.motion.PathMark
import com.echoflow.weave.core.motion.PlotMark
import com.echoflow.weave.core.motion.PointerMark
import com.echoflow.weave.core.motion.PolyMark
import com.echoflow.weave.core.motion.RectMark
import com.echoflow.weave.core.motion.SpotlightMark
import com.echoflow.weave.core.motion.SpringLinkMark
import com.echoflow.weave.core.motion.Vec2
import com.echoflow.weave.core.motion.quadBezier
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Color palette passed into [MotionBitmapRenderer] (supports both app themes and non-M3 widget styles). */
data class MotionBitmapPalette(
    val background: Int = 0x00000000,
    val surface: Int = 0xFF1A1B20.toInt(),
    val primary: Int = 0xFF7DD3FC.toInt(),
    val secondary: Int = 0xFFA78BFA.toInt(),
    val tertiary: Int = 0xFF34D399.toInt(),
    val positive: Int = 0xFF22C55E.toInt(),
    val negative: Int = 0xFFEF4444.toInt(),
    val warning: Int = 0xFFF59E0B.toInt(),
    val onSurface: Int = 0xFFF3F4F6.toInt(),
    val muted: Int = 0xFF9CA3AF.toInt(),
    val outline: Int = 0xFF374151.toInt(),
)

/**
 * Offscreen Android [Canvas] -> [Bitmap] renderer for any [MotionScene] at timestamp [timeMs].
 * Used by modern Glance widgets (`Canvas` snapshots) and snapshot exports without requiring Compose layout.
 */
object MotionBitmapRenderer {

    fun renderFrame(
        scene: MotionScene,
        widthPx: Int,
        heightPx: Int,
        timeMs: Long = 0L,
        palette: MotionBitmapPalette = MotionBitmapPalette(),
        reducedMotion: Boolean = false,
        liveSnapshot: MotionRenderSnapshot? = null,
    ): Bitmap {
        val w = widthPx.coerceIn(64, 1600)
        val h = heightPx.coerceIn(64, 1600)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if ((palette.background ushr 24) > 0) {
            canvas.drawColor(palette.background)
        }

        val frame = MagicMove.evaluate(scene, timeMs, reducedMotion = reducedMotion)
        val cam = MotionCamera(scene.view)
        cam.step(0.016, frame.camera, scene.view, frame.boundsById, reducedMotion = true)
        val ppu = cam.pixelsPerUnit(scene.view, w.toDouble(), h.toDouble()).toFloat()

        fun pt(v: Vec2): Pair<Float, Float> {
            val s = cam.viewToScreen(v, scene.view, w.toDouble(), h.toDouble())
            return s.x.toFloat() to s.y.toFloat()
        }
        fun pt(x: Double, y: Double) = pt(Vec2(x, y))
        fun len(v: Double): Float = (v * ppu).toFloat()

        fun toneColor(name: String?): Int = when (name) {
            "primary" -> palette.primary
            "secondary" -> palette.secondary
            "tertiary" -> palette.tertiary
            "positive" -> palette.positive
            "negative", "error" -> palette.negative
            "warning" -> palette.warning
            "muted", "outline", "outlineVariant" -> palette.muted
            "surface", "surfaceVariant" -> palette.surface
            "onSurface" -> palette.onSurface
            else -> palette.primary
        }

        fun withAlpha(color: Int, alpha: Double): Int {
            val a = ((color ushr 24) * alpha.coerceIn(0.0, 1.0)).toInt().coerceIn(0, 255)
            return (a shl 24) or (color and 0x00FFFFFF)
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        fun drawArrow(start: Vec2, end: Vec2, curve: Double, color: Int, widthPx: Float, dashed: Boolean, arrowHead: Boolean, alpha: Double) {
            val mid = Vec2((start.x + end.x) * 0.5, (start.y + end.y) * 0.5)
            val dir = (end - start).normalized()
            val ctrl = mid + Vec2(-dir.y, dir.x) * curve
            val (x0, y0) = pt(start)
            val (x1, y1) = pt(ctrl)
            val (x2, y2) = pt(end)
            strokePaint.color = withAlpha(color, alpha)
            strokePaint.strokeWidth = max(2f, widthPx)
            strokePaint.pathEffect = if (dashed) DashPathEffect(floatArrayOf(10f, 7f), 0f) else null
            val p = Path().apply {
                moveTo(x0, y0)
                if (kotlin.math.abs(curve) > 0.05) quadTo(x1, y1, x2, y2) else lineTo(x2, y2)
            }
            canvas.drawPath(p, strokePaint)
            strokePaint.pathEffect = null

            if (arrowHead) {
                val prev = quadBezier(start, ctrl, end, 0.94)
                val (px, py) = pt(prev)
                val ang = atan2((y2 - py).toDouble(), (x2 - px).toDouble())
                val head = max(8f, widthPx * 3.2f)
                val headPath = Path().apply {
                    moveTo(x2, y2)
                    lineTo(x2 - (head * cos(ang - 0.45)).toFloat(), y2 - (head * sin(ang - 0.45)).toFloat())
                    lineTo(x2 - (head * cos(ang + 0.45)).toFloat(), y2 - (head * sin(ang + 0.45)).toFloat())
                    close()
                }
                fillPaint.color = withAlpha(color, alpha)
                canvas.drawPath(headPath, fillPaint)
            }
        }

        val deferredWorldMarks = ArrayList<Pair<MotionMark, Double>>()

        fun drawWorldAnchored(mark: MotionMark, effAlpha: Double) {
            when (mark) {
                is ConnectMark -> {
                    val a = frame.boundsById[mark.from] ?: return
                    val b = frame.boundsById[mark.to] ?: return
                    drawArrow(
                        a.edgeToward(b.center, 1.0),
                        b.edgeToward(a.center, 1.0),
                        mark.curve,
                        toneColor(mark.stroke),
                        len(mark.width * 0.45),
                        mark.dashed,
                        mark.arrow,
                        effAlpha,
                    )
                }
                is BracketMark -> {
                    val a = frame.boundsById[mark.from] ?: return
                    val b = frame.boundsById[mark.to] ?: return
                    val u = a.union(b)
                    val c = toneColor(mark.tone)
                    strokePaint.color = withAlpha(c, effAlpha)
                    strokePaint.strokeWidth = 2f
                    val gap = 2.5
                    val tick = 2.2
                    val p = Path()
                    val lx: Float; val ly: Float
                    when (mark.side) {
                        "top" -> {
                            val y = u.top - gap
                            val (x1, y1) = pt(u.left, y + tick); val (x2, y2) = pt(u.left, y)
                            val (x3, y3) = pt(u.right, y); val (x4, y4) = pt(u.right, y + tick)
                            p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.lineTo(x4, y4)
                            val lp = pt(u.cx, y - 3.0); lx = lp.first; ly = lp.second
                        }
                        "left" -> {
                            val x = u.left - gap
                            val (x1, y1) = pt(x + tick, u.top); val (x2, y2) = pt(x, u.top)
                            val (x3, y3) = pt(x, u.bottom); val (x4, y4) = pt(x + tick, u.bottom)
                            p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.lineTo(x4, y4)
                            val lp = pt(x - 4.0, u.cy); lx = lp.first; ly = lp.second
                        }
                        "right" -> {
                            val x = u.right + gap
                            val (x1, y1) = pt(x - tick, u.top); val (x2, y2) = pt(x, u.top)
                            val (x3, y3) = pt(x, u.bottom); val (x4, y4) = pt(x - tick, u.bottom)
                            p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.lineTo(x4, y4)
                            val lp = pt(x + 4.0, u.cy); lx = lp.first; ly = lp.second
                        }
                        else -> {
                            val y = u.bottom + gap
                            val (x1, y1) = pt(u.left, y - tick); val (x2, y2) = pt(u.left, y)
                            val (x3, y3) = pt(u.right, y); val (x4, y4) = pt(u.right, y - tick)
                            p.moveTo(x1, y1); p.lineTo(x2, y2); p.lineTo(x3, y3); p.lineTo(x4, y4)
                            val lp = pt(u.cx, y + 3.5); lx = lp.first; ly = lp.second
                        }
                    }
                    canvas.drawPath(p, strokePaint)
                    mark.label?.let { lbl ->
                        textPaint.color = withAlpha(c, effAlpha)
                        textPaint.textSize = 14f
                        textPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(lbl, lx, ly - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                    }
                }
                is PointerMark -> {
                    val target = frame.boundsById[mark.to] ?: return
                    val c = toneColor(mark.tone)
                    val tip: Vec2
                    val tail: Vec2
                    when (mark.side) {
                        "bottom" -> { tip = Vec2(target.cx, target.bottom + 1.2); tail = Vec2(target.cx, target.bottom + 9.0) }
                        "left" -> { tip = Vec2(target.left - 1.2, target.cy); tail = Vec2(target.left - 10.0, target.cy) }
                        "right" -> { tip = Vec2(target.right + 1.2, target.cy); tail = Vec2(target.right + 10.0, target.cy) }
                        else -> { tip = Vec2(target.cx, target.top - 1.2); tail = Vec2(target.cx, target.top - 9.0) }
                    }
                    drawArrow(tail, tip, 0.0, c, 2.2f, false, true, effAlpha)
                    mark.label?.let { lbl ->
                        val (lx, ly) = pt(tail)
                        textPaint.color = withAlpha(c, effAlpha)
                        textPaint.textSize = 14f
                        textPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(lbl, lx, ly - 8f, textPaint)
                    }
                }
                is SpringLinkMark -> {
                    val a = frame.boundsById[mark.from]?.center ?: return
                    val b = frame.boundsById[mark.to]?.center ?: return
                    val (x0, y0) = pt(a); val (x1, y1) = pt(b)
                    strokePaint.color = withAlpha(toneColor(mark.stroke), effAlpha)
                    strokePaint.strokeWidth = 2f
                    val dist = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(1f)
                    val ux = (x1 - x0) / dist; val uy = (y1 - y0) / dist
                    val nx = -uy; val ny = ux
                    val path = Path().apply {
                        moveTo(x0, y0)
                        for (i in 1..6) {
                            val t = i / 7f
                            val sign = if (i % 2 == 0) 1f else -1f
                            lineTo(x0 + (x1 - x0) * t + nx * 6f * sign, y0 + (y1 - y0) * t + ny * 6f * sign)
                        }
                        lineTo(x1, y1)
                    }
                    canvas.drawPath(path, strokePaint)
                }
                is SpotlightMark -> {
                    val b = frame.boundsById[mark.target]?.expand(mark.pad) ?: return
                    val (x, y) = pt(b.left, b.top)
                    val rect = RectF(x, y, x + len(b.width), y + len(b.height))
                    val c = toneColor(mark.tone)
                    fillPaint.color = withAlpha(c, effAlpha * 0.14)
                    canvas.drawRoundRect(rect, 14f, 14f, fillPaint)
                    strokePaint.color = withAlpha(c, effAlpha * 0.85)
                    strokePaint.strokeWidth = 2.5f
                    canvas.drawRoundRect(rect, 14f, 14f, strokePaint)
                }
                else -> Unit
            }
        }

        fun drawMark(mark: MotionMark, parentAlpha: Double = 1.0) {
            val effAlpha = (mark.opacity * parentAlpha).coerceIn(0.0, 1.0)
            if (effAlpha <= 0.01) return
            when (mark) {
                is AxesMark -> {
                    val (x0, x1) = mark.xRange
                    val (y0, y1) = mark.yRange
                    if (mark.grid) {
                        strokePaint.color = withAlpha(palette.outline, effAlpha * 0.35)
                        strokePaint.strokeWidth = 1f
                        for (i in 0..mark.ticks) {
                            val gx = x0 + (x1 - x0) * i / mark.ticks
                            val gy = y0 + (y1 - y0) * i / mark.ticks
                            val (ax, ay) = pt(gx, y0); val (bx, by) = pt(gx, y1)
                            canvas.drawLine(ax, ay, bx, by, strokePaint)
                            val (cx, cy) = pt(x0, gy); val (dx, dy) = pt(x1, gy)
                            canvas.drawLine(cx, cy, dx, dy, strokePaint)
                        }
                    }
                    strokePaint.color = withAlpha(palette.muted, effAlpha * 0.75)
                    strokePaint.strokeWidth = 2f
                    val ox = mark.origin.x.coerceIn(min(x0, x1), max(x0, x1))
                    val oy = mark.origin.y.coerceIn(min(y0, y1), max(y0, y1))
                    val (hx0, hy0) = pt(x0, oy); val (hx1, hy1) = pt(x1, oy)
                    canvas.drawLine(hx0, hy0, hx1, hy1, strokePaint)
                    val (vx0, vy0) = pt(ox, y0); val (vx1, vy1) = pt(ox, y1)
                    canvas.drawLine(vx0, vy0, vx1, vy1, strokePaint)
                }
                is PlotMark -> {
                    if (mark.points.size < 2) return
                    val p = Path()
                    val (fx, fy) = pt(mark.points.first())
                    p.moveTo(fx, fy)
                    val endIdx = ((mark.points.lastIndex) * mark.trim).toInt().coerceIn(1, mark.points.lastIndex)
                    for (i in 1..endIdx) {
                        val (px, py) = pt(mark.points[i])
                        p.lineTo(px, py)
                    }
                    strokePaint.color = withAlpha(toneColor(mark.stroke), effAlpha)
                    strokePaint.strokeWidth = max(2.5f, len(mark.width * 0.5))
                    canvas.drawPath(p, strokePaint)
                }
                is BoxMark -> {
                    val (x, y) = pt(mark.x, mark.y)
                    val bw = max(4f, len(mark.w))
                    val bh = max(4f, len(mark.h))
                    val r = len(mark.radius).coerceAtMost(min(bw, bh) * 0.4f)
                    val rect = RectF(x, y, x + bw, y + bh)
                    val accent = toneColor(mark.tone)
                    fillPaint.color = withAlpha(if (mark.tone == "neutral") palette.surface else accent, effAlpha * if (mark.tone == "neutral") 0.9 else 0.22)
                    canvas.drawRoundRect(rect, r, r, fillPaint)
                    strokePaint.color = withAlpha(if (mark.tone == "neutral") palette.outline else accent, effAlpha * 0.9)
                    strokePaint.strokeWidth = 2f
                    canvas.drawRoundRect(rect, r, r, strokePaint)
                    val lbl = mark.label
                    if (!lbl.isNullOrBlank()) {
                        textPaint.color = withAlpha(palette.onSurface, effAlpha)
                        textPaint.textSize = (bh * 0.34f).coerceIn(11f, 24f)
                        textPaint.textAlign = Paint.Align.CENTER
                        val cy = y + bh * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f
                        canvas.drawText(lbl, x + bw * 0.5f, cy, textPaint)
                    }
                }
                is CircleMark -> {
                    val (cx, cy) = pt(mark.x, mark.y)
                    val r = max(2f, len(mark.r * mark.scale))
                    mark.fill?.let {
                        fillPaint.color = withAlpha(toneColor(it), effAlpha)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                    }
                    mark.stroke?.let {
                        strokePaint.color = withAlpha(toneColor(it), effAlpha)
                        strokePaint.strokeWidth = max(1.5f, len(mark.width * 0.45))
                        canvas.drawCircle(cx, cy, r, strokePaint)
                    }
                }
                is RectMark -> {
                    val (x, y) = pt(mark.x, mark.y)
                    val rect = RectF(x, y, x + max(2f, len(mark.w)), y + max(2f, len(mark.h)))
                    val r = len(mark.radius)
                    mark.fill?.let {
                        fillPaint.color = withAlpha(toneColor(it), effAlpha)
                        canvas.drawRoundRect(rect, r, r, fillPaint)
                    }
                    mark.stroke?.let {
                        strokePaint.color = withAlpha(toneColor(it), effAlpha)
                        strokePaint.strokeWidth = max(1.5f, len(mark.width * 0.45))
                        canvas.drawRoundRect(rect, r, r, strokePaint)
                    }
                }
                is ImageMark -> {
                    val (x, y) = pt(mark.x, mark.y)
                    val rect = RectF(x, y, x + max(2f, len(mark.w)), y + max(2f, len(mark.h)))
                    fillPaint.color = withAlpha(palette.surface, effAlpha)
                    canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                    strokePaint.color = withAlpha(palette.outline, effAlpha * 0.7)
                    strokePaint.strokeWidth = 1.5f
                    canvas.drawRoundRect(rect, 8f, 8f, strokePaint)
                }
                is LineMark -> {
                    val (x1, y1) = pt(mark.x1, mark.y1)
                    val (x2, y2) = pt(mark.x2, mark.y2)
                    strokePaint.color = withAlpha(toneColor(mark.stroke), effAlpha)
                    strokePaint.strokeWidth = max(1.5f, len(mark.width * 0.45))
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
                is ArrowMark -> drawArrow(
                    Vec2(mark.x1, mark.y1),
                    Vec2(mark.x2, mark.y2),
                    mark.curve,
                    toneColor(mark.stroke),
                    len(mark.width * 0.45),
                    mark.dashed,
                    true,
                    effAlpha,
                )
                is ConnectMark, is BracketMark, is PointerMark, is SpringLinkMark, is SpotlightMark -> {
                    deferredWorldMarks += mark to effAlpha
                }
                is PathMark -> {
                    if (mark.d.isBlank() || mark.trim <= 0.001) return
                    val p = runCatching { PathParser.createPathFromPathData(mark.d) }.getOrNull() ?: return
                    val (ox, oy) = pt(0.0, 0.0)
                    val mtx = Matrix().apply {
                        postScale(ppu, ppu)
                        postTranslate(ox, oy)
                    }
                    p.transform(mtx)
                    mark.fill?.let {
                        fillPaint.color = withAlpha(toneColor(it), effAlpha)
                        canvas.drawPath(p, fillPaint)
                    }
                    mark.stroke?.let {
                        strokePaint.color = withAlpha(toneColor(it), effAlpha)
                        strokePaint.strokeWidth = max(1.5f, len(mark.width * 0.45))
                        canvas.drawPath(p, strokePaint)
                    }
                }
                is PolyMark -> {
                    if (mark.points.size < 2) return
                    val p = Path()
                    val (fx, fy) = pt(mark.points.first())
                    p.moveTo(fx, fy)
                    for (i in 1 until mark.points.size) {
                        val (px, py) = pt(mark.points[i])
                        p.lineTo(px, py)
                    }
                    if (mark.closed) p.close()
                    mark.fill?.let { fillPaint.color = withAlpha(toneColor(it), effAlpha); canvas.drawPath(p, fillPaint) }
                    mark.stroke?.let {
                        strokePaint.color = withAlpha(toneColor(it), effAlpha)
                        strokePaint.strokeWidth = max(1.5f, len(mark.width * 0.45))
                        canvas.drawPath(p, strokePaint)
                    }
                }
                is LabelMark -> {
                    if (mark.content.isBlank()) return
                    val (x, y) = pt(mark.x, mark.y)
                    textPaint.color = withAlpha(toneColor(mark.color ?: mark.tone ?: "onSurface"), effAlpha)
                    textPaint.textSize = when (mark.style) {
                        "titleLarge" -> 26f
                        "titleMedium" -> 22f
                        "labelSmall" -> 14f
                        else -> 17f
                    }
                    textPaint.textAlign = when (mark.anchor) {
                        "start" -> Paint.Align.LEFT
                        "end" -> Paint.Align.RIGHT
                        else -> Paint.Align.CENTER
                    }
                    canvas.drawText(mark.content, x, y - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }
                is IconMark -> {
                    val (cx, cy) = pt(mark.x, mark.y)
                    val r = when (mark.size) { "s" -> 10f; "l" -> 18f; else -> 14f }
                    val c = toneColor(mark.tone ?: "primary")
                    fillPaint.color = withAlpha(c, effAlpha * 0.18)
                    canvas.drawCircle(cx, cy, r, fillPaint)
                    strokePaint.color = withAlpha(c, effAlpha * 0.85)
                    strokePaint.strokeWidth = 2f
                    canvas.drawCircle(cx, cy, r, strokePaint)
                    val glyph = mark.name.firstOrNull()?.uppercaseChar()?.toString() ?: "•"
                    textPaint.color = withAlpha(c, effAlpha)
                    textPaint.textSize = r * 1.05f
                    textPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(glyph, cx, cy - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }
                is FieldMark -> {
                    val (cx, cy) = pt(mark.x, mark.y)
                    val rad = len(mark.radius)
                    val c = when (mark.mode) {
                        "repel" -> palette.negative
                        "attract" -> palette.tertiary
                        else -> palette.primary
                    }
                    strokePaint.strokeWidth = 1.6f
                    for (i in 1..3) {
                        strokePaint.color = withAlpha(c, effAlpha * (0.35 - i * 0.08))
                        canvas.drawCircle(cx, cy, rad * (i / 3f), strokePaint)
                    }
                }
                is HandleMark -> {
                    val (cx, cy) = pt(mark.x, mark.y)
                    val r = max(7f, len(mark.r))
                    val c = toneColor(mark.tone)
                    fillPaint.color = withAlpha(c, effAlpha * 0.22)
                    canvas.drawCircle(cx, cy, r * 1.6f, fillPaint)
                    fillPaint.color = withAlpha(palette.surface, effAlpha)
                    canvas.drawCircle(cx, cy, r, fillPaint)
                    strokePaint.color = withAlpha(c, effAlpha)
                    strokePaint.strokeWidth = 3f
                    canvas.drawCircle(cx, cy, r, strokePaint)
                    fillPaint.color = withAlpha(c, effAlpha)
                    canvas.drawCircle(cx, cy, r * 0.45f, fillPaint)
                }
                is BodyMark -> {
                    val (cx, cy) = pt(mark.x, mark.y)
                    val r = max(4f, len(mark.r))
                    fillPaint.color = withAlpha(toneColor(mark.fill), effAlpha)
                    canvas.drawCircle(cx, cy, r, fillPaint)
                }
                is GroupMark -> {
                    val (px, py) = pt(mark.ox, mark.oy)
                    canvas.save()
                    canvas.translate(len(mark.tx), len(mark.ty))
                    if (mark.rotate != 0.0) canvas.rotate(mark.rotate.toFloat(), px, py)
                    if (mark.scale != 1.0) canvas.scale(mark.scale.toFloat(), mark.scale.toFloat(), px, py)
                    mark.children.forEach { drawMark(it, parentAlpha = effAlpha) }
                    canvas.restore()
                }
                is FlowMark, is ParticlesMark -> Unit
            }
        }

        // Render live motion trails behind marks when exporting an active snapshot
        liveSnapshot?.trails?.forEach { ribbon ->
            if (ribbon.points.size >= 2) {
                val c = toneColor(ribbon.tone)
                val maxW = max(2f, len(ribbon.radius))
                for (i in 1 until ribbon.points.size) {
                    val frac = i.toDouble() / ribbon.points.size.toDouble()
                    val (ax, ay) = pt(ribbon.points[i - 1])
                    val (bx, by) = pt(ribbon.points[i])
                    strokePaint.color = withAlpha(c, frac * 0.55 * ribbon.opacity)
                    strokePaint.strokeWidth = maxW * (0.25f + 0.75f * frac.toFloat())
                    canvas.drawLine(ax, ay, bx, by, strokePaint)
                }
            }
        }

        frame.marks.forEach { drawMark(it) }
        deferredWorldMarks.forEach { (m, a) -> drawWorldAnchored(m, a) }

        // Render flow dots (preferring live snapshot flows when provided)
        val flows = liveSnapshot?.flows ?: MotionParticlesEngine().evaluateFlows(timeMs / 1000.0, frame.marks, frame.boundsById)
        for (dot in flows) {
            val (cx, cy) = pt(dot.x, dot.y)
            val r = max(2.5f, len(dot.r))
            val c = toneColor(dot.tone)
            fillPaint.color = withAlpha(c, dot.alpha * 0.3)
            canvas.drawCircle(cx, cy, r * 2f, fillPaint)
            fillPaint.color = withAlpha(c, dot.alpha)
            canvas.drawCircle(cx, cy, r, fillPaint)
        }

        // Render live particles when exporting an active snapshot
        liveSnapshot?.particles?.forEach { p ->
            val (cx, cy) = pt(p.x, p.y)
            val r = max(1.8f, len(p.r))
            val c = toneColor(p.tone)
            fillPaint.color = withAlpha(c, p.alpha * 0.25)
            canvas.drawCircle(cx, cy, r * 2.2f, fillPaint)
            fillPaint.color = withAlpha(c, p.alpha)
            canvas.drawCircle(cx, cy, r, fillPaint)
        }

        // Render live collision shockwave ripples when exporting an active snapshot
        liveSnapshot?.impacts?.forEach { imp ->
            val t = imp.progress
            val fade = (1.0 - t) * (1.0 - t) * imp.intensity
            if (fade > 0.02) {
                val (cx, cy) = pt(imp.x, imp.y)
                val ringR = max(3f, len(2.5 + t * (9.0 + imp.intensity * 6.0)))
                strokePaint.color = withAlpha(palette.primary, fade * 0.7)
                strokePaint.strokeWidth = max(1.5f, len(1.3 * (1.0 - t * 0.6)))
                canvas.drawCircle(cx, cy, ringR, strokePaint)
            }
        }

        return bmp
    }
}
