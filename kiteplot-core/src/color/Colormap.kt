/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.color

import kotlin.math.floor

/**
 * Maps a position from 0 to 1 to a color, through a lookup table.
 *
 * A position below 0 gives [under], above 1 gives [over], and NaN gives [bad]. A colorbar shows [under] and
 * [over] as extension triangles.
 */
public class Colormap private constructor(
    public val name: String,
    internal val table: IntArray,
    public val under: PlotColor,
    public val over: PlotColor,
    public val bad: PlotColor,
) {
    /** The number of entries in the lookup table. */
    public val size: Int get() = table.size

    /** The color at [position] from 0 to 1. */
    public fun map(position: Double): PlotColor = when {
        position.isNaN() -> bad
        position < 0.0 -> under
        position > 1.0 -> over
        else -> PlotColor(table[minOf(table.size - 1, floor(position * table.size).toInt())])
    }

    override fun equals(other: Any?): Boolean = this === other || (other is Colormap && other.name == name &&
        other.under == under && other.over == over && other.bad == bad && other.table.contentEquals(table))

    override fun hashCode(): Int = name.hashCode() * 31 + table.size

    /** The same colors in the opposite order. */
    public fun reversed(): Colormap = Colormap("${name}_r", table.reversedArray(), over, under, bad)

    /** The part of this colormap from [from] to [to], stretched to the full range. */
    public fun truncated(from: Double, to: Double): Colormap {
        require(from in 0.0..1.0 && to in 0.0..1.0 && from < to) { "truncate needs 0 <= from < to <= 1, got $from..$to" }
        val n = table.size
        val out = IntArray(n) { i -> map(from + (to - from) * (i + 0.5) / n).argb }
        return Colormap("$name[$from..$to]", out, under, over, bad)
    }

    /** The colormap as [count] flat bands, for a binned color scale. */
    public fun bands(count: Int): Colormap {
        require(count >= 1) { "count must be 1 or more, got $count" }
        val out = IntArray(count) { i -> map((i + 0.5) / count).argb }
        // A map with no colors of its own for the ends keeps the first and the last band there.
        return Colormap(
            "$name/$count", out, if (under.argb == table.first()) PlotColor(out.first()) else under, if (over.argb == table.last()) PlotColor(out.last()) else over, bad,
        )
    }

    /** A copy with other colors for values below the range, above it, and missing. */
    public fun withExtremes(under: PlotColor = this.under, over: PlotColor = this.over, bad: PlotColor = this.bad): Colormap =
        Colormap(name, table, under, over, bad)

    override fun toString(): String = "Colormap($name, $size entries)"

    public companion object {
        /** Perceptually uniform, the default sequential map (van der Walt and Smith, CC0). */
        public val Viridis: Colormap by lazy { fromHex("viridis", ColormapData.viridis) }
        /** Like viridis, tuned to read the same with red-green CVD (Nuñez, Anderton and Renslow). */
        public val Cividis: Colormap by lazy { fromHex("cividis", ColormapData.cividis) }
        public val Magma: Colormap by lazy { fromHex("magma", ColormapData.magma) }
        public val Inferno: Colormap by lazy { fromHex("inferno", ColormapData.inferno) }
        public val Plasma: Colormap by lazy { fromHex("plasma", ColormapData.plasma) }

        /** From dark blue over green to light pink. Even steps for every reader, also with a color vision deficiency (Crameri, MIT). */
        public val Batlow: Colormap by lazy { fromHex("batlow", ColormapData.batlow) }

        /** Cyclic, for angles and phases. */
        public val Twilight: Colormap by lazy { fromHex("twilight", ColormapData.twilight) }

        /**
         * A rainbow map. It is not perceptually uniform: its lightness rises and falls, which shows edges that
         * are not in the data. Use it only when a reader expects it.
         */
        public val Turbo: Colormap by lazy { fromHex("turbo", ColormapData.turbo) }

        // ColorBrewer (Cynthia Brewer, Apache-2.0 style license), sequential.
        public val Blues: Colormap by lazy { fromHex("Blues", ColormapData.blues) }
        public val Greens: Colormap by lazy { fromHex("Greens", ColormapData.greens) }
        public val Greys: Colormap by lazy { fromHex("Greys", ColormapData.greys) }
        public val Reds: Colormap by lazy { fromHex("Reds", ColormapData.reds) }
        public val YlOrRd: Colormap by lazy { fromHex("YlOrRd", ColormapData.ylOrRd) }
        public val YlGnBu: Colormap by lazy { fromHex("YlGnBu", ColormapData.ylGnBu) }

        // ColorBrewer, diverging.
        public val RdBu: Colormap by lazy { fromHex("RdBu", ColormapData.rdBu) }
        public val PuOr: Colormap by lazy { fromHex("PuOr", ColormapData.puOr) }
        public val BrBG: Colormap by lazy { fromHex("BrBG", ColormapData.brBG) }
        public val PiYG: Colormap by lazy { fromHex("PiYG", ColormapData.piYG) }
        public val RdYlBu: Colormap by lazy { fromHex("RdYlBu", ColormapData.rdYlBu) }
        public val Spectral: Colormap by lazy { fromHex("Spectral", ColormapData.spectral) }

        /** Moreland's cool to warm diverging map. */
        public val CoolWarm: Colormap by lazy { fromHex("coolwarm", ColormapData.coolwarm) }

        /** A colormap through [colors], evenly spaced, interpolated in OKLab into [size] entries. */
        public fun of(name: String, colors: List<PlotColor>, size: Int = 256): Colormap {
            require(colors.size >= 2) { "a colormap needs at least 2 colors" }
            require(size >= 2) { "size must be 2 or more, got $size" }
            val lab = colors.map { it.toOklab() }
            val table = IntArray(size) { i ->
                val t = i.toDouble() / (size - 1) * (lab.size - 1)
                val k = minOf(t.toInt(), lab.size - 2)
                lab[k].lerp(lab[k + 1], t - k).toColor().argb
            }
            return Colormap(name, table, PlotColor(table.first()), PlotColor(table.last()), PlotColor.Transparent)
        }

        /** The colormaps of this file by name. */
        internal val named: Map<String, Colormap> by lazy {
            listOf(Viridis, Cividis, Magma, Inferno, Plasma, Batlow, Twilight, Turbo, Blues, Greens, Greys, Reds, YlOrRd, YlGnBu, RdBu, PuOr, BrBG, PiYG, RdYlBu, Spectral, CoolWarm).associateBy { it.name }
        }

        internal fun ofTable(name: String, table: IntArray, under: PlotColor, over: PlotColor, bad: PlotColor): Colormap = Colormap(name, table, under, over, bad)

        private fun fromHex(name: String, hex: String): Colormap {
            val table = IntArray(hex.length / 6) { i -> hex.substring(i * 6, i * 6 + 6).toInt(16) or (0xFF shl 24) }
            return Colormap(name, table, PlotColor(table.first()), PlotColor(table.last()), PlotColor.Transparent)
        }
    }
}
