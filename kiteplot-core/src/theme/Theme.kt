/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.theme

import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Oklab
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.scene.FontWeight
import io.github.yuroyami.kiteplot.scene.MarkerShape
import io.github.yuroyami.kiteplot.scene.TextStyle
import kotlin.math.pow

/** The style of a line element, such as an axis line, a tick or a grid line. A [width] of 0 hides it. */
public class LineElement(public val color: PlotColor, public val width: Float, public val dash: FloatArray? = null) {
    public val visible: Boolean get() = width > 0f && color.alpha > 0

    public fun copy(color: PlotColor = this.color, width: Float = this.width, dash: FloatArray? = this.dash): LineElement =
        LineElement(color, width, dash)

    override fun equals(other: Any?): Boolean = other is LineElement && other.color == color && other.width == width &&
        (other.dash?.contentEquals(dash) ?: (dash == null))

    override fun hashCode(): Int = color.hashCode() * 31 + width.hashCode()

    public companion object {
        public val None: LineElement = LineElement(PlotColor.Transparent, 0f)
    }
}

/**
 * The text styles of a theme, by role. Sizes are in scene units: dp on screen. A print backend reads them as pt.
 */
public class Typography(
    public val title: TextStyle,
    public val subtitle: TextStyle,
    public val caption: TextStyle,
    public val axisTitle: TextStyle,
    public val tickLabel: TextStyle,
    public val legend: TextStyle,
    public val dataLabel: TextStyle,
    public val annotation: TextStyle,
    public val tooltip: TextStyle,
) {
    internal fun all(): List<Pair<String, TextStyle>> = listOf(
        "title" to title, "subtitle" to subtitle, "caption" to caption, "axisTitle" to axisTitle,
        "tickLabel" to tickLabel, "legend" to legend, "dataLabel" to dataLabel, "annotation" to annotation,
        "tooltip" to tooltip,
    )

    override fun equals(other: Any?): Boolean = other is Typography && other.all() == all()
    override fun hashCode(): Int = all().hashCode()

    public companion object {
        /** The default typography in [ink], with tick labels at 11. */
        public fun of(ink: PlotColor, mutedInk: PlotColor, scale: Float = 1f): Typography = Typography(
            title = TextStyle(16f * scale, ink, FontWeight.Medium),
            subtitle = TextStyle(13f * scale, mutedInk),
            caption = TextStyle(11f * scale, mutedInk),
            axisTitle = TextStyle(12f * scale, mutedInk),
            tickLabel = TextStyle(11f * scale, mutedInk, tabularFigures = true),
            legend = TextStyle(12f * scale, ink),
            dataLabel = TextStyle(11f * scale, ink),
            annotation = TextStyle(11f * scale, ink),
            tooltip = TextStyle(12f * scale, ink),
        )
    }
}

/**
 * How a plot looks: colors, lines, text and spacing. A theme is an immutable value. Change a theme with [copy].
 *
 * The bundled themes are [KiteLight], [KiteDark], [Minimal] and [Presentation]. [ThemeValidator] checks that a
 * theme keeps text and marks readable.
 */
