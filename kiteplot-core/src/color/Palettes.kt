/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.color

/** A type of color vision deficiency for [Cvd.simulate]. */
public enum class CvdType { Protan, Deutan, Tritan }

/** Simulates color vision deficiency, to check that palettes stay readable for everyone. */
public object Cvd {
    // Machado, Oliveira and Fernandes 2009, severity 1.0. Applied in linear sRGB.
    private val MATRICES: Map<CvdType, DoubleArray> = mapOf(
        CvdType.Protan to doubleArrayOf(0.152286, 1.052583, -0.204868, 0.114503, 0.786281, 0.099216, -0.003882, -0.048116, 1.051998),
        CvdType.Deutan to doubleArrayOf(0.367322, 0.860646, -0.227968, 0.280085, 0.672501, 0.047413, -0.011820, 0.042940, 0.968881),
        CvdType.Tritan to doubleArrayOf(1.255528, -0.076749, -0.178779, -0.078411, 0.930809, 0.147602, 0.004733, 0.691367, 0.303900),
    )

    /** [color] as a person with full [type] deficiency sees it. */
    public fun simulate(color: PlotColor, type: CvdType): PlotColor {
        val m = MATRICES.getValue(type)
        val r = PlotColor.toLinear(color.red / 255.0)
        val g = PlotColor.toLinear(color.green / 255.0)
        val b = PlotColor.toLinear(color.blue / 255.0)
        fun ch(i: Int): Int {
            val v = (m[i * 3] * r + m[i * 3 + 1] * g + m[i * 3 + 2] * b).coerceIn(0.0, 1.0)
            return kotlin.math.round(PlotColor.fromLinear(v) * 255.0).toInt()
        }
        return PlotColor.of(ch(0), ch(1), ch(2), color.alpha)
    }

    /**
     * The smallest OKLab distance between any two of [colors], with normal vision and under each [CvdType].
     * A larger value means the colors stay apart for more readers.
     */
    public fun minDistance(colors: List<PlotColor>): Double {
        val views = listOf(colors.map { it.toOklab() }) + CvdType.entries.map { t -> colors.map { simulate(it, t).toOklab() } }
        var best = Double.POSITIVE_INFINITY
        for (view in views) {
            for (i in view.indices) for (j in 0 until i) best = minOf(best, view[i].distance(view[j]))
        }
        return best
    }
}

/** A list of colors for categories, assigned by key. */
public class Palette(public val name: String, public val colors: List<PlotColor>) {
    override fun equals(other: Any?): Boolean = other is Palette && other.name == name && other.colors == colors
    override fun hashCode(): Int = name.hashCode() * 31 + colors.hashCode()

    init {
        require(colors.isNotEmpty()) { "a palette needs at least one color" }
    }

    /** The color at [index]. Past the end, the list starts again. */
    public operator fun get(index: Int): PlotColor = colors[((index % colors.size) + colors.size) % colors.size]

    override fun toString(): String = "Palette($name, ${colors.size} colors)"

    public companion object {
        /**
         * The default palette for a light background. Its colors stay at least 0.097 apart in OKLab with normal
         * vision and under simulated protan, deutan and tritan vision. Each has a contrast of 3 to 1 or more
         * against white. `tools/design_kite10.py` makes it.
         */
        public val Kite10: Palette = of(
            "Kite10", 0x2C29E2, 0xEB6C0E, 0x8A0700, 0xA088CB, 0x7B5088, 0x5B2C82, 0xBA480D, 0x39A678, 0x7668C6, 0x17524C,
        )

        /** The default palette for a dark background, with the same checks against `#121212`. */
        public val Kite10Dark: Palette = of(
            "Kite10Dark", 0x3A49FC, 0xEEFC38, 0xD41101, 0x5DCAC6, 0xCF9D22, 0x904E8B, 0x6EF7F2, 0xA588F7, 0x3FA38A, 0xB1DE8B,
        )

        /** Okabe and Ito (2008): eight colors that people with CVD can tell apart. */
        public val OkabeIto: Palette = of("OkabeIto", 0xE69F00, 0x56B4E9, 0x009E73, 0xF0E442, 0x0072B2, 0xD55E00, 0xCC79A7, 0x000000)

        /** Paul Tol's bright set. */
        public val TolBright: Palette = of("TolBright", 0x4477AA, 0xEE6677, 0x228833, 0xCCBB44, 0x66CCEE, 0xAA3377, 0xBBBBBB)

        /** Paul Tol's muted set. */
        public val TolMuted: Palette = of("TolMuted", 0xCC6677, 0x332288, 0xDDCC77, 0x117733, 0x88CCEE, 0x882255, 0x44AA99, 0x999933, 0xAA4499)

        /** Paul Tol's high-contrast set. */
        public val TolHighContrast: Palette = of("TolHighContrast", 0x004488, 0xDDAA33, 0xBB5566)

        /** Paul Tol's vibrant set. */
        public val TolVibrant: Palette = of("TolVibrant", 0xEE7733, 0x0077BB, 0x33BBEE, 0xEE3377, 0xCC3311, 0x009988, 0xBBBBBB)

        /** ColorBrewer Set2. */
        public val Set2: Palette = of("Set2", 0x66C2A5, 0xFC8D62, 0x8DA0CB, 0xE78AC3, 0xA6D854, 0xFFD92F, 0xE5C494, 0xB3B3B3)

        /** ColorBrewer Dark2. */
        public val Dark2: Palette = of("Dark2", 0x1B9E77, 0xD95F02, 0x7570B3, 0xE7298A, 0x66A61E, 0xE6AB02, 0xA6761D, 0x666666)

        /** The palettes of this file by name. */
        internal val named: Map<String, Palette> by lazy { listOf(Kite10, Kite10Dark, OkabeIto, TolBright, TolMuted, TolHighContrast, TolVibrant, Set2, Dark2).associateBy { it.name } }

        private fun of(name: String, vararg rgb: Int): Palette = Palette(name, rgb.map { PlotColor.rgb(it) })
    }
}

/**
 * Gives each category key a color from [palette] and keeps it.
 *
 * A key keeps its color when other keys are hidden or filtered out, because the color comes from the position of
 * the key in [allKeys], not from the keys that are visible. A color in [fixed] wins over the one of the palette.
 */
public class KeyedColors(public val palette: Palette, allKeys: List<Any>, private val fixed: Map<out Any, PlotColor> = emptyMap()) {
    private val index: Map<Any, Int> = allKeys.distinct().withIndex().associate { it.value to it.index }

    /** The color of [key], or null when the key is unknown. */
    public fun colorOf(key: Any): PlotColor? = index[key]?.let { fixed[key] ?: palette[it] }
}

