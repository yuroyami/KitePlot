/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.notebook

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.render.svg.toSvg
import org.jetbrains.kotlinx.jupyter.api.MimeTypedResult
import org.jetbrains.kotlinx.jupyter.api.libraries.JupyterIntegration
import org.jetbrains.kotlinx.jupyter.api.mimeResult

/**
 * Shows a [PlotSpec] or a [FigureSpec] as an SVG when it is the result of a notebook cell. The notebook loads this
 * class by itself when the library is on its class path:
 *
 * ```kotlin
 * @file:DependsOn("io.github.yuroyami:kiteplot-notebook:<version>")
 * ```
 *
 * The functions of KitePlot need no import. [PlotOutput] sets the size and the theme of the cell results.
 */
public class KitePlotIntegration : JupyterIntegration() {
    override fun Builder.onLoaded() {
        import(
            "io.github.yuroyami.kiteplot.*",
            "io.github.yuroyami.kiteplot.color.*",
            "io.github.yuroyami.kiteplot.data.*",
            "io.github.yuroyami.kiteplot.notebook.PlotOutput",
        )
        render<PlotSpec> { it.toCellResult() }
        render<FigureSpec> { it.toCellResult() }
    }
}

/** The size and the theme of the plots that a notebook shows. A change applies to the cells that run after it. */
public object PlotOutput {
    /** The width of a plot in pixels. */
    public var width: Float = 640f
        set(value) {
            require(value > 0f) { "the width must be positive, got $value" }
            field = value
        }

    /** The height of a plot in pixels. */
    public var height: Float = 400f
        set(value) {
            require(value > 0f) { "the height must be positive, got $value" }
            field = value
        }

    /** True for the dark default theme. A theme in the plot itself wins. */
    public var dark: Boolean = false
}

/** This plot as an SVG cell result with the size of [PlotOutput]. */
public fun PlotSpec.toCellResult(): MimeTypedResult = svg(toSvg(PlotOutput.width, PlotOutput.height, PlotOutput.dark))

/** This figure as an SVG cell result with the size of [PlotOutput]. */
public fun FigureSpec.toCellResult(): MimeTypedResult = svg(toSvg(PlotOutput.width, PlotOutput.height, PlotOutput.dark))

private fun svg(text: String): MimeTypedResult = mimeResult("image/svg+xml" to text)
