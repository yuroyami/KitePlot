/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import io.github.yuroyami.kiteplot.mark.SignalMark
import io.github.yuroyami.kiteplot.ScaleKind
import io.github.yuroyami.kiteplot.coord.Cartesian
import io.github.yuroyami.kiteplot.data.EpochUnit
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.TimeFormat
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.mark.MarkFrame
import io.github.yuroyami.kiteplot.mark.PointMark
import io.github.yuroyami.kiteplot.mark.ShapeMark
import io.github.yuroyami.kiteplot.mark.shape
import io.github.yuroyami.kiteplot.scale.TimeTickGenerator
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.time.ExperimentalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Writes the key and the description of a row when somebody reads them. */
internal interface RowReader {
    fun keyOf(row: Int): MarkKey?
    fun textOf(row: Int): String
}

/** A [key] and a [text] that are there already. */
internal class FixedRow(val key: MarkKey?, val text: String) : RowReader {
    override fun keyOf(row: Int): MarkKey? = key
    override fun textOf(row: Int): String = text
}

/**
 * A mark under or near the pointer.
 *
 * @property key the key of the mark, which [io.github.yuroyami.kiteplot.interact.PlotAction.Select] takes.
 * @property row the row of the mark in the data of its layer, or in the rows that its stat made.
 * @property x the mark position on the scene, for a tooltip or a crosshair.
 * @property distance from the pointer to the mark, in scene units.
 * @property text a plain description of the row, such as "steps: 2026-03-04, 5,400".
 */
public class PlotHit internal constructor(
    private val reader: RowReader,
    public val row: Int,
    public val x: Float,
    public val y: Float,
    public val distance: Float,
) {
    public constructor(key: MarkKey, row: Int, x: Float, y: Float, distance: Float, text: String) : this(FixedRow(key, text), row, x, y, distance)

    public val key: MarkKey get() = reader.keyOf(row)!!
    public val text: String get() = reader.textOf(row)

    /** The name of the layer of the mark. */
    public val series: String get() = key.series

    /** The same hit in a scene that moved by ([dx], [dy]). */
    internal fun moved(dx: Float, dy: Float): PlotHit = PlotHit(reader, row, x + dx, y + dy, distance)

    override fun toString(): String = "PlotHit($key at $x, $y: $text)"
}

/** Finds marks near a scene point. It reads the same frames that the marks were drawn from. */
internal class HitTester(private val frames: List<MarkFrame>) {
    /** How many rows the calls looked at. A test reads it to check that hover stays fast. */
    var rowsRead: Long = 0
        private set

    fun countRow() {
        rowsRead++
    }

    /** [nearest] that keeps [previous] unless another mark is [hysteresis] units closer. */
    fun nearest(x: Float, y: Float, radius: Float, previous: PlotHit?, hysteresis: Float): PlotHit? {
        val hit = nearest(x, y, radius) ?: return null
        if (previous == null || previous.key == hit.key) return hit
        // A shape has a clear border, so it lets go as soon as the pointer leaves it.
        if (frames.any { it.spec.name == previous.key.series && it.spec.shape === ShapeMark }) return hit
        val kept = nearest(previous.x, previous.y, 0.5f)?.takeIf { it.key == previous.key } ?: return hit
        val distance = hypot(kept.x - x, kept.y - y)
        return if (distance <= radius && hit.distance > distance - hysteresis) PlotHit(kept.key, kept.row, kept.x, kept.y, distance, kept.text) else hit
    }

    /** The nearest row of any shown layer within [radius], or a box under the pointer. */
    fun nearest(px: Float, py: Float, radius: Float): PlotHit? {
        var best: PlotHit? = null
        for (frame in frames) {
            if (frame.isHidden) continue
            val hit = with(frame.spec.shape) { frame.hit(this@HitTester, px, py, radius) }
            if (hit != null && (best == null || hit.distance < best.distance)) best = hit
        }
        return best
    }

    /** For each shown series, the row nearest to scene x [px]: the rows of a shared tooltip. */
    fun atX(px: Float): List<PlotHit> = frames.flatMap { frame ->
        val groups = frame.layer.groupCount
        if (frame.isHidden || !frame.spec.shape.inSharedTooltip) emptyList()
        else if (frame.spec.signal != null) with(SignalMark) { listOfNotNull(frame.hitAt(px, null)) }
        else (0 until groups).mapNotNull { g -> nearestRow(frame, px, null, Float.MAX_VALUE, if (groups > 1) g else -1) }
    }

    /** The marks whose middle lies in [area] and passes [test]. */
    fun within(area: SceneRect, test: (Float, Float) -> Boolean = { _, _ -> true }): Set<MarkKey> {
        val out = LinkedHashSet<MarkKey>()
        for (frame in frames) {
            if (frame.isHidden || !frame.spec.shape.hasRows) continue
            for (i in 0 until frame.layer.n) {
                rowsRead++
                if (!with(frame.spec.shape) { frame.middle(i) }) continue
                val x = frame.buf[0]
                val y = frame.buf[1]
                if (x >= area.left && x <= area.right && y >= area.top && y <= area.bottom && test(x, y)) out += frame.layer.markKey(i)
            }
        }
        return out
    }

