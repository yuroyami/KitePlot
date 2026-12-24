/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.theme.Theme
import kotlinx.datetime.TimeZone

/** Which panels of a figure share a position scale. */
public enum class Share {
    /** Each panel has its own scale. */
    None,

    /** The panels of one row share the scale. */
    Row,

    /** The panels of one column share the scale. */
    Column,

    /** Every panel shares the scale. */
    All,
}

/** Where the legend of a figure is. */
public enum class FigureLegend {
    /** One legend for all panels. A category and a named series have the same color in every panel. */
    Shared,

    /**
     * Each panel has its own legend, at the place that its spec asks for, and its own colors. It fits panels that show different
     * things. An inset has no legend.
     */
    PerPanel,
}

/** Which scales of a facet figure follow the data of each panel. */
public enum class FacetScales {
    /** Every panel shows the same x and y range. */
    Fixed,

    /** Each panel has its own x range. */
    FreeX,

    /** Each panel has its own y range. */
    FreeY,

    /** Each panel has its own x and y range. */
    Free,
}

/**
 * One plot of a figure, in the cells from [row] and [column] over [rowSpan] rows and [columnSpan] columns. An
 * inset has no cell: it sits at [insetBox], as shares from 0 to 1 of the grid area.
 */
public class FigurePanel internal constructor(
    public val spec: PlotSpec,
    public val row: Int,
    public val column: Int,
    public val rowSpan: Int,
    public val columnSpan: Int,
    internal val insetBox: FloatArray? = null,
) {
    public val isInset: Boolean get() = insetBox != null

    override fun equals(other: Any?): Boolean = other is FigurePanel && other.spec == spec && other.row == row && other.column == column &&
        other.rowSpan == rowSpan && other.columnSpan == columnSpan && other.insetBox.contentEquals(insetBox)

    override fun hashCode(): Int = (spec.hashCode() * 31 + row) * 31 + column
}

/**
 * Several plots on one grid, as one immutable value. Panels in a row line up their plot areas, and so do panels
 * in a column. Build one with [figure], [facetWrap] or [facetGrid], then draw it with a renderer or a composable.
 */
public class FigureSpec internal constructor(
    public val title: Label?,
    public val rows: Int,
    public val columns: Int,
    internal val widths: FloatArray,
    internal val heights: FloatArray,
    public val panels: List<FigurePanel>,
    public val shareX: Share,
    public val shareY: Share,
    /** The theme of the title and the gaps, or null to follow the light or dark mode of the host. */
    public val theme: Theme?,
    /** The space between cells, in scene units. */
    public val gap: Float,
    /** True when a selection in one panel covers the same data rows in every panel. */
    public val shareSelection: Boolean = false,
    public val legend: FigureLegend = FigureLegend.Shared,
) {
    /** This figure with [zone] on each time axis that sets no zone of its own. See [PlotSpec.inTimeZone]. */
    public fun inTimeZone(zone: TimeZone): FigureSpec = FigureSpec(
        title, rows, columns, widths, heights,
        panels.map { FigurePanel(it.spec.inTimeZone(zone), it.row, it.column, it.rowSpan, it.columnSpan, it.insetBox) },
        shareX, shareY, theme, gap, shareSelection, legend,
    )

    override fun equals(other: Any?): Boolean = other is FigureSpec && other.title == title && other.rows == rows && other.columns == columns &&
        other.widths.contentEquals(widths) && other.heights.contentEquals(heights) && other.panels == panels && other.shareX == shareX &&
        other.shareY == shareY && other.theme == theme && other.gap == gap && other.shareSelection == shareSelection &&
        other.legend == legend

    override fun hashCode(): Int = (panels.hashCode() * 31 + rows) * 31 + columns
    override fun toString(): String = "FigureSpec(${title ?: "untitled"}, $rows × $columns, ${panels.size} panels)"
}

/** The builder of a [figure]. */
@KitePlotDsl
public class FigureScope internal constructor(private val rows: Int, private val columns: Int) {
    /** The title above the panels: a string, or a [Label] with math. */
    public var title: CharSequence? = null
    public var theme: Theme? = null

    /** Which panels share x. Panels that share x over a column show the x labels only in the bottom row. */
    public var shareX: Share = Share.None

