/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.ColorNorm
import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.LegendPosition
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.Share
import io.github.yuroyami.kiteplot.candlestick
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.data.DoubleColumn
import io.github.yuroyami.kiteplot.data.Signal
import io.github.yuroyami.kiteplot.figure
import io.github.yuroyami.kiteplot.finance.Indicators
import io.github.yuroyami.kiteplot.format.CalendarNames
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.PlotWords
import io.github.yuroyami.kiteplot.format.ShortForm
import io.github.yuroyami.kiteplot.geo.MapTile
import io.github.yuroyami.kiteplot.geo.MapTilePicture
import io.github.yuroyami.kiteplot.geo.Projection
import io.github.yuroyami.kiteplot.geo.data.NaturalEarth
import io.github.yuroyami.kiteplot.geo.geoMap
import io.github.yuroyami.kiteplot.geo.greatCirclePath
import io.github.yuroyami.kiteplot.hband
import io.github.yuroyami.kiteplot.interact.DrawingPoint
import io.github.yuroyami.kiteplot.interact.PlotDrawing
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.locale.cldrLocale
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import io.github.yuroyami.kiteplot.render.svg.toSvg
import io.github.yuroyami.kiteplot.signal
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

// --8<-- [start:million]
fun aMillionPoints(): PlotSpec {
    val seconds = DoubleArray(1_000_000) { it / 1000.0 }
    val volts = DoubleArray(1_000_000) { sin(it / 90_000.0) + 0.2 * sin(it / 37.0) }
    val table = DataTable.of("seconds" to DoubleColumn(seconds), "volts" to DoubleColumn(volts))
    return plot { line(table, x = "seconds", y = "volts") }
}
// --8<-- [end:million]

// --8<-- [start:signal]
fun vibration(): FigureSpec {
    val random = Random(8)
    // Ten seconds at 100 kHz: a machine that shakes more and more.
    val samples = FloatArray(1_000_000) { i ->
        val swing = sin(i / 2_500f) * (0.4f + i / 1_000_000f)
        swing + (random.nextFloat() + random.nextFloat() + random.nextFloat() - 1.5f) * 0.5f
    }
    val shake = Signal(samples, step = 1 / 100_000.0)
    return figure(rows = 2, columns = 1) {
        shareX = Share.All
        panel(row = 0, column = 0) { signal(shake); yAxis { title = "g" } }
        panel(row = 1, column = 0) {
            signal(shake, density = ColorNorm.EqualHistogram)
            legend = LegendPosition.None
            xAxis { title = "Seconds" }
            yAxis { title = "g" }
        }
    }
}
// --8<-- [end:signal]

class Bar(val date: LocalDate, val open: Double, val high: Double, val low: Double, val close: Double)

val prices = Random(4).let { random ->
    var price = 80.0
    List(90) { i ->
        val open = price
        price += random.nextDouble(-1.8, 2.0)
        Bar(LocalDate(2026, 3, 2).plus(DatePeriod(days = i)), open, maxOf(open, price) + 0.6, minOf(open, price) - 0.6, price)
    }
}

// --8<-- [start:finance]
fun priceAndRsi(): FigureSpec {
    val close = DoubleArray(prices.size) { prices[it].close }
    val average = Indicators.sma(close, period = 20)
    val rsi = Indicators.rsi(close, period = 14)
    val days = prices.indices.toList()
    return figure(rows = 2, columns = 1) {
        heights(3f, 1f)
        shareX = Share.All
        panel(row = 0, column = 0) {
            candlestick(prices, x = { it.date }, open = { it.open }, high = { it.high }, low = { it.low }, close = { it.close })
            line(days, x = { prices[it].date }, y = { average[it] }) { name = "Mean of 20 days" }
            yAxis { title = "Price" }
        }
        panel(row = 1, column = 0) {
            hband(30.0, 70.0)
            line(days, x = { prices[it].date }, y = { rsi[it] }) { name = "RSI" }
            yAxis { title = "RSI"; limits(0.0, 100.0); ticks(listOf(30, 70)) }
        }
    }
}
// --8<-- [end:finance]

// --8<-- [start:drawings]
private val candles = plot {
    candlestick(prices, x = { it.date }, open = { it.open }, high = { it.high }, low = { it.low }, close = { it.close })
    yAxis { title = "Price" }
}

private fun placeOf(row: Int, price: Double) = DrawingPoint(prices[row].date.atStartOfDayIn(TimeZone.UTC), price)

fun drawnPrices(): String {
    val low = prices.indices.minBy { prices[it].low }
    val high = (low until prices.size).maxBy { prices[it].high }
    val drawings = listOf(
        PlotDrawing.TrendLine(placeOf(0, prices[0].low), placeOf(low, prices[low].low)),
        PlotDrawing.Fibonacci(placeOf(low, prices[low].low), placeOf(high, prices[high].high)),
    )
    return candles.toSvg(640f, 360f, view = PlotView(drawings = drawings))
}
// --8<-- [end:drawings]

// --8<-- [start:theme]
val paper: Theme = Theme.KiteLight.copy(
    name = "Paper",
    background = PlotColor.rgb(0xFBF7EF),
    gridMajor = Theme.KiteLight.gridMajor.copy(color = PlotColor.rgb(0xE4DCCB)),
    palette = Palette("Paper", listOf(PlotColor.rgb(0x9C3D2E), PlotColor.rgb(0x2F6B62), PlotColor.rgb(0x5B4B8A))),
    colormap = Colormap.Cividis,
    pointSize = 5f,
)

