package com.echoflow.weave.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.echoflow.data.SettingsRepository
import com.echoflow.ui.theme.paletteSchemes
import com.echoflow.weave.compose.motion.MotionBitmapPalette
import com.echoflow.weave.core.widget.WidgetStyle

/**
 * Full non-M3 modern visual token set for EchoFlow home-screen widgets.
 * Supports 5 distinct aesthetics: Frosted Glass, True-Black OLED Bento, Dot Matrix,
 * Swiss Editorial, and Adaptive (Wallpaper / EchoFlow palette).
 */
data class WidgetPalette(
    val style: WidgetStyle,
    val dark: Boolean,
    val shellBg: Int,
    val shellBgBottom: Int,
    val shellBorder: Int,
    val tileBg: Int,
    val tileBorder: Int,
    val pillBg: Int,
    val pillFg: Int,
    val accent: Int,
    val accentSoft: Int,
    val secondary: Int,
    val positive: Int,
    val negative: Int,
    val warning: Int,
    val textPrimary: Int,
    val textMuted: Int,
    val cornerDp: Float,
    val tileCornerDp: Float,
    val useDotMatrix: Boolean = false,
    val useUppercaseHeaders: Boolean = false,
) {
    fun toneColor(tone: String?): Int = when (tone) {
        "primary" -> accent
        "secondary" -> secondary
        "positive", "success" -> positive
        "negative", "error" -> negative
        "warning" -> warning
        "muted", "neutral" -> textMuted
        else -> accent
    }

    fun toMotionBitmapPalette(): MotionBitmapPalette = MotionBitmapPalette(
        background = 0x00000000,
        surface = tileBg,
        primary = accent,
        secondary = secondary,
        tertiary = positive,
        positive = positive,
        negative = negative,
        warning = warning,
        onSurface = textPrimary,
        muted = textMuted,
        outline = tileBorder,
    )
}

object WidgetStyleTokens {

