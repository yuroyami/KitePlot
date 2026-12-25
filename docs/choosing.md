# Choosing a chart

Start from the question that the reader has. Each name links to a picture and its code.

| Question | Chart |
|---|---|
| How does a value change over time? | [Line](gallery/trends.md#line), or [Rolling mean](gallery/trends.md#rolling-mean) when the values are noisy |
| What can happen next? | [Forecast with a band](gallery/trends.md#forecast-with-a-band) |
| How do the parts of a total change? | [Stacked areas](gallery/trends.md#stacked-areas) |
| Which one is larger? | [Bars](gallery/comparisons.md#bars), or [Lollipop](gallery/comparisons.md#lollipop) when there are many |
| How do groups compare inside each category? | [Grouped bars](gallery/comparisons.md#grouped-bars) |
| What changed between two moments? | [Dumbbell](gallery/comparisons.md#dumbbell) or [Slope](gallery/trends.md#slope) |
| How do steps add up to a result? | [Waterfall](gallery/comparisons.md#waterfall) |
| How are the values spread? | [Histogram](gallery/distributions.md#histogram) for one group, [Box plot](gallery/distributions.md#box-plot) or [Violin plot](gallery/distributions.md#violin-plot) for several |
| Do I want to see every value? | [Beeswarm](gallery/distributions.md#beeswarm) |
| Do two values belong together? | [Scatter with fit](gallery/relations.md#scatter-with-fit) |
| The same question, with thousands of points? | [Hexbin](gallery/relations.md#hexbin) |
| Which of many variables belong together? | [Scatter matrix](gallery/relations.md#scatter-matrix) or [Correlation matrix](gallery/relations.md#correlation-matrix) |
| What share does each part have? | [Stacked bars](gallery/comparisons.md#stacked-bars) or [Waffle](gallery/shares-and-cycles.md#waffle) |
| Is there a pattern by day and hour? | [Heatmap](gallery/shares-and-cycles.md#heatmap) or [Calendar heatmap](gallery/shares-and-cycles.md#calendar-heatmap) |

## Rules that save time

- Start bars at zero. The length of a bar is its value. KitePlot does this for you.
- Compare lengths before angles. Readers judge the parts of a [Donut](gallery/shares-and-cycles.md#donut) less exactly than bars, so keep it to a few parts.
- Use [Small multiples](gallery/relations.md#small-multiples) when more than about five lines cross each other.
- Two y axes can suggest a link that is not there. Two plots with a shared x axis are safer. See [Dashboards](dashboards.md).

## Every 2D mark

Each one is a function inside `plot { }`. Its KDoc lists the parameters.

- **Lines and areas**: `line`, `area`, `trail`, `rolling`, `resample`, `cumulative`, `normalized`, `function`, `parametric`, `implicit`
- **Points and links**: `point`, `segment`, `link`, `vector`, `slopeField`, `errorEllipse`, `parallel`
- **Bars**: `bar`, `countBar`, `lollipop`, `dumbbell`, `slope`, `bump`, `waterfall`, `funnel`, `gantt`, `bullet`, `gauge`, `waffle`, `pictogram`
- **Spread of values**: `histogram`, `durationHistogram`, `density`, `ecdf`, `qq`, `boxplot`, `violin`, `strip`, `ridgeline`, `raincloud`, `summary`, `errorbar`
- **Two numbers at once**: `smooth`, `bin2d`, `hexbin`, `density2d`, `correlationMatrix`
- **Grids and fields**: `tile`, `calendarHeatmap`, `raster`, `image`, `contour`
- **Finance**: `candlestick`, `ohlc`
- **Live and long signals**: `stream`, `streamRaster`, `signal`
- **Shapes, text and references**: `polygon`, `shape`, `text`, `callout`, `hline`, `vline`, `hband`, `vband`, `abline`
- **Science**: `ternary`, `smithChart`, `nyquist`, `nichols`, and `bodePlot` as a figure
- **Around a center, in `polarPlot { }`**: `pie`, `bar`, `line`, `point`, `rose`

Trees, networks, maps, more finance charts and 3D are in [modules of their own](modules.md#draw-more-charts). You can also write a [mark of your own](custom-marks.md).