public class Theme(
    public val name: String,
    public val background: PlotColor,
    /** The fill of the plot area, drawn over [background]. */
    public val panelBackground: PlotColor,
    public val typography: Typography,
    public val axisLine: LineElement,
    public val tick: LineElement,
    /** The length of a major tick. Minor ticks, which only uneven axes such as a log axis draw, are half as long. */
    public val tickLength: Float,
    public val gridMajor: LineElement,
    public val gridMinor: LineElement,
    /** The colors of categories and series. */
    public val palette: Palette,
    /** The colormap of continuous color scales. */
    public val colormap: Colormap,
    public val shapes: List<MarkerShape>,
    public val lineWidth: Float,
    public val pointSize: Float,
    /** The space around the plot, between blocks and inside the legend. */
    public val spacing: Float,
    public val isDark: Boolean,
    /** The color of a plot with one series, such as the primary color of an app. Null uses the first palette color. */
    public val accent: PlotColor? = null,
    /** False leaves out the tick labels and the axis titles that KitePlot would pick. A title that a plot sets still shows. */
    public val axisLabels: Boolean = true,
    /** How much of its opacity a mark outside of the selection keeps, from 0 to 1. */
    public val unselectedAlpha: Float = 0.25f,
) {
    public fun copy(
        name: String = this.name,
        background: PlotColor = this.background,
        panelBackground: PlotColor = this.panelBackground,
        typography: Typography = this.typography,
        axisLine: LineElement = this.axisLine,
        tick: LineElement = this.tick,
        tickLength: Float = this.tickLength,
        gridMajor: LineElement = this.gridMajor,
        gridMinor: LineElement = this.gridMinor,
        palette: Palette = this.palette,
        colormap: Colormap = this.colormap,
        shapes: List<MarkerShape> = this.shapes,
        lineWidth: Float = this.lineWidth,
        pointSize: Float = this.pointSize,
        spacing: Float = this.spacing,
        isDark: Boolean = this.isDark,
        accent: PlotColor? = this.accent,
        axisLabels: Boolean = this.axisLabels,
        unselectedAlpha: Float = this.unselectedAlpha,
    ): Theme = Theme(
        name, background, panelBackground, typography, axisLine, tick, tickLength, gridMajor, gridMinor, palette,
        colormap, shapes, lineWidth, pointSize, spacing, isDark, accent, axisLabels, unselectedAlpha,
    )

    private fun parts(): List<Any?> = listOf(
        name, background, panelBackground, typography, axisLine, tick, tickLength, gridMajor, gridMinor, palette,
        colormap, shapes, lineWidth, pointSize, spacing, isDark, accent, axisLabels, unselectedAlpha,
    )

    override fun equals(other: Any?): Boolean = this === other || (other is Theme && other.parts() == parts())
    override fun hashCode(): Int = name.hashCode() * 31 + background.hashCode()
    override fun toString(): String = "Theme($name)"

    public companion object {
        private val lightInk = PlotColor.rgb(0x1F2328)
        private val lightMuted = PlotColor.rgb(0x57606A)
        private val darkInk = PlotColor.rgb(0xE6EDF3)
        private val darkMuted = PlotColor.rgb(0xA0A9B4)

        /** The default theme on a light background. */
        public val KiteLight: Theme = Theme(
            name = "KiteLight",
            background = PlotColor.White,
            panelBackground = PlotColor.Transparent,
            typography = Typography.of(lightInk, lightMuted),
            axisLine = LineElement(PlotColor.rgb(0x8C959F), 1f),
            tick = LineElement(PlotColor.rgb(0x8C959F), 1f),
            tickLength = 4f,
            gridMajor = LineElement(PlotColor.rgb(0xE6E8EB), 1f),
            gridMinor = LineElement.None,
            palette = Palette.Kite10,
            colormap = Colormap.Viridis,
            shapes = MarkerShape.Cycle,
            lineWidth = 2f,
            pointSize = 7f,
            spacing = 8f,
            isDark = false,
        )

        /** The default theme on a dark background. */
        public val KiteDark: Theme = KiteLight.copy(
            name = "KiteDark",
            background = PlotColor.rgb(0x121212),
            typography = Typography.of(darkInk, darkMuted),
            axisLine = LineElement(PlotColor.rgb(0x6E7681), 1f),
            tick = LineElement(PlotColor.rgb(0x6E7681), 1f),
            gridMajor = LineElement(PlotColor.rgb(0x2A2E33), 1f),
            palette = Palette.Kite10Dark,
            isDark = true,
        )

        /** No axes, grid or labels, for sparklines and small inline charts. */
        public val Minimal: Theme = KiteLight.copy(
            name = "Minimal",
            axisLine = LineElement.None,
            tick = LineElement.None,
            tickLength = 0f,
            gridMajor = LineElement.None,
            spacing = 2f,
            lineWidth = 1.5f,
            pointSize = 4f,
            axisLabels = false,
        )

        /** Larger text and thicker lines, for slides. */
        public val Presentation: Theme = KiteLight.copy(
            name = "Presentation",
            typography = Typography.of(lightInk, lightMuted, scale = 1.5f),
            lineWidth = 3f,
            pointSize = 10f,
            spacing = 12f,
        )

        /** [KiteDark] when [dark], else [KiteLight]. */
        public fun default(dark: Boolean): Theme = if (dark) KiteDark else KiteLight
    }
}

/** The result of [ThemeValidator.validate]: one line per problem, empty when the theme passes. */
public class ThemeReport(public val problems: List<String>) {
    public val passes: Boolean get() = problems.isEmpty()
    override fun toString(): String = if (passes) "ThemeReport(passes)" else "ThemeReport(${problems.joinToString("; ")})"
}

/**
 * Checks that a theme stays readable, by the contrast rules of WCAG 2.x: text needs at least 4.5 to 1
 * (1.4.3) and marks at least 3 to 1 (1.4.11) against the background.
 */
public object ThemeValidator {
    public const val TEXT_CONTRAST: Double = 4.5
    public const val MARK_CONTRAST: Double = 3.0

    /** Checks the text of [theme] and the first [seriesCount] palette colors. */
    public fun validate(theme: Theme, seriesCount: Int = theme.palette.colors.size): ThemeReport {
        val bg = theme.background
        val problems = ArrayList<String>()
        for ((role, style) in theme.typography.all()) {
            val c = contrast(style.color, bg)
            if (c < TEXT_CONTRAST) problems += "text '$role' has contrast ${fmt(c)} against the background, below 4.5"
        }
        for (i in 0 until seriesCount) {
            val color = theme.palette[i]
            val c = contrast(color, bg)
            if (c < MARK_CONTRAST) problems += "series color $i ${color.toHex()} has contrast ${fmt(c)}, below 3"
        }
        return ThemeReport(problems)
    }

    /**
     * [palette] with each color that has less than [minimum] contrast against [background] moved in OKLab
     * lightness until it has enough: darker on a light background, lighter on a dark one. Hue and chroma stay.
     * Colors that pass are not changed.
     */
    public fun withContrast(palette: Palette, background: PlotColor, minimum: Double = MARK_CONTRAST): Palette {
        val lighten = luminance(background) < 0.18
        val colors = palette.colors.map { c ->
            if (contrast(c, background) >= minimum) return@map c
            val lab = c.toOklab()
            var l = lab.l
            var out = c
            while (contrast(out, background) < minimum && l in 0.0..1.0) {
                l += if (lighten) 0.005 else -0.005
                out = Oklab(l.coerceIn(0.0, 1.0), lab.a, lab.b).toColor(c.alpha)
            }
            out
        }
        return if (colors == palette.colors) palette else Palette(palette.name, colors)
    }

    /** The WCAG contrast ratio of two opaque colors, from 1 to 21. */
    public fun contrast(a: PlotColor, b: PlotColor): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /** Black or white, whichever reads better on [fill]. For a label inside a bar or a cell. */
    public fun inkOn(fill: PlotColor): PlotColor =
        if (contrast(PlotColor.Black, fill) >= contrast(PlotColor.White, fill)) PlotColor.Black else PlotColor.White

    private fun luminance(c: PlotColor): Double {
        fun lin(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun fmt(v: Double): String = (kotlin.math.round(v * 100) / 100).toString()
}
