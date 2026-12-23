# Choosing a chart

Start from the question that the reader has. Each name links to a picture and its code.

| Question | Chart |
|---|---|
| How does a value change over time? | [Line](gallery.md#line), or [Rolling mean](gallery.md#rolling-mean) when the values are noisy |
| What can happen next? | [Forecast with a band](gallery.md#forecast-with-a-band) |
| How do the parts of a total change? | [Stacked areas](gallery.md#stacked-areas) |
| Which one is larger? | [Bars](gallery.md#bars), or [Lollipop](gallery.md#lollipop) when there are many |
| How do groups compare inside each category? | [Grouped bars](gallery.md#grouped-bars) |
| What changed between two moments? | [Dumbbell](gallery.md#dumbbell) or [Slope](gallery.md#slope) |
| How do steps add up to a result? | [Waterfall](gallery.md#waterfall) |
| How are the values spread? | [Histogram](gallery.md#histogram) for one group, [Box plot](gallery.md#box-plot) or [Violin plot](gallery.md#violin-plot) for several |
| Do I want to see every value? | [Beeswarm](gallery.md#beeswarm) |
| Do two values belong together? | [Scatter with fit](gallery.md#scatter-with-fit) |
| The same question, with thousands of points? | [Hexbin](gallery.md#hexbin) |
| Which of many variables belong together? | [Scatter matrix](gallery.md#scatter-matrix) or [Correlation matrix](gallery.md#correlation-matrix) |
| What share does each part have? | [Stacked bars](gallery.md#stacked-bars) or [Waffle](gallery.md#waffle) |
| Is there a pattern by day and hour? | [Heatmap](gallery.md#heatmap) or [Calendar heatmap](gallery.md#calendar-heatmap) |

## Rules that save time

- Start bars at zero. The length of a bar is its value. KitePlot does this for you.
- Compare lengths before angles. Readers judge the parts of a [Donut](gallery.md#donut) less exactly than bars, so keep it to a few parts.
- Use [Small multiples](gallery.md#small-multiples) when more than about five lines cross each other.
- Two y axes can suggest a link that is not there. Two plots with a shared x axis are safer. See [Dashboards](dashboards.md).
