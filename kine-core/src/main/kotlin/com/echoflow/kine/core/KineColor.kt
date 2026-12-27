package com.echoflow.kine.core

import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Perceptual OKLab color utilities for KINE.
 *
 * Mixing colors in sRGB produces muddy gray midpoints (e.g. cyan -> orange).
 * KINE mixes every color animation in OKLab so hues stay luminous and cinematic.
 */
@JvmInline
value class KineColor(val argb: Int) {
    val alpha: Float get() = ((argb ushr 24) and 0xFF) / 255f
    val red: Float get() = ((argb ushr 16) and 0xFF) / 255f
    val green: Float get() = ((argb ushr 8) and 0xFF) / 255f
    val blue: Float get() = (argb and 0xFF) / 255f

    fun withAlpha(a: Float): KineColor {
        val ia = (a.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
        return KineColor((ia shl 24) or (argb and 0x00FFFFFF))
    }

    fun multiplyAlpha(factor: Float): KineColor = withAlpha(alpha * factor.coerceIn(0f, 1f))

    data class Oklab(val l: Double, val a: Double, val b: Double, val alpha: Double)

    fun toOklab(): Oklab {
        val lr = srgbToLinear(red.toDouble())
        val lg = srgbToLinear(green.toDouble())
        val lb = srgbToLinear(blue.toDouble())
        val l = cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)
        val m = cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)
        val s = cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)
        return Oklab(
            l = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            b = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
            alpha = alpha.toDouble(),
        )
    }

    fun toHex(): String {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val a = (argb ushr 24) and 0xFF
        return if (a == 0xFF) {
            "#%02X%02X%02X".format(r, g, b)
        } else {
            "#%02X%02X%02X%02X".format(r, g, b, a)
        }
    }

    companion object {
        val TRANSPARENT = KineColor(0x00000000)
        val WHITE = KineColor(0xFFFFFFFF.toInt())
        val BLACK = KineColor(0xFF000000.toInt())
        val INK_GROUND = KineColor(0xFF09090F.toInt())

        fun rgba(r: Float, g: Float, b: Float, a: Float = 1f): KineColor {
            val ir = (r.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
            val ig = (g.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
            val ib = (b.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
            val ia = (a.coerceIn(0f, 1f) * 255f).roundToInt() and 0xFF
            return KineColor((ia shl 24) or (ir shl 16) or (ig shl 8) or ib)
        }

        fun fromOklab(lab: Oklab): KineColor {
            val l_ = lab.l + 0.3963377774 * lab.a + 0.2158037573 * lab.b
            val m_ = lab.l - 0.1055613458 * lab.a - 0.0638541728 * lab.b
            val s_ = lab.l - 0.0894841775 * lab.a - 1.2914855480 * lab.b
            val l = l_ * l_ * l_
            val m = m_ * m_ * m_
            val s = s_ * s_ * s_
            val r = linearToSrgb(+4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s)
            val g = linearToSrgb(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s)
            val b = linearToSrgb(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)
            return rgba(r.toFloat(), g.toFloat(), b.toFloat(), lab.alpha.toFloat())
        }

        /** Perceptual OKLab interpolation between [a] and [b] at factor [t] in `[0, 1]`. */
        fun mix(a: KineColor, b: KineColor, t: Double): KineColor {
            val p = t.coerceIn(0.0, 1.0)
            if (p <= 0.0) return a
            if (p >= 1.0) return b
            val oa = a.toOklab()
            val ob = b.toOklab()
            return fromOklab(
                Oklab(
                    l = oa.l + (ob.l - oa.l) * p,
                    a = oa.a + (ob.a - oa.a) * p,
                    b = oa.b + (ob.b - oa.b) * p,
                    alpha = oa.alpha + (ob.alpha - oa.alpha) * p,
                )
            )
        }

        /**
         * Parse CSS-style hex strings: `#RGB`, `#RGBA`, `#RRGGBB`, `#RRGGBBAA`,
         * or named studio tokens (`white`, `black`, `transparent`, `coral`, `lime`, `cyan`, `amber`, `violet`).
         */
        fun parse(raw: String): KineColor? {
            val s = raw.trim()
            if (s.startsWith("#")) {
                val hex = s.substring(1)
                return when (hex.length) {
                    3 -> {
                        val r = hex.substring(0, 1).repeat(2).toIntOrNull(16) ?: return null
                        val g = hex.substring(1, 2).repeat(2).toIntOrNull(16) ?: return null
                        val b = hex.substring(2, 3).repeat(2).toIntOrNull(16) ?: return null
                        KineColor((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
                    }
                    4 -> {
                        val r = hex.substring(0, 1).repeat(2).toIntOrNull(16) ?: return null
                        val g = hex.substring(1, 2).repeat(2).toIntOrNull(16) ?: return null
                        val b = hex.substring(2, 3).repeat(2).toIntOrNull(16) ?: return null
                        val a = hex.substring(3, 4).repeat(2).toIntOrNull(16) ?: return null
                        KineColor((a shl 24) or (r shl 16) or (g shl 8) or b)
                    }
                    6 -> {
                        val rgb = hex.toIntOrNull(16) ?: return null
                        KineColor((0xFF shl 24) or rgb)
                    }
                    8 -> {
                        // CSS #RRGGBBAA
                        val r = hex.substring(0, 2).toIntOrNull(16) ?: return null
                        val g = hex.substring(2, 4).toIntOrNull(16) ?: return null
                        val b = hex.substring(4, 6).toIntOrNull(16) ?: return null
                        val a = hex.substring(6, 8).toIntOrNull(16) ?: return null
                        KineColor((a shl 24) or (r shl 16) or (g shl 8) or b)
                    }
                    else -> null
                }
            }
            return when (s.lowercase()) {
                "transparent", "none", "clear" -> TRANSPARENT
                "white", "paper" -> KineColor(0xFFF5F2EB.toInt())
                "black", "ink" -> KineColor(0xFF0A0A10.toInt())
                "coral", "flame", "red" -> KineColor(0xFFFF4D2E.toInt())
                "lime", "volt" -> KineColor(0xFFC8FF3D.toInt())
                "cyan", "ice" -> KineColor(0xFF38BDF8.toInt())
                "amber", "gold" -> KineColor(0xFFFBBF24.toInt())
                "violet", "indigo" -> KineColor(0xFFA78BFA.toInt())
                "emerald", "mint" -> KineColor(0xFF34D399.toInt())
                "rose", "magenta" -> KineColor(0xFFFB7185.toInt())
                "slate", "muted" -> KineColor(0xFF94A3B8.toInt())
                else -> null
            }
        }

        private fun srgbToLinear(c: Double): Double =
            if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

        private fun linearToSrgb(c: Double): Double {
            val v = c.coerceIn(0.0, 1.0)
            return if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1.0 / 2.4) - 0.055
        }
    }
}
