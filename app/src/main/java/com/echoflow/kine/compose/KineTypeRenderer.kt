package com.echoflow.kine.compose

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.echoflow.kine.core.KineColor
import com.echoflow.kine.core.KineEase
import com.echoflow.kine.runtime.AnchorKind
import com.echoflow.kine.runtime.EvaluatedActor
import com.echoflow.kine.runtime.TextRevealKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Cinema Kinetic Typography & Odometer Renderer for KINE.
 *
 * Implements Bloodshot-inspired lint-clean typography reveals (`roll_up`, `ink_sweep`,
 * `letter_rise`, `kerning_snap`, `word_wave`, `typewriter`, `split_mask`) and equal-width
 * aperture-clipped rolling digit odometers with velocity-proportional vertical smear.
 */
object KineTypeRenderer {

    private fun makePaint(actor: EvaluatedActor, alpha: Float, trackingOverride: Float? = null): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = actor.fontSize.toFloat()
            color = actor.fill.multiplyAlpha(alpha).argb
            letterSpacing = trackingOverride ?: actor.tracking.toFloat()
            typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(Typeface.SANS_SERIF, actor.fontWeight.coerceIn(100, 900), false)
            } else {
                Typeface.create(Typeface.SANS_SERIF, if (actor.fontWeight >= 600) Typeface.BOLD else Typeface.NORMAL)
            }
            if (actor.shadowBlur > 0.5 && actor.shadowColor.alpha > 0.01f) {
                setShadowLayer(
                    actor.shadowBlur.toFloat(),
                    actor.shadowDx.toFloat(),
                    actor.shadowDy.toFloat(),
                    actor.shadowColor.multiplyAlpha(alpha).argb,
                )
            }
        }
    }

    fun drawType(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val text = actor.text
        if (text.isEmpty()) return
        val p = actor.progress.coerceIn(0.0, 1.0)
        if (p <= 0.001 && actor.reveal != TextRevealKind.INSTANT) return

        val basePaint = makePaint(actor, alpha)
        val fm = basePaint.fontMetrics
        val lineH = fm.descent - fm.ascent
        val baselineY = -(fm.ascent + fm.descent) * 0.5f

        when (actor.reveal) {
            TextRevealKind.INSTANT -> {
                val x = alignedLeft(actor.anchor, basePaint.measureText(text))
                drawGlowAndText(canvas, text, x, baselineY, basePaint, actor, alpha)
            }

            TextRevealKind.ROLL_UP -> {
                val w = basePaint.measureText(text)
                val left = alignedLeft(actor.anchor, w)
                val pad = lineH * 0.18f
                canvas.save()
                canvas.clipRect(left - 16f, baselineY + fm.ascent - pad, left + w + 16f, baselineY + fm.descent + pad)
                val eased = KineEase.SNAP.value(p)
                val dy = ((1.0 - eased) * lineH * 1.15).toFloat()
                val fadeAlpha = (alpha * min(1.0, p / 0.22)).toFloat()
                val rp = makePaint(actor, fadeAlpha)
                drawGlowAndText(canvas, text, left, baselineY + dy, rp, actor, fadeAlpha)
                canvas.restore()
            }

            TextRevealKind.INK_SWEEP -> {
                val w = basePaint.measureText(text)
                val left = alignedLeft(actor.anchor, w)
                val eased = KineEase.WHIP.value(p)
                val revealX = left + (w + 12f) * eased.toFloat()
                canvas.save()
                canvas.clipRect(left - 12f, baselineY + fm.ascent - 16f, revealX, baselineY + fm.descent + 16f)
                drawGlowAndText(canvas, text, left, baselineY, basePaint, actor, alpha)
                canvas.restore()

                // Luminous hot leading edge glint while sweeping
                if (p in 0.02..0.96) {
                    val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = KineColor.mix(actor.fill, KineColor.WHITE, 0.7).multiplyAlpha(alpha * 0.85f).argb
                        strokeWidth = 3f
                        maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL)
                    }
                    canvas.drawLine(revealX, baselineY + fm.ascent * 0.85f, revealX, baselineY + fm.descent * 0.85f, glintPaint)
                }
            }

            TextRevealKind.KERNING_SNAP -> {
                val eased = KineEase.SNAP.value(p)
                val extraTracking = ((1.0 - eased) * 0.34).toFloat()
                val fadeAlpha = (alpha * min(1.0, p / 0.28)).toFloat()
                val kp = makePaint(actor, fadeAlpha, trackingOverride = actor.tracking.toFloat() + extraTracking)
                val w = kp.measureText(text)
                val left = alignedLeft(actor.anchor, w)
                drawGlowAndText(canvas, text, left, baselineY, kp, actor, fadeAlpha)
            }

            TextRevealKind.LETTER_RISE -> {
                val totalW = basePaint.measureText(text)
                var cursorX = alignedLeft(actor.anchor, totalW)
                val n = text.length.coerceAtLeast(1)
                val overlap = 0.55
                for (i in text.indices) {
                    val ch = text.substring(i, i + 1)
                    val cw = basePaint.measureText(ch)
                    val start = if (n > 1) (i.toDouble() / (n - 1)) * overlap else 0.0
                    val localU = ((p - start) / (1.0 - overlap)).coerceIn(0.0, 1.0)
                    if (localU > 0.001) {
                        val e = KineEase.SNAP.value(localU)
                        val dy = ((1.0 - e) * lineH * 0.52).toFloat()
                        val sc = (0.86 + 0.14 * e).toFloat()
                        val la = (alpha * min(1.0, localU / 0.35)).toFloat()
                        val cp = makePaint(actor, la)
                        canvas.save()
                        canvas.translate(cursorX + cw * 0.5f, baselineY + dy)
                        canvas.scale(sc, sc)
                        drawGlowAndText(canvas, ch, -cw * 0.5f, 0f, cp, actor, la)
                        canvas.restore()
                    }
                    cursorX += cw
                }
            }

            TextRevealKind.WORD_WAVE -> {
                val words = text.split(' ')
                val totalW = basePaint.measureText(text)
                val spaceW = basePaint.measureText(" ")
                var cursorX = alignedLeft(actor.anchor, totalW)
                val n = words.size.coerceAtLeast(1)
                val overlap = 0.45
                for (i in words.indices) {
                    val word = words[i]
                    val ww = basePaint.measureText(word)
                    val start = if (n > 1) (i.toDouble() / (n - 1)) * overlap else 0.0
                    val localU = ((p - start) / (1.0 - overlap)).coerceIn(0.0, 1.0)
                    if (localU > 0.001) {
                        val e = KineEase.SNAP.value(localU)
                        val dy = ((1.0 - e) * lineH * 0.58).toFloat()
                        val la = (alpha * min(1.0, localU / 0.3)).toFloat()
                        val wp = makePaint(actor, la)
                        drawGlowAndText(canvas, word, cursorX, baselineY + dy, wp, actor, la)
                    }
                    cursorX += ww + spaceW
                }
            }

            TextRevealKind.TYPEWRITER -> {
                val visibleCount = (text.length * p).toInt().coerceIn(0, text.length)
                val shown = text.substring(0, visibleCount)
                val fullW = basePaint.measureText(text)
                val left = alignedLeft(actor.anchor, fullW)
                if (shown.isNotEmpty()) {
                    drawGlowAndText(canvas, shown, left, baselineY, basePaint, actor, alpha)
                }
                if (p < 0.995) {
                    val curX = left + basePaint.measureText(shown) + 3f
                    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = actor.fill.multiplyAlpha(alpha * 0.85f).argb
                    }
                    canvas.drawRect(curX, baselineY + fm.ascent * 0.85f, curX + max(3f, actor.fontSize.toFloat() * 0.08f), baselineY + fm.descent * 0.6f, barPaint)
                }
            }

            TextRevealKind.SPLIT_MASK -> {
                val w = basePaint.measureText(text)
                val left = alignedLeft(actor.anchor, w)
                val e = KineEase.WHIP.value(p).toFloat()
                val halfOpen = (w * 0.5f + 16f) * e
                val midX = left + w * 0.5f
                canvas.save()
                canvas.clipRect(midX - halfOpen, baselineY + fm.ascent - 16f, midX + halfOpen, baselineY + fm.descent + 16f)
                drawGlowAndText(canvas, text, left, baselineY, basePaint, actor, alpha)
                canvas.restore()
            }
        }
    }

    /**
     * Equal-width tabular rolling odometer inside a tight vertical aperture clip with
     * smooth rolling digit reels and velocity-proportional vertical smear.
     */
    fun drawOdometer(canvas: Canvas, actor: EvaluatedActor, alpha: Float) {
        val paint = makePaint(actor, alpha).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, if (actor.fontWeight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
        val fm = paint.fontMetrics
        val cellH = (fm.descent - fm.ascent) * 1.15f
        val baselineOffset = -(fm.ascent + fm.descent) * 0.5f
        val digitW = paint.measureText("0")

        // Derive displayed decimal precision so rolling reels align cleanly with the finest shown digit
        val decimals = parseFormatDecimals(actor.format)
        val precisionScale = 10.0.pow(decimals)
        val isRolling = abs(actor.valueVelocity) > (0.5 / precisionScale)
        val scaledMag = abs(actor.value) * precisionScale
        val baseScaled = floor(scaledMag)
        val rollFrac = if (isRolling) (scaledMag - baseScaled).toFloat().coerceIn(0f, 0.999f) else 0f
        val displayVal = if (isRolling) {
            val signed = baseScaled / precisionScale
            if (actor.value < 0.0) -signed else signed
        } else {
            actor.value
        }

        // Format with Locale.ROOT so digits are always ASCII '0'..'9' regardless of device locale
        val formatted = try {
            String.format(Locale.ROOT, actor.format, displayVal)
        } catch (_: Throwable) {
            String.format(Locale.ROOT, "%.1f", displayVal)
        }

        // Compute total width using fixed tabular digit cells
        var totalW = 0f
        for (ch in formatted) {
            totalW += if (ch in '0'..'9') digitW else paint.measureText(ch.toString())
        }
        var cursorX = alignedLeft(actor.anchor, totalW)

        // Aperture clip around the odometer row
        canvas.save()
        canvas.clipRect(cursorX - 12f, -cellH * 0.55f, cursorX + totalW + 12f, cellH * 0.55f)

        // Subtle vertical blur smear when counter is rolling rapidly
        val speed = abs(actor.valueVelocity) * precisionScale
        if (speed > 25.0) {
            paint.maskFilter = BlurMaskFilter(min(6f, (speed / 24.0).toFloat()), BlurMaskFilter.Blur.NORMAL)
        }

        val lastDigitIndex = formatted.indexOfLast { it in '0'..'9' }
        val stepDir = if (actor.valueVelocity >= 0.0) 1 else -1

        for (idx in formatted.indices) {
            val ch = formatted[idx]
            if (ch !in '0'..'9') {
                val cw = paint.measureText(ch.toString())
                canvas.drawText(ch.toString(), cursorX, baselineOffset, paint)
                cursorX += cw
            } else {
                val d = ch - '0'
                val roll = if (idx == lastDigitIndex) rollFrac else 0f
                if (roll > 0.01f) {
                    val nextD = (d + stepDir + 10) % 10
                    val yCurr = baselineOffset - roll * cellH * stepDir
                    val yNext = yCurr + cellH * stepDir
                    paint.color = actor.fill.multiplyAlpha(alpha * (1f - roll * 0.65f)).argb
                    canvas.drawText(d.toString(), cursorX, yCurr, paint)
                    paint.color = actor.fill.multiplyAlpha(alpha * (0.35f + roll * 0.65f)).argb
                    canvas.drawText(nextD.toString(), cursorX, yNext, paint)
                    paint.color = actor.fill.multiplyAlpha(alpha).argb
                } else {
                    canvas.drawText(ch.toString(), cursorX, baselineOffset, paint)
                }
                cursorX += digitW
            }
        }
        canvas.restore()
    }

    private fun parseFormatDecimals(fmt: String): Int {
        val m = Regex("""%\d*\.(\d+)[fFeEgG]""").find(fmt)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 4) ?: 0
    }

    private fun drawGlowAndText(
        canvas: Canvas,
        text: String,
        x: Float,
        baselineY: Float,
        paint: Paint,
        actor: EvaluatedActor,
        alpha: Float,
    ) {
        if (actor.glowRadius > 0.5) {
            val gp = Paint(paint).apply {
                color = actor.glowColor.multiplyAlpha(0.55f * alpha).argb
                maskFilter = BlurMaskFilter(actor.glowRadius.toFloat(), BlurMaskFilter.Blur.NORMAL)
                clearShadowLayer()
            }
            canvas.drawText(text, x, baselineY, gp)
        }
        canvas.drawText(text, x, baselineY, paint)
    }

    private fun alignedLeft(anchor: AnchorKind, width: Float): Float = when (anchor) {
        AnchorKind.LEFT, AnchorKind.TOP_LEFT -> 0f
        AnchorKind.RIGHT -> -width
        AnchorKind.CENTER -> -width * 0.5f
    }
}