    /** Which panels share y. Panels that share y over a row show the y labels only in the first column. */
    public var shareY: Share = Share.None

    /**
     * True makes a selection in one panel cover the same data rows in every panel. Rows belong together when their layers give them
     * the same `key { }`, or when they have the same number in layers without one. A bar of a histogram stands for all rows in it.
     */
    public var shareSelection: Boolean = false

    /** One legend for the whole figure, or one in each panel. */
    public var legend: FigureLegend = FigureLegend.Shared

    /** The space between cells, in scene units. */
    public var gap: Float = 8f

    private var tag: ((Int) -> String)? = null

    /**
     * Puts a tag such as (a) before the title of each panel, so a text can name it. [text] gives the tag of a panel from its number,
     * which counts from 0 in the order of the calls. An inset gets no tag.
     */
    public fun panelTags(text: (Int) -> String = { "(${letters(it)})" }) {
        tag = text
    }

    // a to z, then aa, ab and so on.
    private fun letters(number: Int): String = (if (number >= 26) letters(number / 26 - 1) else "") + ('a' + number % 26)

    // The spec with its tag before the title, or before the subtitle when it has no title.
    private fun tagged(): List<FigurePanel> {
        val tag = tag ?: return panels.toList()
        var number = 0
        return panels.map { p ->
            if (p.isInset) return@map p
            val name = tag(number++)
            val title = p.spec.title
            val spec = if (title != null) p.spec.copy(title = labelOf(name, " ", title)) else p.spec.copy(subtitle = p.spec.subtitle?.let { labelOf(name, " ", it) } ?: labelOf(name))
            FigurePanel(spec, p.row, p.column, p.rowSpan, p.columnSpan)
        }
    }

    private var widths = FloatArray(columns) { 1f }
    private var heights = FloatArray(rows) { 1f }
    private val panels = ArrayList<FigurePanel>()

    /** The relative widths of the columns. By default all are equal. */
    public fun widths(vararg weights: Float) {
        require(weights.size == columns && weights.all { it > 0f }) { "widths needs $columns positive weights, got ${weights.toList()}" }
        widths = weights.copyOf()
    }

    /** The relative heights of the rows. By default all are equal. */
    public fun heights(vararg weights: Float) {
        require(weights.size == rows && weights.all { it > 0f }) { "heights needs $rows positive weights, got ${weights.toList()}" }
        heights = weights.copyOf()
    }

    /** Puts [spec] in the cells from [row] and [column], counted from 0, over [rowSpan] rows and [columnSpan] columns. */
    public fun panel(spec: PlotSpec, row: Int, column: Int, rowSpan: Int = 1, columnSpan: Int = 1) {
        require(row >= 0 && column >= 0 && rowSpan >= 1 && columnSpan >= 1 && row + rowSpan <= rows && column + columnSpan <= columns) {
            "a panel at row $row, column $column with span $rowSpan × $columnSpan does not fit a $rows × $columns grid"
        }
        panels += FigurePanel(spec, row, column, rowSpan, columnSpan)
    }

    /** Puts a cartesian plot in the cells from [row] and [column]. */
    public fun panel(row: Int, column: Int, rowSpan: Int = 1, columnSpan: Int = 1, block: CartesianScope.() -> Unit) {
        panel(plot(block), row, column, rowSpan, columnSpan)
    }

    /**
     * Puts [spec] over the grid at [left], [top], [right] and [bottom], as shares from 0 to 1 of the grid area.
     * An inset draws after the panels, and it does not share scales.
     */
    public fun inset(spec: PlotSpec, left: Float, top: Float, right: Float, bottom: Float) {
        require(left in 0f..1f && right in 0f..1f && top in 0f..1f && bottom in 0f..1f && left < right && top < bottom) {
            "an inset needs 0 <= left < right <= 1 and 0 <= top < bottom <= 1"
        }
        panels += FigurePanel(spec, -1, -1, 1, 1, floatArrayOf(left, top, right, bottom))
    }

    internal fun build(): FigureSpec = FigureSpec(title?.let { labelOf(it) }, rows, columns, widths, heights, tagged(), shareX, shareY, theme, gap, shareSelection, legend)
}

