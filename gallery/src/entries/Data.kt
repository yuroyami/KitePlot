/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.geo.GeoFeature
import io.github.yuroyami.kiteplot.geo.GeoGeometry
import io.github.yuroyami.kiteplot.hierarchy.TreeNode
import io.github.yuroyami.kiteplot.hierarchy.treeOf
import io.github.yuroyami.kiteplot.network.Link
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// The data of the gallery. It is made up, and each run gives the same values.

/** A value from a normal distribution. */
internal fun Random.normal(mean: Double, deviation: Double): Double =
    mean + deviation * sqrt(-2 * ln(1 - nextDouble())) * cos(2 * PI * nextDouble())

internal fun day(n: Int): LocalDate = LocalDate(2026, 1, 5).plus(DatePeriod(days = n))

class Reading(val date: LocalDate, val value: Double)

class Penguin(val species: String, val island: String, val flipper: Double, val bill: Double, val mass: Double)

val penguins: List<Penguin> = Random(7).let { random ->
    val islands = listOf("Biscoe", "Dream")
    listOf(Triple("Adelie", 190.0, 38.8), Triple("Chinstrap", 196.0, 48.8), Triple("Gentoo", 217.0, 47.5)).flatMap { (species, flipper, bill) ->
        List(60) {
            val size = random.normal(0.0, 1.0)
            Penguin(species, islands[it % 2], flipper + size * 6, bill + size * 1.6 + random.normal(0.0, 1.5), flipper * 45 - 4900 + size * 330 + random.normal(0.0, 180.0))
        }
    }
}

class Sale(val month: String, val region: String, val amount: Double)

val sales: List<Sale> = Random(3).let { random ->
    listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun").flatMapIndexed { m, month ->
        listOf("North" to 42.0, "South" to 30.0, "East" to 21.0).map { (region, base) -> Sale(month, region, base + m * 3 + random.normal(0.0, 5.0)) }
    }
}

class Candle(val date: LocalDate, val open: Double, val high: Double, val low: Double, val close: Double)

val candles: List<Candle> = Random(17).let { random ->
    var price = 100.0
    List(45) { i ->
        val open = price
        price += random.normal(0.25, 1.8)
        Candle(day(i), open, maxOf(open, price) + random.nextDouble(0.2, 1.4), minOf(open, price) - random.nextDouble(0.2, 1.4), price)
    }
}

val prices: DoubleArray = Random(11).let { random ->
    var price = 100.0
    DoubleArray(240) {
        price += random.normal(0.05, 1.4)
        price
    }
}

class Folder(val name: String, val size: Double = 0.0, val folders: List<Folder> = emptyList())

val disk: TreeNode<Folder> = Random(3).let { random ->
    val folders = listOf("Photos", "Music", "Code", "Games", "Mail").mapIndexed { i, name ->
        Folder(name, folders = List(3 + i % 3) { j -> Folder("$name ${j + 1}", folders = List(random.nextInt(1, 6)) { Folder("${'a' + it}", random.nextDouble(1.0, 12.0)) }) })
    }
    treeOf(Folder("Disk", folders = folders), children = { it.folders }, value = { it.size })
}

val energy: List<Link> = listOf(
    Link("Solar", "Power", 30.0), Link("Wind", "Power", 45.0), Link("Gas", "Power", 25.0), Link("Gas", "Heat", 35.0), Link("Oil", "Transport", 50.0),
    Link("Power", "Homes", 40.0), Link("Power", "Industry", 45.0), Link("Power", "Transport", 15.0), Link("Heat", "Homes", 25.0), Link("Heat", "Industry", 10.0),
)

val messages: List<Link> = Random(6).let { random ->
    val names = listOf("Ada", "Ben", "Cy", "Dee", "Eli", "Fay", "Gus", "Hal", "Ivy", "Jo", "Kai", "Lea", "Max", "Nia")
    List(26) {
        val from = random.nextInt(names.size)
        Link(names[from], names[(from + 1 + random.nextInt(if (it % 4 == 0) 12 else 3)) % names.size], random.nextDouble(1.0, 8.0))
    }
}

class Port(val name: String, val longitude: Double, val latitude: Double, val flights: Double)

val ports: List<Port> = listOf(Port("Ada", -95.0, 40.0, 24.0), Port("Bruma", 15.0, 10.0, 9.0), Port("Cala", 75.0, 50.0, 14.0), Port("Dorn", 135.0, -25.0, 5.0))

/** Invented islands with wavy coasts: a ring of places around the middle of each one. */
val islands: List<GeoFeature> = listOf(
    listOf(-100.0, 45.0, 32.0, 20.0, 60.0), listOf(-60.0, -15.0, 18.0, 28.0, 210.0), listOf(20.0, 5.0, 22.0, 30.0, 140.0),
    listOf(60.0, 52.0, 50.0, 16.0, 45.0), listOf(135.0, -25.0, 18.0, 12.0, 30.0), listOf(178.0, 55.0, 16.0, 9.0, 95.0),
).mapIndexed { i, (longitude, latitude, width, height, rain) ->
    val ring = DoubleArray(160) { k ->
        val angle = (k / 2) * PI / 40
        val coast = 1 + 0.12 * sin(5 * angle + i) + 0.06 * sin(11 * angle + 2 * i)
        // A longitude past 180 degrees goes on at -180.
        if (k % 2 == 0) (longitude + width * coast * cos(angle) + 180).mod(360.0) - 180 else latitude + height * coast * sin(angle)
    }
    GeoFeature(GeoGeometry(polygons = listOf(listOf(ring))), mapOf("name" to "Island ${i + 1}", "rain" to rain))
}
