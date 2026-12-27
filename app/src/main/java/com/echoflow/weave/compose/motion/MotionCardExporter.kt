package com.echoflow.weave.compose.motion

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.echoflow.weave.core.motion.MotionScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders any live Weave [MotionScene] frame into a framed, high-DPI Studio Card PNG
 * (with title, beat badge, caption, and subtle EchoFlow signature) and hands it to Android's
 * native Share Sheet via EchoFlow's `FileProvider` (`cache/shared_docs`).
 */
object MotionCardExporter {

    private const val MAX_CACHED_CARDS = 8

    /** Derives a theme-matched [MotionBitmapPalette] directly from Compose's active [ColorScheme]. */
    fun paletteFromScheme(scheme: ColorScheme): MotionBitmapPalette = MotionBitmapPalette(
        background = scheme.surfaceContainerLowest.toArgb(),
        surface = scheme.surfaceContainer.toArgb(),
        primary = scheme.primary.toArgb(),
        secondary = scheme.secondary.toArgb(),
        tertiary = scheme.tertiary.toArgb(),
        positive = scheme.tertiary.toArgb(),
        negative = scheme.error.toArgb(),
        warning = scheme.secondary.toArgb(),
        onSurface = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(),
        outline = scheme.outlineVariant.toArgb(),
    )

