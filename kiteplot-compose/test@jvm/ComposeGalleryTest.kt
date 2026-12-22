/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import io.github.yuroyami.kiteplot.Curve
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import java.io.File
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/** Writes Compose frames to build/compose-gallery as PNG files, for a person to look at. */
class ComposeGalleryTest {
    private val out = File("build/compose-gallery").apply { mkdirs() }

    private fun save(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(800, 500, Density(2f)) { content() }
        try {
            val image = scene.render()
            File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
        assertTrue(File(out, "$name.png").length() > 0)
    }

    @Test
    fun writeFrames() {
        val xs = (0..60).map { it / 4.0 }
        val waves = plot {
            title = "Waves"
            line(xs, x = { it }, y = { sin(it) }) { name = "sin"; curve(Curve.Monotone) }
            line(xs, x = { it }, y = { sin(it + 1) * 0.6 }) { name = "shifted" }
        }
        save("line") { Plot(waves, Modifier.fillMaxSize(), dark = false, animate = false) }
        save("line-dark") { Plot(waves, Modifier.fillMaxSize(), dark = true, animate = false) }
        val months = listOf("Jan" to 4.0, "Feb" to 11.5, "Mar" to 3.4, "Apr" to 8.0)
        val trips = List(24) { Triple("t$it", it.toDouble(), 5 + 4 * sin(it / 3.0)) }
        val dots = plot { point(trips, x = { it.second }, y = { it.third }) { name = "Trips"; key { it.first } } }
        val columns = plot { bar(trips, x = { it.second }, y = { it.third * 2 }) { name = "Cost"; key { it.first } } }
        val link = PlotLink().apply { hoveredX = 14.6; selection = setOf("t4", "t5", "t6") }
        save("linked") {
            Column {
                Plot(dots, Modifier.weight(1f), rememberLinkedPlotState(link), dark = false, animate = false)
                Plot(columns, Modifier.weight(1f), rememberLinkedPlotState(link), dark = false, animate = false)
            }
        }
        save("bars") { Plot(plot { bar(months, x = { it.first }, y = { it.second }) }, Modifier.fillMaxSize(), dark = false, animate = false) }
    }
}
