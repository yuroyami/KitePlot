# Gallery

Each chart comes with the code that draws it. The classes and lists that several charts share are in
[Data.kt](https://github.com/yuroyami/KitePlot/blob/main/gallery/src/entries/Data.kt).
To try the charts yourself, run the gallery app: `./kotlin run -m gallery-desktop` opens a window. `gallery-web`, `gallery-android` and `gallery-ios` are the same app on the other platforms.

## Trends

### Line

![Line](gallery/lineChart.svg)

```kotlin
fun lineChart(): PlotSpec {
    val random = Random(1)
    val steps = List(28) { Reading(day(it), 8200 + 2600 * sin(it / 3.0) + random.normal(0.0, 700.0)) }
    return plot {
        title = "Steps per day"
        hband(8000.0, 12000.0) { name = "Goal" }
        line(steps, x = { it.date }, y = { it.value }) { name = "Steps"; curve(Curve.Monotone) }
    }
}
```

### Rolling mean

![Rolling mean](gallery/rollingMean.svg)

```kotlin
fun rollingMean(): PlotSpec {
    val random = Random(5)
    val visits = List(120) { Reading(day(it), 400 + it * 2.2 + 70 * sin(it / 1.1) + random.normal(0.0, 45.0)) }
    return plot {
        title = "Visits, with a mean of 7 days"
        point(visits, x = { it.date }, y = { it.value }) { name = "One day"; alpha(0.35f); size(4f) }
        rolling(visits, x = { it.date }, y = { it.value }, window = 7) { name = "Mean"; lineWidth(2.5f) }
    }
}
```

### Forecast with a band

![Forecast with a band](gallery/forecast.svg)

```kotlin
fun forecast(): PlotSpec {
    class Month(val date: kotlinx.datetime.LocalDate, val low: Double, val value: Double, val high: Double)

    val today = 60
    val months = List(100) {
        val value = 50 + it * 0.3 + 8 * sin(it / 9.0)
        val spread = maxOf(0, it - today) * 0.35
        Month(day(it), value - spread, value, value + spread)
    }
    return plot {
        title = "Demand and its forecast"
        area(months.drop(today), x = { it.date }, y = { it.high }) { yMin { it.low }; name = "Likely range"; alpha(0.5f) }
        line(months, x = { it.date }, y = { it.value }) { name = "Demand"; sharesColor() }
        vline(day(today)) { name = "Today"; dash(4f, 4f) }
        yAxis { includeZero = false }
    }
}
```

### Stacked areas

![Stacked areas](gallery/stackedArea.svg)

```kotlin
fun stackedArea(): PlotSpec {
    class Power(val hour: Int, val source: String, val gigawatts: Double)

    val mix = (0..24).flatMap { hour ->
        val sun = maxOf(0.0, sin((hour - 6) / 12.0 * kotlin.math.PI))
        listOf(Power(hour, "Wind", 14 + 4 * sin(hour / 4.0)), Power(hour, "Solar", 26 * sun), Power(hour, "Gas", 30 - 17 * sun))
    }
    return plot {
        title = "Power over one day"
        area(mix, x = { it.hour }, y = { it.gigawatts }) { colorBy { it.source }; stack() }
        xAxis { title = "Hour"; ticks(listOf(0, 6, 12, 18, 24)) }
        yAxis { title = "GW" }
    }
}
```

### Two y axes

![Two y axes](gallery/twoAxes.svg)

```kotlin
fun twoAxes(): PlotSpec {
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val rain = months.zip(listOf(80, 60, 55, 45, 50, 30, 20, 25, 45, 70, 90, 95))
    val warmth = months.zip(listOf(4, 5, 9, 13, 17, 21, 24, 23, 19, 14, 9, 5))
    return plot {
        title = "Climate"
        bar(rain, x = { it.first }, y = { it.second }) { name = "Rain"; alpha(0.6f) }
        yAxis { title = "Rain (mm)" }
        secondaryY({ title = "Temperature (°C)" }) {
            line(warmth, x = { it.first }, y = { it.second }) { name = "Temperature" }
        }
    }
}
```

### Candlestick

![Candlestick](gallery/candlestickChart.svg)

```kotlin
fun candlestickChart(): PlotSpec = plot {
    title = "Price per day"
    candlestick(candles, x = { it.date }, open = { it.open }, high = { it.high }, low = { it.low }, close = { it.close })
    rolling(candles, x = { it.date }, y = { it.close }, window = 9) { name = "Mean of 9 days" }
}
```

### Slope

![Slope](gallery/slopeChart.svg)

```kotlin
fun slopeChart(): PlotSpec {
    class Share(val year: String, val region: String, val percent: Int)

    val shares = listOf(
        Share("2015", "North", 32), Share("2025", "North", 41), Share("2015", "South", 28), Share("2025", "South", 22),
        Share("2015", "East", 25), Share("2025", "East", 27), Share("2015", "West", 15), Share("2025", "West", 10),
    )
    return plot {
        title = "Share of sales (%)"
        slope(shares, x = { it.year }, y = { it.percent }, series = { it.region })
    }
}
```

### Bump

![Bump](gallery/bumpChart.svg)

```kotlin
fun bumpChart(): PlotSpec {
    class Place(val week: Int, val rank: Int, val team: String)

    val weeks = listOf("ABCD", "BACD", "BCAD", "DCAB", "DACB")
    val names = mapOf('A' to "Ash", 'B' to "Birch", 'C' to "Cedar", 'D' to "Elm")
    val places = weeks.flatMapIndexed { w, order -> order.mapIndexed { r, team -> Place(w + 1, r + 1, names.getValue(team)) } }
    return plot {
        title = "Place in the league"
        bump(places, x = { it.week }, rank = { it.rank }, series = { it.team })
        xAxis { title = "Week" }
    }
}
```

### Live stream

![Live stream](gallery/liveSignal.svg)

```kotlin
fun liveSignal(): PlotSpec {
    val ring = TimeSeriesRing(capacity = 20_000, channels = 2)
    for (t in 0L until 12_000L) ring.append(t, floatArrayOf(sin(t / 400f), 0.5f * sin(t / 170f)), 0)
    return plot {
        title = "Two channels of a sensor"
        stream(ring, window = 6_000, channel = 0) { name = "Left" }
        stream(ring, window = 6_000, channel = 1) { name = "Right" }
    }
}
```

## Comparisons

### Bars

![Bars](gallery/barChart.svg)

```kotlin
fun barChart(): PlotSpec {
    val languages = listOf("Kotlin" to 48, "Swift" to 35, "Rust" to 31, "Go" to 27, "Dart" to 12)
    return plot {
        title = "Projects by language"
        bar(languages, x = { it.first }, y = { it.second }) { cornerRadius(4f) }
        flip()
        xAxis { reverse() }
    }
}
```

### Grouped bars

![Grouped bars](gallery/groupedBars.svg)

```kotlin
fun groupedBars(): PlotSpec = plot {
    title = "Sales by region"
    bar(sales, x = { it.month }, y = { it.amount }) { colorBy { it.region }; dodge(); cornerRadius(2f) }
    yAxis { title = "Thousand euros" }
}
```

### Stacked bars

![Stacked bars](gallery/stackedBars.svg)

```kotlin
fun stackedBars(): PlotSpec = plot {
    title = "Sales in total"
    bar(sales, x = { it.month }, y = { it.amount }) { colorBy { it.region }; stack() }
    yAxis { title = "Thousand euros" }
}
```

### Lollipop

![Lollipop](gallery/lollipopChart.svg)

```kotlin
fun lollipopChart(): PlotSpec {
    val scores = listOf("Ada" to 7.5, "Bo" to 4.2, "Cy" to 9.1, "Di" to 6.0, "Ed" to 3.3, "Flo" to 8.4)
    return plot {
        title = "Test scores"
        lollipop(scores.sortedByDescending { it.second }, x = { it.first }, y = { it.second })
    }
}
```

### Dumbbell

![Dumbbell](gallery/dumbbellChart.svg)

```kotlin
fun dumbbellChart(): PlotSpec {
    class Country(val name: String, val before: Double, val after: Double)

    val countries = listOf(Country("Chile", 77.1, 80.7), Country("Ghana", 58.9, 64.1), Country("India", 63.4, 70.8), Country("Japan", 81.1, 84.5), Country("Peru", 71.6, 76.7))
    return plot {
        title = "Life expectancy"
        dumbbell(countries, x = { it.name }, from = { it.before }, to = { it.after }, fromLabel = "2000", toLabel = "2020")
        flip()
        yAxis { title = "Years"; includeZero = false }
    }
}
```

### Waterfall

![Waterfall](gallery/waterfallChart.svg)

```kotlin
fun waterfallChart(): PlotSpec {
    val steps = listOf("Revenue" to 420, "Costs" to -180, "Wages" to -95, "Grants" to 30, "Tax" to -40)
    return plot {
        title = "From revenue to profit"
        waterfall(steps, x = { it.first }, delta = { it.second }, total = "Profit")
    }
}
```

### Funnel

![Funnel](gallery/funnelChart.svg)

```kotlin
fun funnelChart(): PlotSpec {
    val stages = listOf("Visit" to 1000, "Sign up" to 420, "Trial" to 260, "Paid" to 90)
    return plot {
        title = "From visit to purchase"
        funnel(stages, stage = { it.first }, value = { it.second })
    }
}
```

### Bullet

![Bullet](gallery/bulletChart.svg)

```kotlin
fun bulletChart(): PlotSpec {
    class Measure(val name: String, val value: Double, val target: Double)

    val measures = listOf(Measure("Revenue", 270.0, 250.0), Measure("Profit", 220.0, 260.0), Measure("Orders", 160.0, 200.0))
    return plot {
        title = "Results against targets"
        bullet(measures, measure = { it.name }, value = { it.value }, target = { it.target }, ranges = { listOf(150, 225, 300) })
    }
}
```

### Gantt

![Gantt](gallery/ganttChart.svg)

```kotlin
fun ganttChart(): PlotSpec {
    class Task(val name: String, val start: LocalDate, val end: LocalDate)

    val plan = listOf(
        Task("Research", day(0), day(9)), Task("Design", day(7), day(18)), Task("Build", day(14), day(40)),
        Task("Test", day(30), day(45)), Task("Launch", day(44), day(48)),
    )
    return plot {
        title = "Project plan"
        gantt(plan, task = { it.name }, start = { it.start }, end = { it.end })
    }
}
```

## Distributions

### Histogram

![Histogram](gallery/histogramChart.svg)

```kotlin
fun histogramChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    histogram(penguins, x = { it.flipper }) { colorBy { it.species }; binWidth(5.0) }
    xAxis { title = "Millimeters" }
    yAxis { title = "Penguins" }
}
```

### Density

![Density](gallery/densityChart.svg)

```kotlin
fun densityChart(): PlotSpec = plot {
    title = "Flipper length of penguins"
    density(penguins, x = { it.flipper }) { colorBy { it.species } }
    xAxis { title = "Millimeters" }
}
```

### Box plot

![Box plot](gallery/boxPlot.svg)

```kotlin
fun boxPlot(): PlotSpec = plot {
    title = "Body mass by species and island"
    boxplot(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.island } }
    yAxis { title = "Grams"; includeZero = false }
}
```

### Violin plot

![Violin plot](gallery/violinPlot.svg)

```kotlin
fun violinPlot(): PlotSpec = plot {
    title = "Body mass by species"
    violin(penguins, x = { it.species }, y = { it.mass })
    yAxis { title = "Grams"; includeZero = false }
}
```

### Beeswarm

![Beeswarm](gallery/beeswarm.svg)

```kotlin
fun beeswarm(): PlotSpec = plot {
    title = "Every penguin once"
    point(penguins, x = { it.species }, y = { it.mass }) { colorBy { it.species }; swarm(); size(5f) }
    yAxis { title = "Grams"; includeZero = false }
}
```

### Raincloud plot

![Raincloud plot](gallery/raincloudPlot.svg)

```kotlin
fun raincloudPlot(): PlotSpec = plot {
    title = "Bill length by species"
    raincloud(penguins, group = { it.species }, value = { it.bill })
}
```

### Ridgeline plot

![Ridgeline plot](gallery/ridgelinePlot.svg)

```kotlin
fun ridgelinePlot(): PlotSpec {
    val random = Random(53)
    val temperatures = listOf("Jan", "Mar", "May", "Jul", "Sep", "Nov").flatMapIndexed { m, month ->
        List(90) { month to 4 + 18 * sin(PI * m / 5.0) + random.normal(0.0, 3.5) }
    }
    return plot {
        title = "Temperature by month (°C)"
        ridgeline(temperatures, group = { it.first }, value = { it.second })
    }
}
```

### Cumulative distribution

![Cumulative distribution](gallery/cumulativeShare.svg)

```kotlin
fun cumulativeShare(): PlotSpec = plot {
    title = "Share of penguins up to a mass"
    ecdf(penguins, x = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Grams" }
}
```

## Relations

### Scatter with fit

![Scatter with fit](gallery/scatterWithFit.svg)

```kotlin
fun scatterWithFit(): PlotSpec = plot {
    title = "Longer flippers, heavier penguins"
    point(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species }; size(5f) }
    smooth(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species } }
    xAxis { title = "Flipper length (mm)" }
    yAxis { title = "Body mass (g)" }
}
```

### Bubble

![Bubble](gallery/bubbleChart.svg)

```kotlin
fun bubbleChart(): PlotSpec {
    class City(val name: String, val rent: Double, val pay: Double, val people: Double, val coast: Boolean)

    val random = Random(19)
    val cities = List(26) {
        val rent = random.nextDouble(8.0, 26.0)
        City("City ${'A' + it}", rent, 1500 + rent * 95 + random.normal(0.0, 260.0), random.nextDouble(0.1, 4.0), it % 3 == 0)
    }
    return plot {
        title = "Rent and pay by city"
        point(cities, x = { it.rent }, y = { it.pay }) {
            sizeBy { it.people }
            colorBy { if (it.coast) "Coast" else "Inland" }
            alpha(0.7f)
            describe { it.name }
        }
        xAxis { title = "Rent per square meter" }
        yAxis { title = "Pay per month"; includeZero = false }
    }
}
```

### Hexbin

![Hexbin](gallery/hexbinChart.svg)

```kotlin
fun hexbinChart(): PlotSpec {
    val random = Random(13)
    val stars = List(12_000) { random.normal(0.0, 1.0).let { a -> a to a * a * 0.6 + random.normal(0.0, 0.6) } }
    return plot {
        title = "12,000 points as hexagons"
        hexbin(stars, x = { it.first }, y = { it.second }, bins = 28)
    }
}
```

### 2D density

![2D density](gallery/densityMap.svg)

```kotlin
fun densityMap(): PlotSpec = plot {
    title = "Where the penguins are"
    density2d(penguins, x = { it.flipper }, y = { it.bill }, filled = true)
    point(penguins, x = { it.flipper }, y = { it.bill }) { size(2.5f) }
    xAxis { title = "Flipper length (mm)" }
    yAxis { title = "Bill length (mm)" }
}
```

### Error ellipses

![Error ellipses](gallery/errorEllipses.svg)

```kotlin
fun errorEllipses(): PlotSpec = plot {
    title = "95% of each species"
    errorEllipse(penguins, x = { it.flipper }, y = { it.bill }, group = { it.species })
    point(penguins, x = { it.flipper }, y = { it.bill }) { colorBy { it.species }; size(4f) }
}
```

### Small multiples

![Small multiples](gallery/facets.svg)

```kotlin
fun facets(): FigureSpec = facetWrap(penguins, by = { it.species }, columns = 3, title = "One panel for each species") { part ->
    point(part, x = { it.flipper }, y = { it.mass }) { colorBy { it.island }; size(4f) }
}
```

### Scatter matrix

![Scatter matrix](gallery/scatterMatrix.svg)

```kotlin
fun scatterMatrix(): FigureSpec = pairPlot(
    penguins,
    listOf(Variable("Flipper") { it.flipper }, Variable("Bill") { it.bill }, Variable("Mass") { it.mass }),
    group = { it.species },
)
```

### Correlation matrix

![Correlation matrix](gallery/correlations.svg)

```kotlin
fun correlations(): PlotSpec = plot {
    title = "Correlations"
    correlationMatrix(penguins, listOf(Variable("Flipper") { it.flipper }, Variable("Bill") { it.bill }, Variable("Mass") { it.mass }))
}
```

## Shares and cycles

### Donut

![Donut](gallery/donutChart.svg)

```kotlin
fun donutChart(): PlotSpec = polarPlot {
    title = "Budget of one month"
    innerRadius = 0.55
    pie(budget, value = { it.second }, category = { it.first }, labels = PieLabels.Outside)
}
```

### Waffle

![Waffle](gallery/waffleChart.svg)

```kotlin
fun waffleChart(): PlotSpec = plot {
    title = "Budget, one square for each percent"
    waffle(budget, value = { it.second }, category = { it.first })
}
```

### Pictogram

![Pictogram](gallery/pictogramChart.svg)

```kotlin
fun pictogramChart(): PlotSpec {
    val commuters = listOf("Bus" to 62.0, "Bike" to 38.0, "Walk" to 25.0)
    return plot {
        title = "Way to work, one icon for 10 people"
        pictogram(commuters, value = { it.second }, category = { it.first }, unit = 10.0)
    }
}
```

### Gauge

![Gauge](gallery/gaugeChart.svg)

```kotlin
fun gaugeChart(): PlotSpec = plot {
    title = "Battery"
    gauge(68.0, label = "68%")
}
```

### Radar

![Radar](gallery/radarChart.svg)

```kotlin
fun radarChart(): PlotSpec {
    val skills = listOf("Speed" to 7, "Power" to 5, "Range" to 8, "Safety" to 9, "Comfort" to 6, "Price" to 4)
    return polarPlot {
        title = "Profile of a car"
        line(skills, x = { it.first }, y = { it.second })
        point(skills, x = { it.first }, y = { it.second })
    }
}
```

### Wind rose

![Wind rose](gallery/windRose.svg)

```kotlin
fun windRose(): PlotSpec {
    class Wind(val direction: String, val strength: String, val hours: Double)

    val random = Random(61)
    val winds = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW").flatMapIndexed { i, direction ->
        listOf("Calm", "Breeze", "Gale").map { Wind(direction, it, (if (i in 4..6) 9.0 else 3.0) + random.nextDouble(0.0, 4.0)) }
    }
    return polarPlot {
        title = "Hours of wind by direction"
        rose(winds, direction = { it.direction }, value = { it.hours }, group = { it.strength })
    }
}
```

### Heatmap

![Heatmap](gallery/heatmap.svg)

```kotlin
fun heatmap(): PlotSpec {
    class Visits(val day: String, val hour: String, val count: Int)

    val random = Random(29)
    val visits = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").flatMapIndexed { d, day ->
        listOf("0-4", "4-8", "8-12", "12-16", "16-20", "20-24").mapIndexed { h, hour ->
            Visits(day, hour, 10 + (if (d < 5) 40 - 12 * kotlin.math.abs(h - 3) else 15 + 5 * h) + random.nextInt(12))
        }
    }
    return plot {
        title = "Visits by day and hour"
        tile(visits, x = { it.day }, y = { it.hour }, value = { it.count })
    }
}
```

### Calendar heatmap

![Calendar heatmap](gallery/calendar.svg)

```kotlin
fun calendar(): PlotSpec {
    val random = Random(5)
    val commits = List(182) { Reading(day(it), if (it % 7 >= 5) random.nextDouble(0.0, 3.0) else random.nextDouble(2.0, 12.0)) }
    return plot {
        title = "Commits per day"
        calendarHeatmap(commits, date = { it.date }, value = { it.value })
    }
}
```

## Science

### Functions

![Functions](gallery/functions.svg)

```kotlin
fun functions(): PlotSpec = plot {
    title = labelOf("A damped wave, ", math("e^{-x/4} \\cos(2x)"))
    function(0.0, 12.0, style = { name = "Wave" }) { x -> exp(-x / 4) * cos(2 * x) }
    function(0.0, 12.0, style = { name = "Envelope"; dash(4f, 4f) }) { x -> exp(-x / 4) }
}
```

### Error bars

![Error bars](gallery/errorBars.svg)

```kotlin
fun errorBars(): PlotSpec {
    class Trial(val dose: Double, val effect: Double, val error: Double)

    val trials = listOf(Trial(1.0, 2.1, 0.4), Trial(2.0, 3.8, 0.5), Trial(4.0, 6.9, 0.6), Trial(8.0, 9.7, 0.9), Trial(16.0, 11.2, 1.1))
    return plot {
        title = "Effect of a dose"
        errorbar(trials, x = { it.dose }, y = { it.effect }, low = { it.effect - it.error }, high = { it.effect + it.error })
        xAxis { title = "Dose (mg)"; log(2.0) }
        yAxis { title = "Effect" }
    }
}
```

### Filled contours

![Filled contours](gallery/filledContours.svg)

```kotlin
fun filledContours(): PlotSpec = plot {
    title = "Two peaks"
    contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10, filled = true)
}
```

### Contour lines

![Contour lines](gallery/contourLines.svg)

```kotlin
fun contourLines(): PlotSpec = plot {
    title = "Two peaks, with the height on each line"
    contour(peaks, x = -3.0..3.0, y = -3.0..3.0, count = 10, labels = true)
}
```

### Raster image

![Raster image](gallery/interference.svg)

```kotlin
fun interference(): PlotSpec {
    val waves = ValueGrid.of(240, 160) { column, row ->
        val x = column / 20.0
        val y = row / 20.0
        sin(5 * sqrt((x - 4).pow(2) + y * y)) + sin(5 * sqrt((x - 8).pow(2) + y * y))
    }
    return plot {
        title = "Waves from two sources"
        raster(waves, x = 0.0..12.0, y = 0.0..8.0)
        equalAspect()
    }
}
```

### Vector field

![Vector field](gallery/vectorField.svg)

```kotlin
fun vectorField(): PlotSpec {
    class Arrow(val x: Double, val y: Double)

    val arrows = (-6..6).flatMap { x -> (-4..4).map { y -> Arrow(x.toDouble(), y.toDouble()) } }
    return plot {
        title = "Rotation"
        vector(arrows, x = { it.x }, y = { it.y }, dx = { -it.y }, dy = { it.x }, scale = 0.12)
    }
}
```

### Slope field

![Slope field](gallery/directionField.svg)

```kotlin
fun directionField(): PlotSpec = plot {
    title = labelOf("Solution of ", math("y' = x - y"))
    slopeField(x = -3.0..3.0, y = -3.0..3.0, count = 18) { x, y -> x - y }
    function(-3.0, 3.0) { x -> x - 1 + 2 * exp(-x - 3) }
}
```

### Parametric curve

![Parametric curve](gallery/lissajous.svg)

```kotlin
fun lissajous(): PlotSpec = plot {
    title = "Lissajous curve"
    parametric(0.0, 2 * PI, points = 600, x = { sin(3 * it) }, y = { sin(4 * it) })
    equalAspect()
}
```

### Implicit curve

![Implicit curve](gallery/heartCurve.svg)

```kotlin
fun heartCurve(): PlotSpec = plot {
    title = labelOf(math("(x^2 + y^2 - 1)^3 = x^2 y^3"))
    implicit(x = -1.5..1.5, y = -1.5..1.5) { x, y -> (x * x + y * y - 1).pow(3) - x * x * y * y * y }
    equalAspect()
}
```

### Ternary plot

![Ternary plot](gallery/ternaryPlot.svg)

```kotlin
fun ternaryPlot(): PlotSpec {
    class Soil(val sand: Double, val silt: Double, val clay: Double)

    val random = Random(2)
    val soils = List(60) { Soil(random.nextDouble(), random.nextDouble().pow(2), random.nextDouble()) }
    return plot {
        title = "Soil samples"
        ternary("Sand", "Silt", "Clay") { point(soils, { it.sand }, { it.silt }, { it.clay }) }
    }
}
```

### Smith chart

![Smith chart](gallery/smithPlot.svg)

```kotlin
fun smithPlot(): PlotSpec = plot {
    title = "Impedance of an antenna"
    smithChart {
        line(List(80) { it / 79.0 }, { 0.4 + 1.2 * it }, { -2 + 4.5 * it })
        point(listOf(0), { 1.0 }, { 0.0 })
    }
}
```

### Bode diagram

![Bode diagram](gallery/bodeDiagram.svg)

```kotlin
fun bodeDiagram(): FigureSpec {
    // The low-pass filter 1 / (1 + jw).
    val response = List(200) { i ->
        val w = 10.0.pow(-2 + 4 * i / 199.0)
        FrequencyResponse(w, 1 / (1 + w * w), -w / (1 + w * w))
    }
    return bodePlot(response, title = "Low-pass filter")
}
```

## Finance

### Bollinger bands

![Bollinger bands](gallery/bollingerBands.svg)

```kotlin
fun bollingerBands(): PlotSpec {
    val bands = Indicators.bollinger(prices)
    val days = prices.indices.toList()
    return plot {
        title = "Price with Bollinger bands"
        area(days, x = { day(it) }, y = { bands.upper[it] }) { yMin { bands.lower[it] }; name = "Two deviations"; alpha(0.3f) }
        line(days, x = { day(it) }, y = { bands.middle[it] }) { name = "Mean of 20 days"; sharesColor() }
        line(days, x = { day(it) }, y = { prices[it] }) { name = "Price" }
        yAxis { includeZero = false }
    }
}
```

### Renko

![Renko](gallery/renkoBricks.svg)

```kotlin
fun renkoBricks(): PlotSpec = plot {
    title = "Renko, one brick for each 3 points"
    renkoChart(prices, size = 3.0)
}
```

### Kagi

![Kagi](gallery/kagiLines.svg)

```kotlin
fun kagiLines(): PlotSpec = plot {
    title = "Kagi, a turn after 5 points"
    kagiChart(prices, reversal = 5.0)
}
```

### Point and figure

![Point and figure](gallery/pointAndFigurePlot.svg)

```kotlin
fun pointAndFigurePlot(): PlotSpec = plot {
    title = "Point and figure"
    pointAndFigureChart(prices, box = 1.5)
}
```

### Volume profile

![Volume profile](gallery/volumeAtPrice.svg)

```kotlin
fun volumeAtPrice(): PlotSpec {
    val random = Random(12)
    return plot {
        title = "Volume at each price"
        volumeProfileChart(prices, DoubleArray(prices.size) { random.nextDouble(10.0, 100.0) })
    }
}
```

### Market depth

![Market depth](gallery/orderBook.svg)

```kotlin
fun orderBook(): PlotSpec {
    val random = Random(4)
    val bids = List(40) { Order(price = 100 - 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    val asks = List(40) { Order(price = 100 + 0.1 * (it + 1), size = random.nextDouble(1.0, 9.0)) }
    return plot {
        title = "Order book"
        depthChart(bids, asks)
    }
}
```

## Trees and networks

### Treemap

![Treemap](gallery/treemap.svg)

```kotlin
fun treemap(): PlotSpec = plot {
    title = "Files on a disk"
    treemapChart(disk, name = { it.name }, padding = 0.01)
}
```

### Sunburst

![Sunburst](gallery/sunburst.svg)

```kotlin
fun sunburst(): PlotSpec = plot {
    title = "Files on a disk"
    sunburstChart(disk, name = { it.name })
}
```

### Icicle

![Icicle](gallery/icicle.svg)

```kotlin
fun icicle(): PlotSpec = plot {
    title = "Files on a disk"
    icicleChart(disk, name = { it.name })
}
```

### Circle packing

![Circle packing](gallery/circlePacking.svg)

```kotlin
fun circlePacking(): PlotSpec = plot {
    title = "Files on a disk"
    circlePackingChart(disk, name = { it.name })
}
```

### Dendrogram

![Dendrogram](gallery/clusterTree.svg)

```kotlin
fun clusterTree(): PlotSpec {
    val some = penguins.filterIndexed { i, _ -> i % 12 == 0 }
    val rows = some.map { doubleArrayOf(it.flipper, it.bill) }
    return plot {
        title = "Penguins of a similar size"
        dendrogram(cluster(distances(rows), Linkage.Ward), name = { row -> some[row].species.take(3) + " $row" })
    }
}
```

### Clustered heatmap

![Clustered heatmap](gallery/geneClusters.svg)

```kotlin
fun geneClusters(): FigureSpec {
    val random = Random(8)
    val genes = List(14) { i -> DoubleArray(9) { j -> (if (i % 3 == j % 3) 2.0 else -0.7) + random.normal(0.0, 0.5) } }
    return clusteredHeatmap(genes, List(14) { "Gene $it" }, List(9) { "S$it" }, title = "Genes in nine samples", center = 0.0)
}
```

### Sankey

![Sankey](gallery/sankeyDiagram.svg)

```kotlin
fun sankeyDiagram(): PlotSpec = plot {
    title = "From source to use (TWh)"
    sankeyChart(energy)
}
```

### Chord

![Chord](gallery/chordDiagram.svg)

```kotlin
fun chordDiagram(): PlotSpec = plot {
    title = "Energy between sectors"
    chordChart(energy)
}
```

### Alluvial

![Alluvial](gallery/alluvialDiagram.svg)

```kotlin
fun alluvialDiagram(): PlotSpec {
    val stages = listOf(Stage<Penguin>("Island") { it.island }, Stage("Species") { it.species }, Stage("Mass") { if (it.mass > 4200) "Heavy" else "Light" })
    return plot {
        title = "Penguins by island, species and mass"
        alluvialChart(penguins, stages)
    }
}
```

### Network

![Network](gallery/friendNetwork.svg)

```kotlin
fun friendNetwork(): PlotSpec = plot {
    title = "Who writes to whom"
    networkGraph(messages)
}
```

### Arc diagram

![Arc diagram](gallery/friendArcs.svg)

```kotlin
fun friendArcs(): PlotSpec = plot {
    title = "Who writes to whom"
    arcDiagram(messages)
}
```

### Venn

![Venn](gallery/vennChart.svg)

```kotlin
fun vennChart(): PlotSpec = plot {
    title = "Languages that developers use"
    vennDiagram(mapOf("Kotlin" to (0 until 60).toSet(), "Swift" to (40 until 85).toSet(), "Rust" to ((52 until 66) + (80 until 100)).toSet()))
}
```

## Maps

### Choropleth

![Choropleth](gallery/choropleth.svg)

```kotlin
fun choropleth(): PlotSpec = plot {
    title = "Rain on invented islands (cm)"
    geoMap(Projection.equalEarth()) {
        sphere()
        graticule()
        regions(islands) { colorBy { it.properties["rain"] as Double } }
    }
}
```

### Routes

![Routes](gallery/flightRoutes.svg)

```kotlin
fun flightRoutes(): PlotSpec = plot {
    title = "Flights from Port Ada"
    val red = PlotColor.rgb(0xC62828)
    val home = ports.first()
    geoMap(Projection.naturalEarth()) {
        sphere()
        regions(islands) { color(PlotColor.rgb(0xB8C4B0)) }
        routes(ports.drop(1), path = { greatCirclePath(home.longitude, home.latitude, it.longitude, it.latitude) }) { color(red) }
        symbols(ports, longitude = { it.longitude }, latitude = { it.latitude }) { sizeBy { it.flights }; color(red) }
    }
}
```

### Globe

![Globe](gallery/globe.svg)

```kotlin
fun globe(): PlotSpec = plot {
    title = "The same islands from space"
    geoMap(Projection.orthographic(20.0, 25.0)) {
        sphere()
        graticule(15.0)
        regions(islands) { colorBy { it.properties["name"] as String }; showInLegend = false }
    }
}
```

### Countries

![Countries](gallery/worldMap.svg)

```kotlin
fun worldMap(): PlotSpec = plot {
    title = "Letters in the name of each country"
    colormap = Colormap.Batlow
    geoMap(Projection.robinson()) {
        sphere()
        graticule()
        regions(NaturalEarth.countries) { colorBy { country -> (country.properties["name"] as String).count { it.isLetter() } } }
    }
}
```

## 3D

### Surface

![Surface](gallery/rippleSurface.svg)

```kotlin
fun rippleSurface(): Plot3DSpec = plot3D {
    title = "Ripple"
    zAxis { title = "Height" }
    val ripple = ValueGrid.of(41, 41) { c, r -> hypot((c - 20) * 0.4, (r - 20) * 0.4).let { sin(it) / max(it, 0.01) } }
    surface(ripple, x = -8.0..8.0, y = -8.0..8.0) { colorbar = true }
}
```

### 3D scatter

![3D scatter](gallery/penguinCloud.svg)

```kotlin
fun penguinCloud(): Plot3DSpec = plot3D {
    title = "Three sizes of penguins"
    xAxis { title = "Flipper (mm)" }
    yAxis { title = "Bill (mm)" }
    zAxis { title = "Mass (g)" }
    point(penguins, x = { it.flipper }, y = { it.bill }, z = { it.mass }) { colorBy { it.species } }
}
```

### 3D line

![3D line](gallery/lorenzAttractor.svg)

```kotlin
fun lorenzAttractor(): Plot3DSpec {
    // Each step follows the three Lorenz equations for a short time.
    val path = generateSequence(Triple(1.0, 1.0, 20.0)) { (x, y, z) ->
        val dt = 0.008
        Triple(x + dt * 10 * (y - x), y + dt * (x * (28 - z) - y), z + dt * (x * y - 8.0 / 3 * z))
    }.take(5_000).toList()
    return plot3D {
        title = "Lorenz attractor"
        line(path, x = { it.first }, y = { it.second }, z = { it.third }) { width = 0.8f }
    }
}
```

### Mesh

![Mesh](gallery/torus.svg)

```kotlin
fun torus(): Plot3DSpec {
    val around = 48
    val across = 24
    val points = DoubleArray(around * across * 3)
    val triangles = ArrayList<Int>()
    for (i in 0 until around) for (j in 0 until across) {
        val a = i * 2 * PI / around
        val b = j * 2 * PI / across
        val at = i * across + j
        points[at * 3] = (3 + cos(b)) * cos(a)
        points[at * 3 + 1] = (3 + cos(b)) * sin(a)
        points[at * 3 + 2] = sin(b)
        val right = (i + 1) % around * across + j
        val up = i * across + (j + 1) % across
        val both = (i + 1) % around * across + (j + 1) % across
        triangles += listOf(at, right, both, at, both, up)
    }
    return plot3D {
        title = "Torus"
        boxSize(8.0, 8.0, 2.0)
        mesh(points, triangles.toIntArray())
    }
}
```

### Volume

![Volume](gallery/electronCloud.svg)

```kotlin
fun electronCloud(): Plot3DSpec {
    // Where the electron of a hydrogen atom is likely to be, in the state 3d.
    val cloud = ValueCube.of(48, 48, 48) { c, r, l ->
        val x = (c - 23.5) * 0.9
        val y = (r - 23.5) * 0.9
        val z = (l - 23.5) * 0.9
        val far = sqrt(x * x + y * y + z * z)
        val wave = (3 * z * z - far * far) * exp(-far / 3)
        wave * wave
    }
    return plot3D {
        title = "Electron cloud"
        boxSize(1.0, 1.0, 1.0)
        volume(cloud, x = -21.0..21.0, y = -21.0..21.0, z = -21.0..21.0) {
            name = "Chance"
            colorbar = true
            range = 0.0..40.0
            opacity { 1 - (1 - it).pow(20) }
        }
    }
}
```
