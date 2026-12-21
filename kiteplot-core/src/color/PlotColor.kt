/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.color

import kotlin.jvm.JvmInline
import kotlin.math.cbrt
import kotlin.math.roundToInt
import kotlin.math.pow

/**
 * An sRGB color with alpha, packed as `0xAARRGGBB`.
 *
 * The core of KitePlot has its own color type, so it runs with no Compose dependency. The Compose module
 * converts it to and from Compose `Color`.
 */
@JvmInline
public value class PlotColor(public val argb: Int) {
    /** Alpha from 0 to 255. */
    public val alpha: Int get() = (argb ushr 24) and 0xFF
    /** Red from 0 to 255. */
    public val red: Int get() = (argb ushr 16) and 0xFF
    /** Green from 0 to 255. */
    public val green: Int get() = (argb ushr 8) and 0xFF
    /** Blue from 0 to 255. */
    public val blue: Int get() = argb and 0xFF

    /** The same color with [alpha] from 0 to 1. */
    public fun withAlpha(alpha: Float): PlotColor =
        PlotColor((argb and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).roundToInt() shl 24))

    /** The color in OKLab. Alpha is not part of it. */
    public fun toOklab(): Oklab {
        val r = toLinear(red / 255.0)
        val g = toLinear(green / 255.0)
        val b = toLinear(blue / 255.0)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return Oklab(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    /** `#RRGGBB`, or `#AARRGGBB` when the color is not opaque. */
    public fun toHex(): String {
        val rgb = (argb and 0xFFFFFF).toString(16).padStart(6, '0')
        return if (alpha == 255) "#$rgb" else "#" + alpha.toString(16).padStart(2, '0') + rgb
    }

    override fun toString(): String = "PlotColor(${toHex()})"

    public companion object {
        /** An opaque color from `0xRRGGBB`. */
        public fun rgb(rgb: Int): PlotColor = PlotColor(rgb or (0xFF shl 24))

        /** A color from channels from 0 to 255. */
        public fun of(red: Int, green: Int, blue: Int, alpha: Int = 255): PlotColor =
            PlotColor((alpha.coerceIn(0, 255) shl 24) or (red.coerceIn(0, 255) shl 16) or (green.coerceIn(0, 255) shl 8) or blue.coerceIn(0, 255))

        /** A color from `#RGB`, `#RRGGBB` or `#AARRGGBB`. */
        public fun hex(text: String): PlotColor {
            val h = text.removePrefix("#")
            return when (h.length) {
                3 -> rgb(h.map { "$it$it" }.joinToString("").toInt(16))
                6 -> rgb(h.toInt(16))
                8 -> PlotColor(h.toLong(16).toInt())
                else -> throw IllegalArgumentException("'$text' is not #RGB, #RRGGBB or #AARRGGBB")
            }
        }

        public val Black: PlotColor = rgb(0x000000)
        public val White: PlotColor = rgb(0xFFFFFF)
        public val Transparent: PlotColor = PlotColor(0)

        internal fun toLinear(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        internal fun fromLinear(c: Double): Double = if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1 / 2.4) - 0.055
    }
}

/** A color in OKLab (Ottosson 2020): perceived lightness [l] from 0 to 1 and two opponent axes [a] and [b]. */
public class Oklab(public val l: Double, public val a: Double, public val b: Double) {
    /** The nearest sRGB color, with channels clipped to the gamut. */
    public fun toColor(alpha: Int = 255): PlotColor {
        val (r, g, bl) = toLinearRgb()
        fun ch(v: Double) = (PlotColor.fromLinear(v.coerceIn(0.0, 1.0)) * 255.0).roundToInt()
        return PlotColor.of(ch(r), ch(g), ch(bl), alpha)
    }

    /** The same color in polar form. */
    public fun toOklch(): Oklch {
        val c = kotlin.math.sqrt(a * a + b * b)
        var h = kotlin.math.atan2(b, a) * 180.0 / kotlin.math.PI
        if (h < 0) h += 360.0
        return Oklch(l, c, h)
    }

    /** The Euclidean distance to [other], the usual color difference in OKLab. */
    public fun distance(other: Oklab): Double {
        val dl = l - other.l
        val da = a - other.a
        val db = b - other.b
        return kotlin.math.sqrt(dl * dl + da * da + db * db)
    }

    /** The color at [t] from 0 to 1 on the straight line to [other]. */
    public fun lerp(other: Oklab, t: Double): Oklab =
        Oklab(l + (other.l - l) * t, a + (other.a - a) * t, b + (other.b - b) * t)

    internal fun toLinearRgb(): Triple<Double, Double, Double> {
        val l1 = l + 0.3963377774 * a + 0.2158037573 * b
        val m1 = l - 0.1055613458 * a - 0.0638541728 * b
        val s1 = l - 0.0894841775 * a - 1.2914855480 * b
        val ll = l1 * l1 * l1
        val mm = m1 * m1 * m1
        val ss = s1 * s1 * s1
        return Triple(
            4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss,
            -1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss,
            -0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss,
        )
    }

    override fun toString(): String = "Oklab($l, $a, $b)"
}

/** OKLab in polar form: lightness [l], chroma [c] and hue [h] in degrees. */
public class Oklch(public val l: Double, public val c: Double, public val h: Double) {
    /** The same color in OKLab. */
    public fun toOklab(): Oklab {
        val r = h * kotlin.math.PI / 180.0
        return Oklab(l, c * kotlin.math.cos(r), c * kotlin.math.sin(r))
    }

    /** The nearest sRGB color. */
    public fun toColor(alpha: Int = 255): PlotColor = toOklab().toColor(alpha)

    override fun toString(): String = "Oklch($l, $c, $h)"
}
