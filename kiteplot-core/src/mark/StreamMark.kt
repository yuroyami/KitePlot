/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.StreamMode
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.Stroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** A live line: the lowest and the highest value in each bin of two device pixels. */
internal object StreamMark : Mark("live line") {
    override val legendKey get() = LegendKey.Line
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    // In sweep mode the old samples after the gap draw shifted by one window, so they sit to the right of the
    // new ones.
    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val s = spec.stream ?: return
        if (isBent || isHidden || layer.n == 0) return
        val t0 = plot.x.valueAt(0.0) ?: return
        val t1 = plot.x.valueAt(1.0) ?: return
        if (t1 <= t0) return
        val bins = max(1, ceil(panel.width * canvas.pixelScale / 2f).toInt())
        val sweep = s.mode == StreamMode.Sweep
        // A sweep reads one window more on the left: the old samples that show after the gap.
        val from = if (sweep) t0 - s.window else t0
        val grid = StreamBins.align(floor(from).toLong(), ceil(t1).toLong() + 1, if (sweep) bins * 2 else bins)
        val out = canvas.streams.next(grid.count)
        val lo = out.lo
        val hi = out.hi
        s.ring.minMax(s.channel, grid.from, grid.from + grid.width * grid.count, grid.count, lo, hi)
        val now = layer.streamNow.toDouble()
        val gap = s.window / 20.0
        var used = 0
        var lines = 0
        var open = false
        var oldPart = true
        var last = 0f
        fun add(u: Double, value: Float) {
            at(u, edge(value.toDouble()))
            out.points[used++] = buf[0]
            out.points[used++] = buf[1]
        }
        for (b in 0 until grid.count) {
            var t = grid.from + (b + 0.5) * grid.width.toDouble()
            if (sweep) {
                if (t < t0) {
                    t += s.window
                    if (t <= now + gap) { open = false; continue }
                } else if (oldPart) {
                    oldPart = false
                    open = false
                }
            }
            if (lo[b].isNaN()) { open = false; continue }
            val u = plot.x.positionOf(t)
            if (u < -0.01 || u > 1.01) { open = false; continue }
            if (!open) {
                out.starts[lines++] = used / 2
                open = true
                // A line that starts with a fall starts at the high end.
                last = if (b + 1 < grid.count && lo[b + 1] + hi[b + 1] < lo[b] + hi[b]) hi[b] else lo[b]
            }
            if (hi[b] == lo[b]) {
                add(u, lo[b])
                last = lo[b]
            } else {
                // The end next to the line so far comes first, so a slope is one straight line and not a stair.
                val up = abs(last - lo[b]) <= abs(last - hi[b])
                // On a slope, the two ends are the first and the last sample of the bin.
                val half = plot.x.positionOf(t + (grid.width - 1) / 2.0) - u
                last = if (up) hi[b] else lo[b]
                add(u - half, if (up) lo[b] else hi[b])
                add(u + half, last)
            }
        }
        if (lines == 0) return
        canvas.add(PolylineBatch(out.points, out.starts, out.strokeOf(layer.seriesColor, spec.lineWidth ?: plot.theme.lineWidth), used / 2, lines))
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}

/**
 * The buffers of the stream layers, kept between frames so a live frame does not allocate them again. Each layer
 * rotates through three sets, so a scene stays valid while the next two are written: a host can draw one scene
 * while it computes the next.
 */
internal class StreamPool {
    class Buffers {
        var lo = FloatArray(0)
        var hi = FloatArray(0)
        var points = FloatArray(0)
        var starts = IntArray(0)
        private var stroke: Stroke? = null

        fun strokeOf(color: PlotColor, width: Float): Stroke =
            stroke?.takeIf { it.color == color && it.width == width } ?: stroke(color, width).also { stroke = it }
    }

    private val layers = ArrayList<Array<Buffers>>()
    private val chunks = ArrayList<StreamRasterMark.Chunks>()
    private var chunkIndex = 0
    private var frame = 0
    private var index = 0

    /** Starts the next scene. */
    fun nextFrame() {
        frame++
        index = 0
        chunkIndex = 0
    }

    /** The images of the next live grid of this scene. */
    fun nextChunks(): StreamRasterMark.Chunks {
        if (chunkIndex == chunks.size) chunks += StreamRasterMark.Chunks()
        return chunks[chunkIndex++]
    }

    /** The buffers of the next stream layer of this scene, with room for [bins] bins. */
    fun next(bins: Int): Buffers {
        if (index == layers.size) layers += Array(3) { Buffers() }
        val b = layers[index++][frame % 3]
        if (b.lo.size < bins) {
            b.lo = FloatArray(bins)
            b.hi = FloatArray(bins)
            b.points = FloatArray(bins * 4)
            b.starts = IntArray(bins)
        }
        return b
    }
}

/**
 * Bins of a stream on a grid of absolute time. Each bin is [width] time units wide, and [from] is a multiple of
 * the width, so a bin covers the same samples in every frame while the view scrolls.
 */
internal class StreamBins(val from: Long, val width: Long, val count: Int) {
    companion object {
        /** About [bins] bins over [from, to), with edges on multiples of the bin width. */
        fun align(from: Long, to: Long, bins: Int): StreamBins {
            val width = maxOf(1L, (to - from + bins - 1) / bins)
            val start = from.floorDiv(width) * width
            return StreamBins(start, width, ((to - start + width - 1) / width).toInt())
        }
    }
}
