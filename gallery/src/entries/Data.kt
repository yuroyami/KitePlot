/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.cos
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