fun themedPlot(): PlotSpec = plot {
    theme = paper
    title = "Body mass and flipper length"
    point(penguins, x = { it.flipper }, y = { it.mass }) { colorBy { it.species } }
}
// --8<-- [end:theme]

// --8<-- [start:contrast]
fun problemsOf(theme: Theme): List<String> = ThemeValidator.validate(theme).problems
// --8<-- [end:contrast]

// --8<-- [start:locale]
val german = PlotLocale(
    "de",
    NumberSymbols(decimal = ",", group = ".", percent = "\u00a0%", shortForms = ShortForm.of("de")),
    CalendarNames(
        listOf("Jan.", "Feb.", "März", "Apr.", "Mai", "Juni", "Juli", "Aug.", "Sept.", "Okt.", "Nov.", "Dez."),
        monthDay = "d. MMM", monthYear = "MMM y", date = "d. MMM y",
    ),
)

fun germanPrices(): PlotSpec = plot {
    locale = german
    line(prices, x = { it.date }, y = { it.close })
}
// --8<-- [end:locale]

// --8<-- [start:cldr]
fun polishPrices(): PlotSpec = plot {
    locale = cldrLocale("pl")
    line(prices, x = { it.date }, y = { it.close })
}
// --8<-- [end:cldr]

// --8<-- [start:units]
class Hike(val hour: Double, val meters: Double)

val hike = listOf(Hike(0.0, 0.0), Hike(1.5, 6_200.0), Hike(4.0, 17_800.0))

val hikePlot = plot {
    line(hike, x = { it.hour }, y = { it.meters })
    xAxis { title = "Time"; unit("h") }                      // Time (h)
    yAxis { title = "Distance"; unit("m", prefix = true) }   // Distance (km), with ticks 0, 3, 6 and so on
}
// --8<-- [end:units]

// --8<-- [start:peaks]
class Peak(val east: Double, val north: Double, val meters: Double, val visitors: Double)

val peaks = List(24) { Peak(it * 7 % 24 * 1.0, it * it * 5 % 17 * 1.0, 400.0 + it * it * 7, 100.0 + it * 13 % 24 * 160) }

val peakPlot = plot {
    point(peaks, x = { it.east }, y = { it.north }) { colorBy { it.meters }; sizeBy { it.visitors } }
    colorUnit("m", prefix = true)   // 1 km, 2 km and so on, next to the color bar
}
// --8<-- [end:peaks]

// --8<-- [start:words]
object GermanWords : PlotWords() {
    override fun plotOf(mark: String?) = if (mark == "line") "Liniendiagramm" else "Diagramm"
    override fun range(axis: String, from: String, to: String) = "$axis von $from bis $to"
    override fun hide(series: String, panel: String?) = "$series ausblenden"
    override val resetView get() = "Ansicht zurücksetzen"
}

val spokenGerman = german.withWords(GermanWords)
// --8<-- [end:words]

// --8<-- [start:map]
class City(val name: String, val longitude: Double, val latitude: Double)

val cities = listOf(
    City("Lisbon", -9.14, 38.72), City("New York", -74.01, 40.71), City("Lima", -77.04, -12.05), City("Cairo", 31.24, 30.04),
    City("Mumbai", 72.88, 19.08), City("Tokyo", 139.69, 35.68), City("Sydney", 151.21, -33.87),
)

fun flightsFromLisbon(): PlotSpec = plot {
    title = "Flights from Lisbon"
    geoMap(Projection.robinson()) {
        sphere()
        graticule()
        val home = cities.first()
        routes(cities.drop(1), path = { greatCirclePath(home.longitude, home.latitude, it.longitude, it.latitude) })
        symbols(cities, longitude = { it.longitude }, latitude = { it.latitude }) { describe { it.name } }
        labels(cities, longitude = { it.longitude }, latitude = { it.latitude }) { label { it.name }; nudge(up = 12f) }
    }
}
// --8<-- [end:map]

// --8<-- [start:countries]
fun continents(): PlotSpec = plot {
    geoMap(Projection.equalEarth()) {
        sphere()
        regions(NaturalEarth.countries) { colorBy { it.properties["continent"] as String } }
    }
}
// --8<-- [end:countries]

// --8<-- [start:hexmap]
fun strikes(places: List<Pair<Double, Double>>): PlotSpec = plot {
    geoMap(Projection.equalEarth()) {
        sphere()
        graticule()
        hexbins(places, longitude = { it.first }, latitude = { it.second }, across = 60)
    }
}
// --8<-- [end:hexmap]

// --8<-- [start:tiles]
fun cityMap(pictures: Map<MapTile, MapTilePicture>, load: (MapTile) -> Unit): PlotSpec = plot {
    geoMap(Projection.mercator()) {
        tiles(attribution = "© OpenStreetMap contributors") { tile -> pictures[tile].also { if (it == null) load(tile) } }
        symbols(cities, longitude = { it.longitude }, latitude = { it.latitude })
    }
}
// --8<-- [end:tiles]