    /** Pure offscreen studio card compositor — safe to call on background threads and unit tests. */
    fun renderStudioCard(
        scene: MotionScene,
        title: String,
        caption: String = "",
        beatBadge: String? = null,
        timeMs: Long = 0L,
        palette: MotionBitmapPalette = MotionBitmapPalette(),
        widthPx: Int = 1080,
        heightPx: Int = 780,
        liveMarks: List<com.echoflow.weave.core.motion.MotionMark>? = null,
        liveCamera: com.echoflow.weave.core.motion.CameraTarget? = null,
        liveSnapshot: MotionRenderSnapshot? = null,
    ): Bitmap {
        val w = widthPx.coerceIn(480, 1600)
        val h = heightPx.coerceIn(360, 1400)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        // 1. Subtle studio gradient backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                palette.surface,
                palette.background,
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 2. Outer Studio Card container
        val pad = w * 0.045f
        val cardRect = RectF(pad, pad, w - pad, h - pad)
        val corner = w * 0.032f
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.background
            style = Paint.Style.FILL
        }
        c.drawRoundRect(cardRect, corner, corner, cardFill)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.outline, 130)
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.0024f).coerceAtLeast(1.5f)
        }
        c.drawRoundRect(cardRect, corner, corner, borderPaint)

        val innerPad = w * 0.04f
        val contentLeft = cardRect.left + innerPad
        val contentRight = cardRect.right - innerPad
        val headerY = cardRect.top + innerPad + w * 0.028f

        // 3. Header title + optional beat pill
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.onSurface
            textSize = w * 0.032f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cleanTitle = title.trim().ifEmpty { "Interactive Visual" }.take(44)
        c.drawText(cleanTitle, contentLeft, headerY, titlePaint)

        if (!beatBadge.isNullOrBlank()) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.primary
                textSize = w * 0.021f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bw = badgePaint.measureText(beatBadge)
            val pillPadX = w * 0.018f
            val pillH = w * 0.036f
            val pillRect = RectF(
                contentRight - bw - pillPadX * 2,
                headerY - pillH * 0.78f,
                contentRight,
                headerY + pillH * 0.22f,
            )
            c.drawRoundRect(
                pillRect,
                pillH * 0.5f,
                pillH * 0.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.primary, 36) },
            )
            c.drawText(beatBadge, pillRect.left + pillPadX, headerY - pillH * 0.06f, badgePaint)
        }

        // 4. Framed Motion Scene bitmap
        val hasCaption = caption.isNotBlank()
        val stageTop = headerY + w * 0.028f
        val footerReserve = if (hasCaption) h * 0.165f else h * 0.085f
        val stageBottom = (cardRect.bottom - footerReserve).coerceAtLeast(stageTop + 120f)
        val stageRect = RectF(contentLeft, stageTop, contentRight, stageBottom)

        val stageW = stageRect.width().toInt().coerceAtLeast(120)
        val stageH = stageRect.height().toInt().coerceAtLeast(120)
        val effectiveMarks = liveSnapshot?.marks ?: liveMarks
        val effectiveScene = if (!effectiveMarks.isNullOrEmpty() || liveCamera != null) {
            scene.copy(
                marks = effectiveMarks ?: scene.marks,
                beats = if (!effectiveMarks.isNullOrEmpty()) emptyList() else scene.beats,
                camera = liveCamera ?: scene.camera,
            )
        } else scene
        val sceneBmp = MotionBitmapRenderer.renderFrame(
            scene = effectiveScene,
            widthPx = stageW,
            heightPx = stageH,
            timeMs = if (!effectiveMarks.isNullOrEmpty()) 0L else timeMs,
            palette = palette,
            reducedMotion = true,
            liveSnapshot = liveSnapshot,
        )
        val stageCorner = w * 0.02f
        val stageBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.surface
            style = Paint.Style.FILL
        }
        c.drawRoundRect(stageRect, stageCorner, stageCorner, stageBgPaint)
        c.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(stageRect, stageCorner, stageCorner, android.graphics.Path.Direction.CW)
        }
        c.clipPath(clipPath)
        c.drawBitmap(sceneBmp, stageRect.left, stageRect.top, null)
        c.restore()
        c.drawRoundRect(stageRect, stageCorner, stageCorner, borderPaint)

        // 5. Optional narration caption
        if (hasCaption) {
            val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.onSurface
                textSize = w * 0.022f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val clipped = caption.trim().replace('\n', ' ').take(92)
            c.drawText(clipped, contentLeft, stageRect.bottom + h * 0.055f, capPaint)
        }

        // 6. Subtle studio signature footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textSize = w * 0.018f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c.drawText("EchoFlow Studio", contentLeft, cardRect.bottom - innerPad * 0.45f, footerPaint)

        return bmp
    }

    /** Renders, writes to `cache/shared_docs`, prunes stale exports, and opens Android's Share Sheet. */
    suspend fun shareStudioCard(
        context: Context,
        scene: MotionScene,
        title: String,
        caption: String,
        beatBadge: String?,
        timeMs: Long,
        palette: MotionBitmapPalette,
        liveMarks: List<com.echoflow.weave.core.motion.MotionMark>? = null,
        liveCamera: com.echoflow.weave.core.motion.CameraTarget? = null,
        liveSnapshot: MotionRenderSnapshot? = null,
    ): Boolean {
        // Snapshot mutable particle/trail state on caller thread before moving to background rendering
        val frozenSnapshot = liveSnapshot?.copy(
            particles = liveSnapshot.particles.map { it.copy() },
            trails = liveSnapshot.trails.map { it.copy(points = it.points.toList()) },
            impacts = liveSnapshot.impacts.map { it.copy() },
        )
        val file = withContext(Dispatchers.Default) {
            runCatching {
                val bmp = renderStudioCard(
                    scene = scene,
                    title = title,
                    caption = caption,
                    beatBadge = beatBadge,
                    timeMs = timeMs,
                    palette = palette,
                    liveMarks = liveMarks,
                    liveCamera = liveCamera,
                    liveSnapshot = frozenSnapshot,
                )
                val dir = File(context.cacheDir, "shared_docs").apply { mkdirs() }
                // Prune oldest share cards so cache remains bounded
                dir.listFiles { f -> f.name.startsWith("weave-card-") && f.name.endsWith(".png") }
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(MAX_CACHED_CARDS - 1)
                    ?.forEach { runCatching { it.delete() } }

                val out = File(dir, "weave-card-${System.currentTimeMillis()}.png")
                out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                out
            }.getOrNull()
        } ?: return false
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, "Share visual card")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(chooser); true }.getOrDefault(false)
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        (argb and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