    fun isDark(context: Context): Boolean {
        val mode = runCatching { SettingsRepository(context.applicationContext).getDarkModeDirect() }.getOrDefault("system")
        return when (mode) {
            "dark" -> true
            "light" -> false
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun resolve(context: Context, style: WidgetStyle, dark: Boolean = isDark(context)): WidgetPalette = when (style) {
        WidgetStyle.GLASS -> if (dark) {
            WidgetPalette(
                style = style,
                dark = true,
                shellBg = 0xC4151822.toInt(),
                shellBgBottom = 0xD80D1018.toInt(),
                shellBorder = 0x4DFFFFFF,
                tileBg = 0x22FFFFFF,
                tileBorder = 0x26FFFFFF,
                pillBg = 0x33FFFFFF,
                pillFg = 0xFFF8FAFC.toInt(),
                accent = 0xFF7DD3FC.toInt(),
                accentSoft = 0x337DD3FC,
                secondary = 0xFFC4B5FD.toInt(),
                positive = 0xFF4ADE80.toInt(),
                negative = 0xFFFB7185.toInt(),
                warning = 0xFFFBBF24.toInt(),
                textPrimary = 0xFFF8FAFC.toInt(),
                textMuted = 0xB8E2E8F0.toInt(),
                cornerDp = 24f,
                tileCornerDp = 16f,
            )
        } else {
            WidgetPalette(
                style = style,
                dark = false,
                shellBg = 0xCCF8FAFC.toInt(),
                shellBgBottom = 0xDDECF1F8.toInt(),
                shellBorder = 0x99FFFFFF.toInt(),
                tileBg = 0x99FFFFFF.toInt(),
                tileBorder = 0x240F172A,
                pillBg = 0xE60F172A.toInt(),
                pillFg = 0xFFFFFFFF.toInt(),
                accent = 0xFF0284C7.toInt(),
                accentSoft = 0x220284C7,
                secondary = 0xFF7C3AED.toInt(),
                positive = 0xFF16A34A.toInt(),
                negative = 0xFFE11D48.toInt(),
                warning = 0xFFD97706.toInt(),
                textPrimary = 0xFF0F172A.toInt(),
                textMuted = 0xFF475569.toInt(),
                cornerDp = 24f,
                tileCornerDp = 16f,
            )
        }

        WidgetStyle.OLED -> WidgetPalette(
            style = style,
            dark = true,
            shellBg = 0xFF000000.toInt(),
            shellBgBottom = 0xFF050507.toInt(),
            shellBorder = 0xFF23252C.toInt(),
            tileBg = 0xFF111217.toInt(),
            tileBorder = 0xFF242730.toInt(),
            pillBg = 0xFF1D2028.toInt(),
            pillFg = 0xFFFFFFFF.toInt(),
            accent = 0xFF34D399.toInt(),
            accentSoft = 0x2934D399,
            secondary = 0xFF38BDF8.toInt(),
            positive = 0xFF4ADE80.toInt(),
            negative = 0xFFF87171.toInt(),
            warning = 0xFFFBBF24.toInt(),
            textPrimary = 0xFFFFFFFF.toInt(),
            textMuted = 0xFF8E93A2.toInt(),
            cornerDp = 22f,
            tileCornerDp = 15f,
        )

        WidgetStyle.DOT -> if (dark) {
            WidgetPalette(
                style = style,
                dark = true,
                shellBg = 0xFF121214.toInt(),
                shellBgBottom = 0xFF0E0E10.toInt(),
                shellBorder = 0xFF2E2E32.toInt(),
                tileBg = 0xFF1B1B1F.toInt(),
                tileBorder = 0xFF303036.toInt(),
                pillBg = 0xFFF4F4F6.toInt(),
                pillFg = 0xFF111113.toInt(),
                accent = 0xFFFF3B30.toInt(),
                accentSoft = 0x2BFF3B30,
                secondary = 0xFFE5E5EA.toInt(),
                positive = 0xFF32D74B.toInt(),
                negative = 0xFFFF453A.toInt(),
                warning = 0xFFFFD60A.toInt(),
                textPrimary = 0xFFF5F5F7.toInt(),
                textMuted = 0xFF8E8E93.toInt(),
                cornerDp = 20f,
                tileCornerDp = 14f,
                useDotMatrix = true,
                useUppercaseHeaders = true,
            )
        } else {
            WidgetPalette(
                style = style,
                dark = false,
                shellBg = 0xFFF2F2F0.toInt(),
                shellBgBottom = 0xFFEAEAE6.toInt(),
                shellBorder = 0xFFD0D0CA.toInt(),
                tileBg = 0xFFFFFFFF.toInt(),
                tileBorder = 0xFFDADAD4.toInt(),
                pillBg = 0xFF111113.toInt(),
                pillFg = 0xFFFFFFFF.toInt(),
                accent = 0xFFE62E25.toInt(),
                accentSoft = 0x22E62E25,
                secondary = 0xFF1C1C1E.toInt(),
                positive = 0xFF16A34A.toInt(),
                negative = 0xFFDC2626.toInt(),
                warning = 0xFFD97706.toInt(),
                textPrimary = 0xFF111113.toInt(),
                textMuted = 0xFF636366.toInt(),
                cornerDp = 20f,
                tileCornerDp = 14f,
                useDotMatrix = true,
                useUppercaseHeaders = true,
            )
        }

        WidgetStyle.EDITORIAL -> if (dark) {
            WidgetPalette(
                style = style,
                dark = true,
                shellBg = 0xFF151412.toInt(),
                shellBgBottom = 0xFF12110F.toInt(),
                shellBorder = 0xFF36332D.toInt(),
                tileBg = 0xFF1F1D19.toInt(),
                tileBorder = 0xFF3A362F.toInt(),
                pillBg = 0xFFF5F0E6.toInt(),
                pillFg = 0xFF151412.toInt(),
                accent = 0xFFE85D3F.toInt(),
                accentSoft = 0x29E85D3F,
                secondary = 0xFFD9A05B.toInt(),
                positive = 0xFF52B788.toInt(),
                negative = 0xFFE76F51.toInt(),
                warning = 0xFFE9C46A.toInt(),
                textPrimary = 0xFFF5F0E6.toInt(),
                textMuted = 0xFFA69F93.toInt(),
                cornerDp = 14f,
                tileCornerDp = 10f,
                useUppercaseHeaders = true,
            )
        } else {
            WidgetPalette(
                style = style,
                dark = false,
                shellBg = 0xFFF7F4EC.toInt(),
                shellBgBottom = 0xFFF1EDE2.toInt(),
                shellBorder = 0xFFD6CFC0.toInt(),
                tileBg = 0xFFFFFDF8.toInt(),
                tileBorder = 0xFFDDD6C8.toInt(),
                pillBg = 0xFF161513.toInt(),
                pillFg = 0xFFF7F4EC.toInt(),
                accent = 0xFFC83E2B.toInt(),
                accentSoft = 0x1EC83E2B,
                secondary = 0xFF254E70.toInt(),
                positive = 0xFF2D6A4F.toInt(),
                negative = 0xFFB91C1C.toInt(),
                warning = 0xFFB45309.toInt(),
                textPrimary = 0xFF161513.toInt(),
                textMuted = 0xFF6B655B.toInt(),
                cornerDp = 14f,
                tileCornerDp = 10f,
                useUppercaseHeaders = true,
            )
        }

        WidgetStyle.ADAPTIVE -> {
            val themeName = runCatching { SettingsRepository(context.applicationContext).getThemeColorDirect() }.getOrDefault("dynamic")
            val (lightScheme, darkScheme) = if (themeName == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
                }.getOrElse { paletteSchemes(themeName) }
            } else {
                paletteSchemes(themeName)
            }
            val s = if (dark) darkScheme else lightScheme
            WidgetPalette(
                style = style,
                dark = dark,
                shellBg = s.surfaceContainerLow.toArgb(),
                shellBgBottom = s.surfaceContainer.toArgb(),
                shellBorder = s.outlineVariant.copy(alpha = 0.55f).toArgb(),
                tileBg = s.surfaceContainerHigh.toArgb(),
                tileBorder = s.outlineVariant.copy(alpha = 0.4f).toArgb(),
                pillBg = s.primary.toArgb(),
                pillFg = s.onPrimary.toArgb(),
                accent = s.primary.toArgb(),
                accentSoft = s.primaryContainer.toArgb(),
                secondary = s.secondary.toArgb(),
                positive = if (dark) 0xFF4ADE80.toInt() else 0xFF16A34A.toInt(),
                negative = s.error.toArgb(),
                warning = if (dark) 0xFFFBBF24.toInt() else 0xFFD97706.toInt(),
                textPrimary = s.onSurface.toArgb(),
                textMuted = s.onSurfaceVariant.toArgb(),
                cornerDp = 22f,
                tileCornerDp = 14f,
            )
        }
    }

    /**
     * Renders a crisp, non-M3 outer widget background (gradient sheen, specular hairline border,
     * and subtle dot-matrix texture for `DOT`) as a lightweight bitmap for Glance RemoteViews.
     */
    fun shellBackdrop(palette: WidgetPalette, wPx: Int, hPx: Int, density: Float): Bitmap {
        val w = wPx.coerceIn(120, 960)
        val h = hPx.coerceIn(120, 960)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val radius = palette.cornerDp * density
        val inset = maxOf(1f, density)
        val rect = RectF(inset, inset, w - inset, h - inset)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                palette.shellBg, palette.shellBgBottom,
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRoundRect(rect, radius, radius, bgPaint)

        // Subtle precision dot-matrix micro-grid for DOT style
        if (palette.useDotMatrix) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (palette.dark) 0x16FFFFFF else 0x14000000
                style = Paint.Style.FILL
            }
            val step = (10f * density).coerceAtLeast(12f)
            var y = step
            while (y < h - step * 0.5f) {
                var x = step
                while (x < w - step * 0.5f) {
                    c.drawCircle(x, y, 1.05f * density, dotPaint)
                    x += step
                }
                y += step
            }
        }

