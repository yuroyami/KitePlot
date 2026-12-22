/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.test.GoldenImages
import io.github.yuroyami.kiteplot.test.fromEnvironment
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.Test

class Gallery3DTest {
    private val goldens = GoldenImages.fromEnvironment("goldens")

    private fun save(name: String, spec: Plot3DSpec, view: View3D = View3D()) = goldens.assertMatches(name, spec.toScene(400f, 300f, view))

    @Test
    fun writeTheGallery() {
        val ripple = plot3D {
            surface(ValueGrid.of(30, 30) { c, r -> hypot((c - 14.5) / 2, (r - 14.5) / 2).let { sin(it) / max(it, 0.01) } }, x = -7.4..7.4, y = -7.4..7.4)
        }
        save("surface", ripple)
        save("surface-from-below", ripple, View3D(azimuth = 120.0, elevation = -25.0, projection = Projection3D.Perspective(50.0)))
        save("surface-colorbar", plot3D {
            zAxis { title = "Height" }
            surface(ValueGrid.of(20, 20) { c, r -> sin(c / 5.0) * cos(r / 5.0) }) { colorbar = true }
        })
        val blobs = List(150) { i -> Triple(cos(i * 2.4) * (i % 50) / 50.0, sin(i * 2.4) * (i % 50) / 50.0, (i / 50) + (i % 7) / 10.0) }
        save("points-by-category", plot3D {
            point(blobs, x = { it.first }, y = { it.second }, z = { it.third }) { colorBy { "Level ${it.third.toInt()}" } }
        })
        val t = List(200) { it / 10.0 }
        save("helix", plot3D {
            theme = Theme.KiteDark
            line(t, x = { cos(it) }, y = { sin(it) }, z = { it })
            point(t.filterIndexed { i, _ -> i % 10 == 0 }, x = { cos(it) / 2 }, y = { sin(it) / 2 }, z = { it })
        })
    }
}