    /** The marks whose middle lies inside of [outline], a closed line of x, y pairs. */
    fun inside(outline: FloatArray): Set<MarkKey> {
        require(outline.size % 2 == 0) { "an outline must hold x, y pairs, got ${outline.size} values" }
        if (outline.size < 6) return emptySet()
        val xs = outline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = outline.filterIndexed { i, _ -> i % 2 == 1 }
        return within(SceneRect(xs.min(), ys.min(), xs.max(), ys.max())) { x, y ->
            // A line to the right crosses the outline an odd number of times from inside.
            var isInside = false
            var j = xs.lastIndex
            for (i in xs.indices) {
                if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) isInside = !isInside
                j = i
            }
            isInside
        }
    }

    /** The row of [frame] nearest to the pointer, of [group] only when it is not -1. With [py] null, only the x distance counts. */
    fun nearestRow(frame: MarkFrame, px: Float, py: Float?, radius: Float, group: Int = -1): PlotHit? {
        val layer = frame.layer
        val x = layer.x ?: return null
        val scale = frame.plot.x
        var bestRow = -1
        var bestD = radius
        var bx = 0f
        var by = 0f
        fun consider(i: Int): Float {
            rowsRead++
            if (group >= 0 && layer.rows.groupOf(i) != group) return Float.NaN
            if (!frame.place(i) || frame.placeU < -1e-9 || frame.placeU > 1 + 1e-9) return Float.NaN
            frame.at(frame.placeU, frame.placeV)
            val dx = frame.buf[0] - px
            val d = if (py == null) abs(dx) else hypot(dx, frame.buf[1] - py)
            if (d <= bestD) { bestD = d; bestRow = i; bx = frame.buf[0]; by = frame.buf[1] }
            return abs(dx)
        }
        // A search by x or by box needs rows that are drawn at their own position.
        val coords = frame.lay.coords as? Cartesian
        val direct = coords != null && !coords.flip && layer.n > LINEAR_SCAN && layer.slots == 1 && frame.offsets == null
        val box = if (direct && py != null && (frame.spec.shape === PointMark || frame.spec.custom != null)) searchBox(frame, px, py, radius) else null
        val index = box?.let { layer.pointIndex }
        if (box != null && index != null) {
            // A large scatter: only the points in a box around the pointer.
            for (i in index.query(box[0], box[1], box[2], box[3])) consider(i)
        } else if (direct && layer.sortedX && !scale.reversed) {
            // Sorted x: start at the row under the pointer and walk out while the x gap alone is small enough.
            val target = ((px - frame.panel.left) / frame.panel.width).toDouble()
            var lo = 0
            var hi = layer.n
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (scale.position(x, mid) < target) lo = mid + 1 else hi = mid
            }
            var i = lo
            while (i < layer.n) { val dx = consider(i); if (!dx.isNaN() && dx > bestD) break; i++ }
            i = lo - 1
            while (i >= 0) { val dx = consider(i); if (!dx.isNaN() && dx > bestD) break; i-- }
        } else {
            for (i in 0 until layer.n) consider(i)
        }
        if (bestRow < 0) return null
        return PlotHit(layer.markKey(bestRow), bestRow, bx, by, bestD, frame.describe(bestRow))
    }

    // The data box of [radius] scene units around the pointer: min x, min y, max x, max y.
    private fun searchBox(frame: MarkFrame, px: Float, py: Float, radius: Float): DoubleArray? {
        val panel = frame.panel
        val xa = frame.plot.x.valueAt(((px - radius - panel.left) / panel.width).toDouble()) ?: return null
        val xb = frame.plot.x.valueAt(((px + radius - panel.left) / panel.width).toDouble()) ?: return null
        val ya = frame.plot.y.valueAt(((panel.bottom - py - radius) / panel.height).toDouble()) ?: return null
        val yb = frame.plot.y.valueAt(((panel.bottom - py + radius) / panel.height).toDouble()) ?: return null
        return doubleArrayOf(minOf(xa, xb), minOf(ya, yb), maxOf(xa, xb), maxOf(ya, yb))
    }

    private companion object {
        const val LINEAR_SCAN = 2048
    }
}

/** The value of row [i] of [r] as text: a number, a date, a category or the word for a missing one. */
@OptIn(ExperimentalTime::class)
internal fun valueText(r: Values?, scale: PositionScale, i: Int): String = when (r?.kind) {
    ScaleKind.Continuous -> r.numbers!![i].let { if (it.isNaN()) scale.locale.words.missing else scale.text(it) }
    ScaleKind.Time -> r.times!![i].let { t -> if (t == MISSING_TIME) scale.locale.words.missing else timeText(t, r.unit, scale.zone, scale.locale) }
    ScaleKind.Category -> r.categories!![i] ?: scale.locale.words.missing
    null -> ""
}

/** A time in [unit] for a reader: a date, or a date and time when it is not midnight, in [zone]. */
@OptIn(ExperimentalTime::class)
internal fun timeText(time: Long, unit: EpochUnit, zone: TimeZone, locale: PlotLocale): String =
    TimeFormat.dateTime(TimeTickGenerator.toInstant(time, unit).toLocalDateTime(zone), locale)

/** A time in [unit] in the ISO form, the same in every language, for the name of a category. */
@OptIn(ExperimentalTime::class)
internal fun isoTime(time: Long, unit: EpochUnit, zone: TimeZone): String {
    val t = TimeTickGenerator.toInstant(time, unit).toLocalDateTime(zone)
    return if (t.hour == 0 && t.minute == 0 && t.second == 0 && t.nanosecond == 0) t.date.toString() else t.toString()
}

private val PositionScale.zone: TimeZone get() = (this as? PositionScale.Time)?.scale?.zone ?: TimeZone.UTC

/** Row [i] of a custom mark layer, or null for other layers. */
internal fun customRow(layer: BuiltLayer, i: Int): Any? =
    if (layer.spec.custom == null) null else (layer.spec.data as? io.github.yuroyami.kiteplot.LayerData.Rows)?.rows?.getOrNull(i)
