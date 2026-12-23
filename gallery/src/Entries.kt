/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec

/** One chart of the gallery. [id] is the name of its function in src/entries, and of its code in [sources]. */
class Entry private constructor(val id: String, val group: String, val name: String, val plot: (() -> PlotSpec)?, val figure: (() -> FigureSpec)?) {
    companion object {
        fun plot(id: String, group: String, name: String, spec: () -> PlotSpec): Entry = Entry(id, group, name, spec, null)
        fun figure(id: String, group: String, name: String, spec: () -> FigureSpec): Entry = Entry(id, group, name, null, spec)
    }
}

/** Every chart of the gallery, in the order it shows them. */
val entries: List<Entry> = listOf(
    Entry.plot("lineChart", "Trends", "Line", ::lineChart),
    Entry.plot("rollingMean", "Trends", "Rolling mean", ::rollingMean),
    Entry.plot("forecast", "Trends", "Forecast with a band", ::forecast),
    Entry.plot("stackedArea", "Trends", "Stacked areas", ::stackedArea),
    Entry.plot("twoAxes", "Trends", "Two y axes", ::twoAxes),
    Entry.plot("candlestickChart", "Trends", "Candlestick", ::candlestickChart),
    Entry.plot("slopeChart", "Trends", "Slope", ::slopeChart),
    Entry.plot("bumpChart", "Trends", "Bump", ::bumpChart),
    Entry.plot("liveSignal", "Trends", "Live stream", ::liveSignal),
    Entry.plot("barChart", "Comparisons", "Bars", ::barChart),
    Entry.plot("groupedBars", "Comparisons", "Grouped bars", ::groupedBars),
    Entry.plot("stackedBars", "Comparisons", "Stacked bars", ::stackedBars),
    Entry.plot("lollipopChart", "Comparisons", "Lollipop", ::lollipopChart),
    Entry.plot("dumbbellChart", "Comparisons", "Dumbbell", ::dumbbellChart),
    Entry.plot("waterfallChart", "Comparisons", "Waterfall", ::waterfallChart),
    Entry.plot("funnelChart", "Comparisons", "Funnel", ::funnelChart),
    Entry.plot("bulletChart", "Comparisons", "Bullet", ::bulletChart),
    Entry.plot("ganttChart", "Comparisons", "Gantt", ::ganttChart),
    Entry.plot("histogramChart", "Distributions", "Histogram", ::histogramChart),
    Entry.plot("densityChart", "Distributions", "Density", ::densityChart),
    Entry.plot("boxPlot", "Distributions", "Box plot", ::boxPlot),
    Entry.plot("violinPlot", "Distributions", "Violin plot", ::violinPlot),
    Entry.plot("beeswarm", "Distributions", "Beeswarm", ::beeswarm),
    Entry.plot("raincloudPlot", "Distributions", "Raincloud plot", ::raincloudPlot),
    Entry.plot("ridgelinePlot", "Distributions", "Ridgeline plot", ::ridgelinePlot),
    Entry.plot("cumulativeShare", "Distributions", "Cumulative distribution", ::cumulativeShare),
    Entry.plot("scatterWithFit", "Relations", "Scatter with fit", ::scatterWithFit),
    Entry.plot("bubbleChart", "Relations", "Bubble", ::bubbleChart),
    Entry.plot("hexbinChart", "Relations", "Hexbin", ::hexbinChart),
    Entry.plot("densityMap", "Relations", "2D density", ::densityMap),
    Entry.plot("errorEllipses", "Relations", "Error ellipses", ::errorEllipses),
    Entry.figure("facets", "Relations", "Small multiples", ::facets),
    Entry.figure("scatterMatrix", "Relations", "Scatter matrix", ::scatterMatrix),
    Entry.plot("correlations", "Relations", "Correlation matrix", ::correlations),
    Entry.plot("donutChart", "Shares and cycles", "Donut", ::donutChart),
    Entry.plot("waffleChart", "Shares and cycles", "Waffle", ::waffleChart),
    Entry.plot("pictogramChart", "Shares and cycles", "Pictogram", ::pictogramChart),
    Entry.plot("gaugeChart", "Shares and cycles", "Gauge", ::gaugeChart),
    Entry.plot("radarChart", "Shares and cycles", "Radar", ::radarChart),
    Entry.plot("windRose", "Shares and cycles", "Wind rose", ::windRose),
    Entry.plot("heatmap", "Shares and cycles", "Heatmap", ::heatmap),
    Entry.plot("calendar", "Shares and cycles", "Calendar heatmap", ::calendar),
    Entry.plot("functions", "Science", "Functions", ::functions),
    Entry.plot("errorBars", "Science", "Error bars", ::errorBars),
    Entry.plot("filledContours", "Science", "Filled contours", ::filledContours),
    Entry.plot("contourLines", "Science", "Contour lines", ::contourLines),
    Entry.plot("interference", "Science", "Raster image", ::interference),
    Entry.plot("vectorField", "Science", "Vector field", ::vectorField),
    Entry.plot("directionField", "Science", "Slope field", ::directionField),
    Entry.plot("lissajous", "Science", "Parametric curve", ::lissajous),
    Entry.plot("heartCurve", "Science", "Implicit curve", ::heartCurve),
    Entry.plot("ternaryPlot", "Science", "Ternary plot", ::ternaryPlot),
    Entry.plot("smithPlot", "Science", "Smith chart", ::smithPlot),
    Entry.figure("bodeDiagram", "Science", "Bode diagram", ::bodeDiagram),
)
