package com.echoflow.weave.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.echoflow.weave.runtime.WeaveTools

/**
 * Bitmaps for the parts of a widget RemoteViews can't draw (05 §16.2). Each one is drawn in white
 * on transparent and tinted by Glance with a theme colour, so no colour is baked in.
 */
object WidgetBitmaps {
    /** Images per widget, and the longest side each is scaled to: keeps the RemoteViews small. */
    const val MAX_IMAGES = 3
    const val IMAGE_PX = 480
    private const val IMAGE_BYTES = 2L * 1024 * 1024

    /** A Material Symbols vector as a white mask. */
    fun glyph(vector: ImageVector, px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.scale(px / vector.viewportWidth, px / vector.viewportHeight)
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
                    path.fillType = if (child.pathFillType == PathFillType.EvenOdd) android.graphics.Path.FillType.EVEN_ODD else android.graphics.Path.FillType.WINDING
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

    /** A sparkline (04 §11) as a white stroke, [w] × [h] px. */
    fun spark(values: List<Double>, w: Int, h: Int, strokePx: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (values.size < 2) return bmp
        val lo = values.min()
        val hi = values.max()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val pad = strokePx
        val path = android.graphics.Path()
        values.forEachIndexed { i, v ->
            val x = pad + (w - 2 * pad) * i / (values.size - 1)
            val y = (h - pad - (h - 2 * pad) * ((v - lo) / span)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        Canvas(bmp).drawPath(path, paint)
        return bmp
    }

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
}
