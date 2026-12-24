/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.scene.Scene

/**
 * A hash of the size and of every pixel of this scene on a white background, as 16 hex digits.
 *
 * A plot whose data needs no sine, cosine or logarithm has the same hash on the JVM, in native code and in Wasm, so a test in
 * common code can keep it as a text and needs no golden image. Kotlin/JS is different: it computes a Float with 64 bits, so its pixels
 * can differ a little. A failed hash does not say what changed. [GoldenImages] does.
 */
public fun Scene.pixelHash(pixelScale: Float = 1f): String {
    val image = RasterRenderer.renderToPixelBuffer(this, pixelScale, PlotColor.White)
    // FNV-1a with 64 bits, over whole pixels.
    var h = OFFSET
    fun add(v: Int) {
        h = (h xor (v.toLong() and 0xFFFFFFFFL)) * PRIME
        h = h xor (h ushr 32)
    }
    add(image.width)
    add(image.height)
    for (y in 0 until image.height) for (x in 0 until image.width) add(image.argbAt(x, y))
    return h.toULong().toString(16).padStart(16, '0')
}

private const val OFFSET = -3750763034362895579L
private const val PRIME = 1099511628211L