        // Top specular sheen + subtle corner ambient accent glow for Frosted Glass
        if (palette.style == WidgetStyle.GLASS) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.14f, h * 0.12f, maxOf(w, h) * 0.55f,
                    (palette.accent and 0x00FFFFFF) or (if (palette.dark) 0x24000000 else 0x1A000000),
                    0x00000000,
                    Shader.TileMode.CLAMP,
                )
            }
            c.drawRoundRect(rect, radius, radius, glowPaint)

            val glossRect = RectF(inset * 2, inset * 2, w - inset * 2, h * 0.38f)
            val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h * 0.38f,
                    if (palette.dark) 0x22FFFFFF else 0x55FFFFFF,
                    0x00FFFFFF,
                    Shader.TileMode.CLAMP,
                )
            }
            c.drawRoundRect(glossRect, radius, radius, gloss)
        }

        // Crisp Swiss editorial hairline header divider
        if (palette.style == WidgetStyle.EDITORIAL) {
            val ruleY = 34f * density
            if (ruleY < h * 0.4f) {
                val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.tileBorder
                    strokeWidth = maxOf(1f, 0.9f * density)
                }
                c.drawLine(13f * density, ruleY, w - 13f * density, ruleY, rulePaint)
            }
        }

        // Crisp 1dp hairline border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.5f, 1.1f * density)
            color = palette.shellBorder
        }
        c.drawRoundRect(rect, radius, radius, borderPaint)
        return bmp
    }

    fun Int.asComposeColor(): Color = Color(this)
}
