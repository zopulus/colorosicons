package io.github.zopulus.cosicons.core

import android.graphics.Color
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Perceptual OKLCH color utilities & WCAG contrast calculator for ColorOS 17 Dark & ART+ UXIcons.
 */
object ColorMath {

    data class Oklch(val l: Double, val c: Double, val hRad: Double)

    private val SRGB_TO_LINEAR_LUT = DoubleArray(256) { i -> srgbToLinear(i / 255.0) }

    fun argbToOklch(color: Int): Oklch {
        val r = SRGB_TO_LINEAR_LUT[Color.red(color)]
        val g = SRGB_TO_LINEAR_LUT[Color.green(color)]
        val b = SRGB_TO_LINEAR_LUT[Color.blue(color)]

        val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
        val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
        val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b

        val l_ = cbrt(l)
        val m_ = cbrt(m)
        val s_ = cbrt(s)

        val okL = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
        val okA = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
        val okB = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_

        return Oklch(okL, sqrt(okA * okA + okB * okB), atan2(okB, okA))
    }

    fun oklchToArgb(oklch: Oklch, alpha: Int = 255): Int {
        val okA = oklch.c * cos(oklch.hRad)
        val okB = oklch.c * sin(oklch.hRad)

        val l_ = oklch.l + 0.3963377774 * okA + 0.2158037573 * okB
        val m_ = oklch.l - 0.1055613458 * okA - 0.0638541728 * okB
        val s_ = oklch.l - 0.0894841775 * okA - 1.2914855480 * okB

        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_

        val rLin = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val gLin = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val bLin = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s

        val r = (linearToSrgb(rLin) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        val g = (linearToSrgb(gLin) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        val b = (linearToSrgb(bLin) * 255.0 + 0.5).toInt().coerceIn(0, 255)
        return Color.argb(alpha.coerceIn(0, 255), r, g, b)
    }

    fun harmonizeBrandForDarkBg(brandColor: Int?): Pair<Int, Int> {
        if (brandColor == null) {
            return Color.rgb(242, 245, 250) to Color.rgb(206, 213, 224)
        }
        val src = argbToOklch(brandColor)
        if (src.c < 0.036) {
            return Color.rgb(242, 245, 250) to Color.rgb(206, 213, 224)
        }
        val tunedC = src.c.coerceIn(0.105, 0.185)
        var baseL = src.l.coerceIn(0.71, 0.84)

        var topColor = oklchToArgb(Oklch((baseL + 0.04).coerceAtMost(0.91), tunedC * 0.95, src.hRad))
        var bottomColor = oklchToArgb(Oklch((baseL - 0.035).coerceAtLeast(0.65), tunedC, src.hRad))

        var guard = 0
        while (contrastRatio(bottomColor, 0xFF0F0F0F.toInt()) < 4.8 && guard < 8) {
            baseL = (baseL + 0.03).coerceAtMost(0.90)
            topColor = oklchToArgb(Oklch((baseL + 0.03).coerceAtMost(0.92), tunedC * 0.93, src.hRad))
            bottomColor = oklchToArgb(Oklch(baseL, tunedC * 0.97, src.hRad))
            guard++
        }
        return topColor to bottomColor
    }

    fun harmonizeMultiColorPixel(argb: Int, boostDimChromatic: Boolean): Int {
        val a = Color.alpha(argb)
        if (a == 0) return 0
        val oklch = argbToOklch(argb)
        // Smooth, C1-continuous lightness adaptation:
        // NEVER lift dark brown hair/shadows (e.g. #49 小豆, #47 坚果云) or crush pure white overlap highlights (#30 PayPal)
        // unless the entire icon is dim chromatic without bright highlights (boostDimChromatic == true)!
        val tunedL = if (boostDimChromatic && oklch.c >= 0.055 && oklch.l < 0.50) {
            val t = ((oklch.c - 0.055) / 0.055).coerceIn(0.0, 1.0)
            val lifted = 0.46 + (oklch.l / 0.50) * 0.16
            oklch.l * (1.0 - t) + lifted * t
        } else if (oklch.c >= 0.085 && oklch.l < 0.48 && oklch.hRad in 3.65..5.25) {
            // Gently lift deep navy/royal-blue geometric facets (#50 山姆会员商店 navy diamond, #34 南方航空 blue stabilizer)
            // so they remain clearly distinguishable on #151517 dark plates without affecting warm brown hair/skin!
            val t = ((oklch.c - 0.085) / 0.050).coerceIn(0.0, 1.0)
            val lifted = 0.47 + (oklch.l / 0.48) * 0.11
            oklch.l * (1.0 - t) + lifted * t
        } else if (oklch.c >= 0.135 && oklch.l < 0.55 && (oklch.hRad < 0.58 || oklch.hRad > 5.95)) {
            // Lift saturated deep crimson/ruby brand emblems (#03 中信证券 CITIC red seal!) so they pop crisply on #151517 without affecting low-chroma brown hair!
            val t = ((oklch.c - 0.135) / 0.045).coerceIn(0.0, 1.0)
            val lifted = 0.56 + (oklch.l / 0.55) * 0.10
            oklch.l * (1.0 - t) + lifted * t
        } else {
            oklch.l
        }
        val tunedC = if (oklch.c > 0.22) {
            0.22 + (oklch.c - 0.22) * 0.42
        } else {
            oklch.c
        }
        if (tunedL == oklch.l && tunedC == oklch.c) return argb
        return oklchToArgb(Oklch(tunedL.coerceIn(0.0, 0.995), tunedC, oklch.hRad), a)
    }

    fun relativeLuminance(color: Int): Double {
        val r = SRGB_TO_LINEAR_LUT[Color.red(color)]
        val g = SRGB_TO_LINEAR_LUT[Color.green(color)]
        val b = SRGB_TO_LINEAR_LUT[Color.blue(color)]
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(c1: Int, c2: Int): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun colorDistanceSq(c1: Int, c2: Int): Int {
        val dr = Color.red(c1) - Color.red(c2)
        val dg = Color.green(c1) - Color.green(c2)
        val db = Color.blue(c1) - Color.blue(c2)
        return dr * dr + dg * dg + db * db
    }

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1.0 / 2.4) - 0.055
    }
}
