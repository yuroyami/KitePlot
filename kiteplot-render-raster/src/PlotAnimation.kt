/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteAnimation
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.KiteFrame
import io.github.yuroyami.imagekodec.WebpEncodeOptions
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.text.TextShaper

/**
 * A plot that moves, for a GIF, APNG or WebP file. [scene] gives the drawing at a time in milliseconds, from 0
 * until [durationMillis]. Every scene must have the same size.
 *
 * ```kotlin
 * val gif = PlotAnimation.between(years.map { year -> plot { bar(salesOf(year), x = { it.region }, y = { it.total }) } }, 640f, 400f).toGif()
 * ```
 *
 * The same animation gives the same bytes on every run. An export holds all its different frames in memory, four
 * bytes for each pixel, so a long animation needs a small size or a low frame rate.
 *
 * @param framesPerSecond from 1 to 50, because many viewers slow down a GIF with more.
 * @param pixelScale the number of pixels per scene unit.
 * @param background the color behind each scene, or null for none. A scene of a plot has the background of its theme on top.
 * @param loops how often the animation plays, or 0 to repeat it with no end.
 */
public class PlotAnimation(
    public val durationMillis: Int,
    public val framesPerSecond: Int = 25,
    public val pixelScale: Float = 1f,
    public val background: PlotColor? = PlotColor.White,
    public val loops: Int = 0,
    public val scene: (millis: Int) -> Scene,
) {
    init {
        require(durationMillis > 0) { "durationMillis must be positive, got $durationMillis" }
        require(framesPerSecond in 1..50) { "framesPerSecond must be from 1 to 50, got $framesPerSecond" }
        require(pixelScale > 0f && pixelScale.isFinite()) { "pixelScale must be positive, got $pixelScale" }
        require(loops in 0..65535) { "loops must be from 0 to 65535, got $loops" }
    }

    /** This animation with each scene changed by [change], for example to turn its texts into outlines. */
    public fun map(change: (Scene) -> Scene): PlotAnimation =
        PlotAnimation(durationMillis, framesPerSecond, pixelScale, background, loops) { change(scene(it)) }

    /** An animated GIF. It has 256 colors at most, and [dither] mixes them for the shades between. */
    public fun toGif(dither: Boolean = false): ByteArray = ImageKodec.encodeGif(render(), dither)

    /** An animated PNG with every color. A viewer without support for it shows the first frame. */
    public fun toApng(): ByteArray = ImageKodec.encodePng(render())

    /** An animated WebP. It is lossless, or smaller and lossy with a [quality] from 0 to 100. */
    public fun toWebp(quality: Int? = null): ByteArray =
        ImageKodec.encodeWebp(render(), WebpEncodeOptions(lossless = quality == null, quality = quality ?: 75))

    /** The start of frame [i]. GIF counts in steps of 10 ms, so every frame starts on one, and no error adds up. */
    private fun start(i: Int): Int = minOf(durationMillis, (i * 100L / framesPerSecond).toInt() * 10)

    /** Renders each frame. A frame with the same pixels as the one before makes that one longer. */
    private fun render(): KiteAnimation {
        val bitmaps = ArrayList<KiteBitmap>()
        val delays = ArrayList<Int>()
        var shown: Scene? = null
        var i = 0
        while (start(i) < durationMillis) {
            val at = start(i)
            val delay = start(++i) - at
            val next = scene(at)
            if (next !== shown) {
                val p = RasterRenderer.renderToPixelBuffer(next, pixelScale, background)
                val pixels = p.ints.copyOfRange(p.offset, p.offset + p.width * p.height)
                val last = bitmaps.lastOrNull()
                require(last == null || last.width == p.width && last.height == p.height) {
                    "the scene at $at ms has another size than the first one: ${next.width} by ${next.height}"
                }
                shown = next
                if (last == null || !last.argb.contentEquals(pixels)) {
                    bitmaps += KiteBitmap(p.width, p.height, pixels)
                    delays += delay
                    continue
                }
            }
            delays[delays.lastIndex] += delay
        }
        val frames = bitmaps.indices.map { KiteFrame(bitmaps[it], delays[it], delays[it] / 10) }
        return KiteAnimation(bitmaps[0].width, bitmaps[0].height, frames, loops.toLong())
    }

    public companion object {
        /**
         * Shows [plots] one after the other. Each one stands still for [holdMillis], then changes into the next one
         * in [moveMillis], as a plot on screen does when its data changes. Rows match by key or by x value.
         *
         * [shaper] measures the labels, and the themes of the plots paint the background. The other parameters are those of [PlotAnimation].
         */
        public fun between(
            plots: List<PlotSpec>,
            width: Float,
            height: Float,
            holdMillis: Int = 1000,
            moveMillis: Int = 600,
            dark: Boolean = false,
            shaper: TextShaper = TextShaper.Monospace,
            framesPerSecond: Int = 25,
            pixelScale: Float = 1f,
            loops: Int = 0,
        ): PlotAnimation {
            require(plots.isNotEmpty()) { "an animation needs at least one plot" }
            require(holdMillis > 0 && moveMillis >= 0) { "holdMillis must be positive and moveMillis zero or more, got $holdMillis and $moveMillis" }
            val step = holdMillis + moveMillis
            val duration = step.toLong() * (plots.size - 1) + holdMillis
            require(duration <= Int.MAX_VALUE) { "the animation is too long: $duration ms" }
            val pipeline = PlotPipeline(shaper)
            return PlotAnimation(duration.toInt(), framesPerSecond, pixelScale, background = null, loops) { millis ->
                val k = (millis / step).coerceAtMost(plots.lastIndex)
                val moved = millis - k * step - holdMillis
                if (moved <= 0 || k == plots.lastIndex) {
                    pipeline.scene(plots[k], width, height, dark, pixelScale)
                } else {
                    val t = Motion.fastOutSlowIn(moved.toDouble() / moveMillis)
                    pipeline.tween(plots[k], plots[k + 1], t, width, height, dark, pixelScale).scene
                }
            }
        }
    }
}
