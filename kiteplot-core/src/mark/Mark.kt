/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.LayerSpec
import io.github.yuroyami.kiteplot.MarkKind
import io.github.yuroyami.kiteplot.MarkerScales
import io.github.yuroyami.kiteplot.PositionSpec
import io.github.yuroyami.kiteplot.StatSpec
import io.github.yuroyami.kiteplot.pipeline.BuiltLayer
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.Rows
import io.github.yuroyami.kiteplot.pipeline.Values
import io.github.yuroyami.kiteplot.theme.Theme

/** The shape of a legend key. */
internal enum class LegendKey { Line, Dot, Block }

/** How a layer moves from its old rows to its new rows. */
internal enum class Morph {
    /** The new rows show at once. */
    None,

    /** The old rows fade out while the new rows fade in. */
    Fade,

    /** Each row moves to its new place. */
    Rows,

    /** Each row moves when both sides have the same rows. Otherwise the two lines fade. */
    Line,
}

/**
 * Everything the pipeline needs to know about one kind of mark: the room it needs on the axes, its shape, its hit
 * test, its text, its legend key and its animation.
 *
 * To add a mark, write one object of this type and name it in [mark].
 */
internal abstract class Mark(
    /** What a summary calls the plot, as in "scatter plot". */
    val title: String,
) {
    open val legendKey: LegendKey get() = LegendKey.Block
    open val morph: Morph get() = Morph.None

    /** True when the shape grows from zero, so the y axis includes zero. */
    open val fromZero: Boolean get() = false

    /** True when the shape fills the panel to its edges, so the axes get no padding. */
    open val fillsPanel: Boolean get() = false

    /** True when the shape is centered on its x and needs room at both ends of a number axis. */
    open val padsX: Boolean get() = false

    /** True when the rows connect in their own order and not in x order. */
    open val inRowOrder: Boolean get() = false

    /** The opacity of a layer that sets none. */
    open val alpha: Float get() = 1f

    /** The dash of a layer that sets none, in the plot and in the legend. Null draws a solid line. */
    open val dash: FloatArray? get() = null

    /** For a reference line or band: the axis that holds its value. Such a layer has no rows. */
    open val ruleAxis: Aes? get() = null

    /** True for a reference line or band. It has no rows, no palette color and no part in a selection. */
    open val isRule: Boolean get() = ruleAxis != null

    /** True when a tooltip for a whole x position lists the rows of this mark. */
    open val inSharedTooltip: Boolean get() = true

    /** True when each row is a mark of its own, which a brush can select. */
    open val hasRows: Boolean get() = true

    /** True when each group is one shape in one color. */
    open val colorsByGroup: Boolean get() = false

    /** True when `dashBy` gives each category a dash. Other marks show the levels of [Aes.Shape] as marker shapes. */
    open val dashesByLevel: Boolean get() = colorsByGroup

    /** True when a summary tells how y moves with x. */
    open val hasTrend: Boolean get() = true

    /** True when a summary tells the last value. */
    open val hasLastValue: Boolean get() = false

    /** How the layer places its groups when the spec leaves it open. */
    open fun defaultPosition(stat: StatSpec): PositionSpec = if (stat is StatSpec.Summary) PositionSpec.Dodge(0.1f) else PositionSpec.Identity

    /** Values that widen the x axis, for a shape that is wider than its x values. */
    open fun extentX(x: Values?): DoubleArray? = null

    /** The range that the shapes cover on a linear x axis, or null when the x values cover it. */
    open fun roomX(layer: BuiltLayer, x: Values): Pair<Double, Double>? = null

    /** The rows with the edges that the shape needs, once the stat has run. */
    open fun withEdges(rows: Rows): Rows = rows

    /** The sizes of the rows for the size [values]. */
    open fun sizes(values: DoubleArray, spec: LayerSpec, theme: Theme, scales: MarkerScales): FloatArray =
        FloatArray(values.size) { scales.sizeOf(values[it], theme) }

    /** Draws the layer of this frame. */
    abstract fun MarkFrame.draw(canvas: MarkCanvas)

    /** Writes the middle of row [i] into the first point of `buf`. False when the row is not drawn. */
    open fun MarkFrame.middle(i: Int): Boolean {
        if (!place(i)) return false
        at(placeU, placeV)
        return true
    }

    /** The row under the scene point ([px], [py]), or the nearest one within [radius]. */
    open fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = tester.nearestRow(this, px, py, radius)

    /** Row [i] in words, for tooltips and screen readers. */
    open fun MarkFrame.text(i: Int): String = sentence(groupText(i), xText(i), yText(i))
}

/** A mark that draws each row as a box, so the pointer is on a row when it is inside its box. */
internal abstract class BoxMark(title: String) : Mark(title) {
    /** Writes the left, top, right and bottom of row [i] into [out]. False when the row is not drawn. */
    abstract fun MarkFrame.box(i: Int, out: FloatArray): Boolean

    override fun MarkFrame.middle(i: Int): Boolean {
        val b = FloatArray(4)
        if (!box(i, b)) return false
        buf[0] = (b[0] + b[2]) / 2
        buf[1] = (b[1] + b[3]) / 2
        return true
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = rowUnder(tester, px, py)

    /** The row whose box holds the point. */
    protected fun MarkFrame.rowUnder(tester: HitTester, px: Float, py: Float): PlotHit? {
        val b = FloatArray(4)
        // The last row that holds the point is the one drawn on top.
        for (i in layer.n - 1 downTo 0) {
            tester.countRow()
            if (box(i, b) && px >= b[0] && px <= b[2] && py >= b[1] && py <= b[3]) {
                return PlotHit(layer.markKey(i), i, (b[0] + b[2]) / 2, b[1], 0f, describe(i))
            }
        }
        return null
    }
}

/** The mark that draws layers of this kind. */
internal val MarkKind.mark: Mark
    get() = when (this) {
        MarkKind.Point -> PointMark
        MarkKind.Line -> LineMark
        MarkKind.Function -> FunctionMark
        MarkKind.Area -> AreaMark
        MarkKind.Bar -> BarMark
        MarkKind.HRule -> HRuleMark
        MarkKind.VRule -> VRuleMark
        MarkKind.SlopeRule -> SlopeRuleMark
        MarkKind.HBand -> HBandMark
        MarkKind.VBand -> VBandMark
        MarkKind.Text -> TextMark
        MarkKind.Tile -> TileMark
        MarkKind.Raster -> RasterMark
        MarkKind.Stream -> StreamMark
        MarkKind.StreamRaster -> StreamRasterMark
        MarkKind.Signal -> SignalMark
        MarkKind.Box -> BoxPlotMark
        MarkKind.Violin -> ViolinMark
        MarkKind.Range -> RangeMark
        MarkKind.Hex -> HexMark
        MarkKind.Mesh -> MeshMark
        MarkKind.Polygon -> PolygonMark
        MarkKind.Candle -> CandleMark
        MarkKind.Segment -> SegmentMark
        MarkKind.Trail -> TrailMark
        MarkKind.Shape -> ShapeMark
        MarkKind.Custom -> RowDrawnMark
    }

/** The mark of this layer. */
internal val LayerSpec.shape: Mark get() = mark.mark
