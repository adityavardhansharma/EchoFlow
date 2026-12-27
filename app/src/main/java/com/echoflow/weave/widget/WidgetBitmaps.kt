package com.echoflow.weave.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.echoflow.weave.compose.motion.MotionBitmapRenderer
import com.echoflow.weave.core.motion.MotionScene
import com.echoflow.weave.core.widget.WidgetProfile
import com.echoflow.weave.runtime.WeaveTools
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Style-matched anti-aliased offscreen Bitmap renderers for EchoFlow's modern non-M3 home-screen
 * widgets: icons, sparklines, gradient charts, thin-arc & dot-matrix gauges, habit heatcals,
 * geometric analog clocks, expressive shapes, and live `Canvas` motion snapshots.
 */
object WidgetBitmaps {
    const val MAX_IMAGES = 3
    const val IMAGE_PX = 480
    private const val IMAGE_BYTES = 2L * 1024 * 1024

    /** A Material Symbols vector as a white mask. */
    fun glyph(vector: ImageVector, px: Int): Bitmap {
        val size = px.coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(size / vector.viewportWidth, size / vector.viewportHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        fun draw(g: VectorGroup) {
            canvas.save()
            canvas.translate(g.translationX + g.pivotX, g.translationY + g.pivotY)
            canvas.rotate(g.rotation)
            canvas.scale(g.scaleX, g.scaleY)
            canvas.translate(-g.pivotX, -g.pivotY)
            for (child in g) when (child) {
                is VectorGroup -> draw(child)
                is VectorPath -> {
                    val path = child.pathData.toPath().asAndroidPath()
                    path.fillType = if (child.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                    if (child.fill != null) {
                        paint.style = Paint.Style.FILL
                        paint.alpha = (child.fillAlpha * 255).toInt().coerceIn(0, 255)
                        canvas.drawPath(path, paint)
                    }
                    if (child.stroke != null && child.strokeLineWidth > 0f) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = child.strokeLineWidth
                        paint.strokeCap = if (child.strokeLineCap == StrokeCap.Round) Paint.Cap.ROUND else Paint.Cap.BUTT
                        paint.strokeJoin = if (child.strokeLineJoin == StrokeJoin.Round) Paint.Join.ROUND else Paint.Join.MITER
                        paint.alpha = (child.strokeAlpha * 255).toInt().coerceIn(0, 255)
                        canvas.drawPath(path, paint)
                    }
                }
            }
            canvas.restore()
        }
        draw(vector.root)
        return bmp
    }

    /** A smooth cubic-Bezier sparkline as a crisp white mask with a subtle terminal dot, [w] × [h] px. */
    fun spark(values: List<Double>, w: Int, h: Int, strokePx: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(32), h.coerceAtLeast(16), Bitmap.Config.ARGB_8888)
        if (values.size < 2) return bmp
        val lo = values.min()
        val hi = values.max()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val pad = strokePx * 2.2f
        val pts = values.mapIndexed { i, v ->
            val x = pad + (bmp.width - 2 * pad) * i / (values.size - 1)
            val y = (bmp.height - pad - (bmp.height - 2 * pad) * ((v - lo) / span)).toFloat()
            x to y
        }
        val path = Path().apply {
            moveTo(pts.first().first, pts.first().second)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val cur = pts[i]
                val mx = (prev.first + cur.first) * 0.5f
                cubicTo(mx, prev.second, mx, cur.second, cur.first, cur.second)
            }
        }
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, paint)
        val tip = pts.last()
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x55FFFFFF }
        canvas.drawCircle(tip.first, tip.second, strokePx * 1.9f, dot)
        dot.color = android.graphics.Color.WHITE
        canvas.drawCircle(tip.first, tip.second, strokePx * 1.05f, dot)
        return bmp
    }

    /** Modern style-matched chart bitmap (Line, Area with gradient fill, rounded Bar, or thin Donut). */
    fun chart(
        kind: WidgetProfile.ChartKind,
        values: List<Double>,
        palette: WidgetPalette,
        tone: String?,
        wPx: Int,
        hPx: Int,
    ): Bitmap {
        val w = wPx.coerceIn(96, 900)
        val h = hPx.coerceIn(48, 500)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (values.isEmpty()) return bmp
        val c = Canvas(bmp)
        val accent = palette.toneColor(tone)

        when (kind) {
            WidgetProfile.ChartKind.BAR -> {
                val minV = min(0.0, values.min())
                val maxV = max(0.0, values.max())
                val span = (maxV - minV).coerceAtLeast(1e-6)
                val padX = w * 0.04f
                val padY = h * 0.12f
                val plotH = h - padY * 2f
                val zeroY = (padY + plotH * (maxV / span)).toFloat()
                val slotW = (w - padX * 2f) / values.size.coerceAtLeast(1)
                val barW = (slotW * 0.62f).coerceIn(6f, 44f)
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                val peakAbs = values.maxOf { kotlin.math.abs(it) }
                // Subtle baseline when chart contains zero or negative values
                if (minV < 0.0) {
                    val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(palette.textMuted, 0.3f)
                        strokeWidth = 1.5f
                    }
                    c.drawLine(padX, zeroY, w - padX, zeroY, basePaint)
                }
                values.forEachIndexed { i, v ->
                    val left = padX + i * slotW + (slotW - barW) * 0.5f
                    val yVal = (padY + plotH * ((maxV - v) / span)).toFloat()
                    val top = min(zeroY, yVal)
                    val bottom = max(zeroY, yVal)
                    val bh = bottom - top
                    val isPeak = peakAbs > 0.0 && kotlin.math.abs(v) >= peakAbs * 0.999
                    fill.color = when {
                        v < 0.0 -> if (isPeak) palette.negative else withAlpha(palette.negative, 0.55f)
                        v == 0.0 -> withAlpha(palette.textMuted, 0.35f)
                        else -> if (isPeak) accent else withAlpha(accent, 0.42f)
                    }
                    val drawTop = if (bh < 2f) zeroY - 1.5f else top
                    val drawBottom = if (bh < 2f) zeroY + 1.5f else bottom
                    val r = min(barW * 0.45f, min(10f, (drawBottom - drawTop) * 0.5f))
                    c.drawRoundRect(RectF(left, drawTop, left + barW, drawBottom), r, r, fill)
                }
            }
            WidgetProfile.ChartKind.DONUT -> {
                val sum = values.sumOf { max(0.0, it) }.coerceAtLeast(1e-6)
                val strokeW = min(w, h) * 0.16f
                val radius = min(w, h) * 0.5f - strokeW
                val cx = w * 0.5f
                val cy = h * 0.5f
                val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
                val colors = listOf(accent, palette.secondary, palette.positive, palette.warning, palette.textMuted)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokeW
                    strokeCap = Paint.Cap.ROUND
                }
                var start = -90f
                values.forEachIndexed { i, v ->
                    val sweep = ((max(0.0, v) / sum) * 360.0).toFloat()
                    if (sweep > 3f) {
                        paint.color = colors[i % colors.size]
                        c.drawArc(rect, start + 3f, sweep - 6f, false, paint)
                    }
                    start += sweep
                }
            }
            WidgetProfile.ChartKind.LINE, WidgetProfile.ChartKind.AREA -> {
                if (values.size < 2) return bmp
                val lo = values.min()
                val hi = values.max()
                val span = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
                val padX = w * 0.04f
                val padY = h * 0.14f
                val pts = values.mapIndexed { i, v ->
                    val x = padX + (w - padX * 2f) * i / (values.size - 1)
                    val y = (h - padY - (h - padY * 2f) * ((v - lo) / span)).toFloat()
                    x to y
                }
                val linePath = Path().apply {
                    moveTo(pts.first().first, pts.first().second)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val cur = pts[i]
                        val mx = (prev.first + cur.first) * 0.5f
                        cubicTo(mx, prev.second, mx, cur.second, cur.first, cur.second)
                    }
                }
                // Gradient area fill for both AREA and modern LINE polish
                val areaPath = Path(linePath).apply {
                    lineTo(pts.last().first, h - padY * 0.4f)
                    lineTo(pts.first().first, h - padY * 0.4f)
                    close()
                }
                val areaAlpha = if (kind == WidgetProfile.ChartKind.AREA) 0.36f else 0.18f
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    shader = LinearGradient(0f, padY, 0f, h.toFloat(), withAlpha(accent, areaAlpha), 0x00000000, Shader.TileMode.CLAMP)
                }
                c.drawPath(areaPath, fillPaint)

                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    style = Paint.Style.STROKE
                    strokeWidth = max(3f, h * 0.04f)
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                c.drawPath(linePath, strokePaint)

                // Glowing terminal dot
                val tip = pts.last()
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                dotPaint.color = withAlpha(accent, 0.28f)
                c.drawCircle(tip.first, tip.second, strokePaint.strokeWidth * 2.2f, dotPaint)
                dotPaint.color = accent
                c.drawCircle(tip.first, tip.second, strokePaint.strokeWidth * 1.1f, dotPaint)
            }
        }
        return bmp
    }

    /** Thin-arc (or Nothing-inspired dot-matrix segmented arc in `DOT` style) gauge bitmap. */
    fun gauge(
        fraction: Float,
        valueText: String,
        label: String,
        palette: WidgetPalette,
        tone: String?,
        sizePx: Int,
    ): Bitmap {
        val sz = sizePx.coerceIn(96, 480)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val accent = palette.toneColor(tone)
        val f = fraction.coerceIn(0f, 1f)
        val cx = sz * 0.5f
        val cy = sz * 0.54f
        val r = sz * 0.38f

        if (palette.useDotMatrix) {
            val totalDots = 18
            val lit = (f * totalDots).toInt().coerceIn(0, totalDots)
            val dotR = max(2.5f, sz * 0.032f)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (i in 0 until totalDots) {
                val deg = 135.0 + (270.0 * i / (totalDots - 1))
                val rad = deg * PI / 180.0
                val dx = cx + (cos(rad) * r).toFloat()
                val dy = cy + (sin(rad) * r).toFloat()
                dotPaint.color = if (i < lit) accent else withAlpha(palette.textMuted, 0.28f)
                c.drawCircle(dx, dy, dotR, dotPaint)
            }
        } else {
            val strokeW = max(5f, sz * 0.075f)
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                strokeCap = Paint.Cap.ROUND
            }
            arcPaint.color = withAlpha(palette.textMuted, 0.22f)
            c.drawArc(rect, 135f, 270f, false, arcPaint)
            arcPaint.color = accent
            c.drawArc(rect, 135f, 270f * f, false, arcPaint)
            if (f > 0.02f) {
                val tipRad = (135.0 + 270.0 * f) * PI / 180.0
                val tx = cx + (cos(tipRad) * r).toFloat()
                val ty = cy + (sin(tipRad) * r).toFloat()
                val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = withAlpha(accent, 0.28f) }
                c.drawCircle(tx, ty, strokeW * 1.15f, halo)
            }
        }

        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textPrimary
            textAlign = Paint.Align.CENTER
            textSize = sz * 0.22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c.drawText(valueText.take(8), cx, cy + valPaint.textSize * 0.15f, valPaint)

        if (label.isNotBlank()) {
            val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.textMuted
                textAlign = Paint.Align.CENTER
                textSize = sz * 0.115f
            }
            c.drawText(label.take(12), cx, sz * 0.88f, lblPaint)
        }
        return bmp
    }

    /** Crisp 4×7 rounded habit/activity heatmap bitmap. */
    fun heatcal(values: List<Double>, palette: WidgetPalette, tone: String?, wPx: Int, hPx: Int): Bitmap {
        val w = wPx.coerceIn(100, 720)
        val h = hPx.coerceIn(48, 320)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val accent = palette.toneColor(tone)
        val cols = 7
        val rows = 4
        val gap = max(3f, min(w, h) * 0.045f)
        val cellW = (w - gap * (cols + 1)) / cols
        val cellH = (h - gap * (rows + 1)) / rows
        val cell = min(cellW, cellH).coerceAtLeast(4f)
        val startX = (w - (cols * cell + (cols - 1) * gap)) * 0.5f
        val startY = (h - (rows * cell + (rows - 1) * gap)) * 0.5f
        val maxV = values.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        for (idx in 0 until cols * rows) {
            val r = idx / cols
            val col = idx % cols
            val x = startX + col * (cell + gap)
            val y = startY + r * (cell + gap)
            val v = values.getOrNull(idx) ?: 0.0
            val level = (v / maxV).toFloat().coerceIn(0f, 1f)
            paint.color = if (level <= 0.01f) withAlpha(palette.textMuted, 0.16f)
            else withAlpha(accent, 0.25f + 0.75f * level)
            if (palette.useDotMatrix) {
                c.drawCircle(x + cell * 0.5f, y + cell * 0.5f, cell * 0.44f, paint)
            } else {
                val cr = cell * 0.28f
                c.drawRoundRect(RectF(x, y, x + cell, y + cell), cr, cr, paint)
            }
        }
        return bmp
    }

    /** Minimalist geometric analog clock bitmap matched to the active widget style and time zone. */
    fun clock(epochMs: Long, palette: WidgetPalette, sizePx: Int, zoneId: String? = null): Bitmap {
        val sz = sizePx.coerceIn(96, 420)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = sz * 0.5f
        val cy = sz * 0.5f
        val r = sz * 0.44f

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(2f, sz * 0.02f)
            color = palette.tileBorder
        }
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = palette.tileBg }
        c.drawCircle(cx, cy, r, bg)
        c.drawCircle(cx, cy, r, ring)

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.textMuted; strokeWidth = max(2f, sz * 0.018f); strokeCap = Paint.Cap.ROUND }
        if (!palette.useDotMatrix) {
            val minTick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.textMuted, 0.28f); strokeWidth = max(1f, sz * 0.008f) }
            for (m in 0 until 60) {
                if (m % 5 == 0) continue
                val a = (m * 6.0 - 90.0) * PI / 180.0
                c.drawLine(
                    cx + (cos(a) * r * 0.89f).toFloat(), cy + (sin(a) * r * 0.89f).toFloat(),
                    cx + (cos(a) * r * 0.93f).toFloat(), cy + (sin(a) * r * 0.93f).toFloat(),
                    minTick,
                )
            }
        }
        for (i in 0 until 12) {
            val a = (i * 30.0 - 90.0) * PI / 180.0
            val inner = if (i % 3 == 0) r * 0.78f else r * 0.86f
            if (palette.useDotMatrix) {
                c.drawCircle(cx + (cos(a) * r * 0.82f).toFloat(), cy + (sin(a) * r * 0.82f).toFloat(), if (i % 3 == 0) sz * 0.024f else sz * 0.014f, tickPaint)
            } else {
                c.drawLine(
                    cx + (cos(a) * inner).toFloat(), cy + (sin(a) * inner).toFloat(),
                    cx + (cos(a) * r * 0.92f).toFloat(), cy + (sin(a) * r * 0.92f).toFloat(),
                    tickPaint,
                )
            }
        }

        val tz = zoneId?.let { TimeZone.getTimeZone(it) } ?: TimeZone.getDefault()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
        val hour = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60.0
        val minAngle = (cal.get(Calendar.MINUTE) * 6.0 - 90.0) * PI / 180.0
        val hourAngle = (hour * 30.0 - 90.0) * PI / 180.0

        val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textPrimary
            strokeCap = Paint.Cap.ROUND
            strokeWidth = max(4f, sz * 0.042f)
        }
        c.drawLine(cx, cy, cx + (cos(hourAngle) * r * 0.5f).toFloat(), cy + (sin(hourAngle) * r * 0.5f).toFloat(), hand)
        hand.strokeWidth = max(2.5f, sz * 0.028f)
        c.drawLine(cx, cy, cx + (cos(minAngle) * r * 0.72f).toFloat(), cy + (sin(minAngle) * r * 0.72f).toFloat(), hand)

        val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = palette.accent }
        c.drawCircle(cx, cy, max(4f, sz * 0.045f), cap)
        return bmp
    }

    /** Expressive geometric shape badge bitmap. */
    fun shape(kind: String, palette: WidgetPalette, tone: String?, label: String?, sizePx: Int): Bitmap {
        val sz = sizePx.coerceIn(72, 320)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val accent = palette.toneColor(tone)
        val cx = sz * 0.5f
        val cy = sz * 0.5f
        val r = sz * 0.42f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }

        when (kind) {
            "gem", "diamond" -> {
                val p = Path().apply { moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close() }
                c.drawPath(p, paint)
            }
            "burst", "sunny", "flower", "cookie" -> {
                val petals = if (kind == "burst") 10 else 8
                val p = Path()
                for (i in 0 until petals * 2) {
                    val rad = if (i % 2 == 0) r else r * 0.72f
                    val a = i * PI / petals
                    val x = cx + (cos(a) * rad).toFloat()
                    val y = cy + (sin(a) * rad).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                c.drawPath(p, paint)
            }
            else -> c.drawRoundRect(RectF(cx - r, cy - r * 0.68f, cx + r, cy + r * 0.68f), r * 0.68f, r * 0.68f, paint)
        }

        if (!label.isNullOrBlank()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.pillFg
                textAlign = Paint.Align.CENTER
                textSize = sz * 0.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            c.drawText(label.take(6), cx, cy - (tp.descent() + tp.ascent()) * 0.5f, tp)
        }
        return bmp
    }

    /** Renders a Weave `Canvas` [MotionScene] snapshot styled cleanly to match the widget palette. */
    fun canvasSnapshot(scene: MotionScene, palette: WidgetPalette, wPx: Int, hPx: Int): Bitmap =
        MotionBitmapRenderer.renderFrame(
            scene = scene,
            widthPx = wPx.coerceIn(120, 720),
            heightPx = hPx.coerceIn(80, 480),
            timeMs = 0L,
            palette = palette.toMotionBitmapPalette(),
            reducedMotion = true,
        )

    /** An https image, scaled so its longest side is at most [IMAGE_PX]; null when it can't load. */
    suspend fun image(url: String): Bitmap? {
        val bytes = WeaveTools.fetchBytes(url, IMAGE_BYTES) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= IMAGE_PX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = IMAGE_PX.toFloat() / maxOf(decoded.width, decoded.height)
        return if (scale >= 1f) decoded
        else Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (255 * alpha.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
