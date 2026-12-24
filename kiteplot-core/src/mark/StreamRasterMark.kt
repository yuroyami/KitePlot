/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.Aes
import io.github.yuroyami.kiteplot.ChannelSpec
import io.github.yuroyami.kiteplot.ColorRange
import io.github.yuroyami.kiteplot.StreamSpec
import io.github.yuroyami.kiteplot.color.ColorScale
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.data.stream.TimeSeriesRing
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/**
 * A live grid, such as a waterfall of spectra: each sample of a ring is one column of cells.
 *
 * The columns sit in chunks that start at fixed sample numbers. A full chunk never changes, so its image is made once and every
 * renderer can keep it. A new sample redraws only the newest chunk.
 */
internal object StreamRasterMark : Mark("live heatmap") {
    override val fillsPanel get() = true
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        val s = spec.stream ?: return
        if (isBent || isHidden || layer.n == 0) return
        val scale = plot.color.continuous ?: return
        val colors = scale.scale
        val left = plot.x.valueAt(0.0) ?: return
        val right = plot.x.valueAt(1.0) ?: return
        val t0 = minOf(left, right)
        val t1 = maxOf(left, right)
        val forward = left < right
        val rows = layer.y?.numbers ?: return
        val v0 = plot.y.positionOf(rows[0])
        val v1 = plot.y.positionOf(rows[1])
        if (t1 <= t0 || v0 == v1) return
        val ring = s.ring
        val end = ring.count
        val oldest = ring.seqAt(Long.MIN_VALUE)
        // The first sample after the window owns the time before it, so a part of it shows too.
        val first = ring.seqAt(floor(t0).toLong())
        val last = minOf(ring.seqAt(ceil(t1).toLong()) + 1, end)
        if (last <= first) return