/** A figure with a grid of [rows] by [columns] cells. */
public fun figure(rows: Int, columns: Int, block: FigureScope.() -> Unit): FigureSpec {
    require(rows >= 1 && columns >= 1) { "a figure needs at least one row and one column, got $rows × $columns" }
    return FigureScope(rows, columns).apply(block).build()
}

/**
 * One panel per level of [by], filled row by row. [block] draws the rows of one level. Each panel gets the
 * level as its subtitle, through [label]. With no [columns], the grid is close to square.
 */
public fun <T> facetWrap(
    data: List<T>,
    by: (T) -> Any?,
    columns: Int? = null,
    scales: FacetScales = FacetScales.Fixed,
    label: (String) -> CharSequence = { it },
    title: CharSequence? = null,
    block: CartesianScope.(List<T>) -> Unit,
): FigureSpec {
    val groups = levelsOf(data, by)
    val n = maxOf(1, groups.size)
    val cols = columns ?: kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
    require(cols >= 1) { "columns must be 1 or more, got $cols" }
    val rows = (n + cols - 1) / cols
    return figure(rows, cols) {
        this.title = title
        shareX = if (scales == FacetScales.Fixed || scales == FacetScales.FreeY) Share.All else Share.None
        shareY = if (scales == FacetScales.Fixed || scales == FacetScales.FreeX) Share.All else Share.None
        for ((i, entry) in groups.entries.withIndex()) {
            panel(plot { subtitle = label(entry.key); block(entry.value) }, i / cols, i % cols)
        }
    }
}

/**
 * One panel per pair of a level of [rows] and a level of [columns]. [block] draws the rows of one pair, which
 * can be empty. The top row names the column levels, and the first column names the row levels.
 */
public fun <T> facetGrid(
    data: List<T>,
    rows: (T) -> Any?,
    columns: (T) -> Any?,
    scales: FacetScales = FacetScales.Fixed,
    label: (String) -> CharSequence = { it },
    title: CharSequence? = null,
    block: CartesianScope.(List<T>) -> Unit,
): FigureSpec {
    val rowLevels = levelsOf(data, rows).keys.toList()
    val colLevels = levelsOf(data, columns).keys.toList()
    return figure(maxOf(1, rowLevels.size), maxOf(1, colLevels.size)) {
        this.title = title
        // As in ggplot2: x is shared in each column and y in each row, unless the scales are free.
        shareX = if (scales == FacetScales.Fixed || scales == FacetScales.FreeY) Share.All else Share.Column
        shareY = if (scales == FacetScales.Fixed || scales == FacetScales.FreeX) Share.All else Share.Row
        for ((r, rl) in rowLevels.withIndex()) for ((c, cl) in colLevels.withIndex()) {
            val cell = data.filter { levelKey(rows(it)) == rl && levelKey(columns(it)) == cl }
            val names = listOfNotNull(if (r == 0) label(cl) else null, if (c == 0) label(rl) else null)
            val name = if (names.size == 2) labelOf(names[0], " · ", names[1]) else names.firstOrNull() ?: ""
            panel(plot { if (name.isNotEmpty()) subtitle = name; block(cell) }, r, c)
        }
    }
}

// The text that names a category level. An enum uses its name, also when it overrides toString.
/** The name of [value] as a category. A number reads the same on every platform: 3.0 is "3". */
@PublishedApi
internal fun levelKey(value: Any?): String = when (value) {
    is Enum<*> -> value.name
    is Float -> levelKey(value.toString().toDouble())
    is Double -> if (value.isFinite()) NumberFormat.plain(Decimal.of(value)) else value.toString()
    else -> value.toString()
}

// The rows of each level, in the order the levels first appear. Enums keep their declaration order.
private fun <T> levelsOf(data: List<T>, by: (T) -> Any?): Map<String, List<T>> {
    val keys = data.map(by)
    val enums = keys.filterIsInstance<Enum<*>>()
    val out = LinkedHashMap<String, MutableList<T>>()
    if (enums.isNotEmpty()) enums.distinct().sortedBy { it.ordinal }.forEach { out[it.name] = ArrayList() }
    for ((i, row) in data.withIndex()) out.getOrPut(levelKey(keys[i])) { ArrayList() } += row
    return out
}
