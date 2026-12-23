/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.three.Plot3DSpec
import io.github.yuroyami.kiteplot.three.plot3D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

fun rippleSurface(): Plot3DSpec = plot3D {
    title = "Ripple"
    zAxis { title = "Height" }
    val ripple = ValueGrid.of(41, 41) { c, r -> hypot((c - 20) * 0.4, (r - 20) * 0.4).let { sin(it) / max(it, 0.01) } }
    surface(ripple, x = -8.0..8.0, y = -8.0..8.0) { colorbar = true }
}

fun penguinCloud(): Plot3DSpec = plot3D {
    title = "Three sizes of penguins"
    xAxis { title = "Flipper (mm)" }
    yAxis { title = "Bill (mm)" }
    zAxis { title = "Mass (g)" }
    point(penguins, x = { it.flipper }, y = { it.bill }, z = { it.mass }) { colorBy { it.species } }
}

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