        val turned = (lay.coords as? Cartesian)?.flip == true
        val pixels = (if (turned) panel.height else panel.width) * canvas.pixelScale
        val cache = canvas.streams.nextChunks()
        val alpha = (spec.channels[Aes.Alpha] as? ChannelSpec.Constant)?.value as? Float ?: 1f
        val look = Look(s, colors.colormap, scale.domain.low, scale.domain.high, plot.spec.colorRange, alpha, turned, forward, v1 > v0)
        cache.prepare(last - first, pixels, look)
        val from = first / cache.chunkSamples
        val to = (last - 1) / cache.chunkSamples
        cache.keepOnly(from, to)
        for (k in from..to) {
            for (part in cache.chunk(k, ring, oldest, end) { image(ring, it, cache.step, colors, alpha, forward) }) {
                val u0 = plot.x.positionOf(part.from)
                val u1 = plot.x.positionOf(part.to)
                if (maxOf(u0, u1) < 0.0 || minOf(u0, u1) > 1.0) continue
                at(u0, v0)
                at(u1, v1, second = true)
                // The edges sit on whole pixels, so the cells keep still between two frames.
                val axis = if (turned) 1 else 0
                for (i in intArrayOf(axis, axis + 2)) buf[i] = round(buf[i] * canvas.pixelScale) / canvas.pixelScale
                val box = SceneRect(minOf(buf[0], buf[2]), minOf(buf[1], buf[3]), maxOf(buf[0], buf[2]), maxOf(buf[1], buf[3]))
                if (box.width > 0f && box.height > 0f) canvas.add(RasterImage(part.image.pixels, part.image.pixelWidth, part.image.pixelHeight, box, s.raster!!.smooth))
            }
        }
    }

    /** The colors of one part, each cell the highest value of the samples it stands for. */
    private fun MarkFrame.image(ring: TimeSeriesRing, columns: Columns, step: Int, colors: ColorScale, alpha: Float, forward: Boolean): RasterImage {
        val w = columns.count
        val h = ring.channels
        val cells = IntArray(w * h)
        val top = FloatArray(h)
        for (c in 0 until w) {
            top.fill(Float.NaN)
            for (seq in maxOf(columns.firstSample, (columns.firstColumn + c) * step) until minOf(columns.endSample, (columns.firstColumn + c + 1) * step)) {
                for (r in 0 until h) {
                    val v = ring.valueAt(seq, r)
                    if (top[r].isNaN() || v > top[r]) top[r] = v
                }
            }
            for (r in 0 until h) {
                val color = colors.colorOf(top[r].toDouble())
                cells[r * w + c] = (if (alpha < 1f) color.withAlpha(alpha * color.alpha / 255f) else color).argb
            }
        }
        val u0 = if (forward) 0.0 else 1.0
        return imageOf(cells, w, h, u0, plot.y.positionOf(layer.y!!.numbers!![0]), 1.0 - u0, plot.y.positionOf(layer.y!!.numbers!![1]), false)
    }

    /** The value of the cell under the pointer. */
    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? {
        val s = spec.stream ?: return null
        if (isBent || isHidden || layer.n == 0) return null
        val (u, v) = lay.coords.inverse(px, py, panel) ?: return null
        if (u !in 0.0..1.0 || v !in 0.0..1.0) return null
        val t = plot.x.valueAt(u) ?: return null
        val y = plot.y.valueAt(v) ?: return null
        val rows = layer.y!!.numbers!!
        val share = (y - rows[0]) / (rows[1] - rows[0])
        // A column covers the time up to its sample.
        val seq = s.ring.seqAt(ceil(t).toLong())
        if (share !in 0.0..1.0 || seq >= s.ring.count || t < layer.x!!.numbers!![0]) return null
        val r = (share * s.ring.channels).toInt().coerceAtMost(s.ring.channels - 1)
        val value = s.ring.valueAt(seq, r)
        val center = rows[0] + (rows[1] - rows[0]) * (r + 0.5) / s.ring.channels
        val text = sentence(plot.number(s.ring.timeAt(seq).toDouble()), plot.number(center), if (value.isNaN()) plot.locale.words.missing else plot.number(value.toDouble()))
        return PlotHit(MarkKey(spec.name, "$seq:$r"), r, px, py, 0f, text)
    }

    /** Everything but the samples that the colors of a chunk come from. */
    internal data class Look(
        val stream: StreamSpec, val colormap: Colormap, val lo: Double, val hi: Double, val range: ColorRange?, val alpha: Float,
        val turned: Boolean, val columnsForward: Boolean, val rowsForward: Boolean,
    )

    /** [count] columns from [firstColumn] on, for the samples from [firstSample] to before [endSample]. */
    internal class Columns(val firstColumn: Long, val count: Int, val firstSample: Long, val endSample: Long)

    /** An image of columns with an even step in time, over the times [from] to [to]. */
    internal class Part(val from: Double, val to: Double, val image: RasterImage)

    /** The images of one layer, kept between frames. */
    internal class Chunks {
        /** The number of samples in one column. More than one when a pixel holds several samples. */
        var step = 1
            private set
        private var columns = MIN_COLUMNS
        private var look: Look? = null
        private val full = HashMap<Long, List<Part>>()

        val chunkSamples: Long get() = step.toLong() * columns

        /** Picks the column and chunk sizes for [samples] on [pixels]. The sizes stay while they fit about, because a new size draws all chunks again. */
        fun prepare(samples: Long, pixels: Float, look: Look) {
            val room = maxOf(1f, pixels)
            val oldStep = step
            val oldColumns = columns
            if (samples > step * room * 1.1f || (step > 1 && samples < step * room / 2.2f)) {
                step = 1
                while (samples > step * room) step *= 2
            }
            val shown = samples / step
            if (shown > columns * MOST_CHUNKS || (columns > MIN_COLUMNS && shown < columns * 3L)) {
                columns = MIN_COLUMNS
                while (shown > columns * (MOST_CHUNKS / 2)) columns *= 2
            }
            if (step != oldStep || columns != oldColumns || look != this.look) full.clear()
            this.look = look
        }

        fun keepOnly(from: Long, to: Long) {
            val it = full.keys.iterator()
            while (it.hasNext()) if (it.next() !in from..to) it.remove()
        }

        fun chunk(k: Long, ring: TimeSeriesRing, oldest: Long, end: Long, draw: (Columns) -> RasterImage): List<Part> {
            full[k]?.let { return it }
            // One column of the next chunk lies under that chunk, so no line shows between the two at any scale. A clear color would show twice.
            val whole = (k + 1) * chunkSamples + if (look!!.alpha < 1f) 0 else step
            val start = maxOf(k * chunkSamples, oldest)
            val stop = minOf(whole, end)
            val parts = parts(ring, start, stop, oldest, draw)
            if (start == k * chunkSamples && stop == whole) full[k] = parts
            return parts
        }

        // One image, or more when the samples pause. A sample stands for the time since the one before it.
        private fun parts(ring: TimeSeriesRing, start: Long, stop: Long, oldest: Long, draw: (Columns) -> RasterImage): List<Part> {
            val steps = LongArray((stop - start).toInt()) { i -> val seq = start + i; if (seq > oldest) ring.timeAt(seq) - ring.timeAt(seq - 1) else 0L }
            val usual = steps.filter { it > 0 }.sorted().let { if (it.isEmpty()) 1L else it[it.size / 2] }
            val out = ArrayList<Part>(1)
            var from = start
            while (from < stop) {
                // A column never splits, so a part ends where a column ends.
                var to = (from / step + 1) * step
                while (to < stop && steps[(to - start).toInt()] <= GAP * usual) to += step
                to = minOf(to, stop)
                val before = steps[(from - start).toInt()]
                val left = ring.timeAt(from) - if (before in 1..GAP * usual) before else usual
                val firstColumn = from / step
                val count = ((to - 1) / step - firstColumn + 1).toInt()
                out += Part(left.toDouble(), ring.timeAt(to - 1).toDouble(), draw(Columns(firstColumn, count, from, to)))
                from = to
            }
            return out
        }

        private companion object {
            const val MIN_COLUMNS = 16
            const val MOST_CHUNKS = 12

            /** A pause this many times as long as the usual step leaves an empty space. */
            const val GAP = 4L
        }
    }
}
