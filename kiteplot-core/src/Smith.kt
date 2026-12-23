/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.scene.TextAnchor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.tan

/**
 * A Smith chart: it shows the impedance of a radio circuit, which is a resistance and a reactance, inside of a circle. Every
 * mark in [block] takes both numbers divided by the impedance of the line. A perfect match, 1 and 0, is in the middle.
 */
public fun CartesianScope.smithChart(block: SmithScope.() -> Unit) {
    equalAspect()
    xAxis { hide(); limits(-1.16, 1.16) }
    yAxis { hide(); limits(-1.16, 1.16) }
    val scope = SmithScope(this)
    drawBehindPanel {
        // One curve of the grid: the impedance at each step, as places in the plane.
        fun curve(isEdge: Boolean, impedance: (Double) -> Pair<Double, Double>) {
            val points = FloatArray(2 * 97)
            for (k in 0..96) {
                val (r, x) = impedance(k / 96.0)
                val (gx, gy) = scope.place(r, x)
                val p = at(gx, gy) ?: return
                points[2 * k] = p.x
                points[2 * k + 1] = p.y
            }
            polyline(points, if (isEdge) theme.axisLine.color else theme.gridMajor.color, 1f)
        }
        // The angle in the plane is uneven in the impedance, so the steps follow a tangent.
        fun wide(t: Double) = tan((t.coerceIn(1e-6, 1 - 1e-6) - 0.5) * PI)
        for (r in listOf(0.2, 0.5, 1.0, 2.0, 5.0)) curve(false) { r to wide(it) * (1 + r) }
        for (x in listOf(0.2, 0.5, 1.0, 2.0, 5.0)) for (s in listOf(-x, x)) curve(false) { t -> tan(t.coerceAtMost(1 - 1e-6) * PI / 2) * (1 + x) to s }
        curve(false) { t -> tan(t.coerceAtMost(1 - 1e-6) * PI / 2) to 0.0 }
        curve(true) { 0.0 to wide(it) }
        val tick = theme.typography.tickLabel
        for (r in listOf(0.2, 0.5, 1.0, 2.0, 5.0)) at(scope.place(r, 0.0).first, 0.0)?.let { text(NumberFormat.significant(4).format(r), it.x + 2f, it.y - 2f, tick, TextAnchor(TextAnchor.Horizontal.Start, TextAnchor.Vertical.Bottom)) }
        for (x in listOf(0.2, 0.5, 1.0, 2.0, 5.0)) for (s in listOf(-x, x)) {
            val (gx, gy) = scope.place(0.0, s)
            at(gx * 1.08, gy * 1.08)?.let { text((if (s < 0) "−j" else "j") + NumberFormat.significant(4).format(x), it.x, it.y, tick) }
        }
    }
    scope.block()
}

/** The scope of [smithChart]. */
@KitePlotDsl
public class SmithScope internal constructor(private val plot: CartesianScope) {
    /** The reflection of an impedance, (z - 1) / (z + 1): its place in the plane. */
    internal fun place(r: Double, x: Double): Pair<Double, Double> {
        val d = (r + 1) * (r + 1) + x * x
        return ((r * r - 1 + x * x) / d) to (2 * x / d)
    }

    /** The impedance at a place, (1 + g) / (1 - g). */
    internal fun impedance(gx: Double, gy: Double): Pair<Double, Double> {
        val d = (1 - gx) * (1 - gx) + gy * gy
        return ((1 - gx * gx - gy * gy) / d) to (2 * gy / d)
    }

    private fun text(r: Double, x: Double): String {
        val f = NumberFormat.significant(4)
        return if (!r.isFinite() || !x.isFinite()) "missing" else "${f.format(r)} ${if (x < 0) "−" else "+"} j${f.format(abs(x))}"
    }

    /** A point for each row. */
    public fun <T> point(data: List<T>, resistance: (T) -> Double, reactance: (T) -> Double, style: PointScope<T>.() -> Unit = {}) {
        plot.point(data, x = { place(resistance(it), reactance(it)).first }, y = { place(resistance(it), reactance(it)).second }) {
            describe { this@SmithScope.text(resistance(it), reactance(it)) }
            style()
        }
    }

    /** A line through the rows in their order, such as one row for each frequency. */
    public fun <T> line(data: List<T>, resistance: (T) -> Double, reactance: (T) -> Double, style: CurveScope<T>.() -> Unit = {}) {
        plot.inOrder(data, { place(resistance(it), reactance(it)).first }, { place(resistance(it), reactance(it)).second }) {
            describe { this@SmithScope.text(resistance(it), reactance(it)) }
            style()
        }
    }
}

/** What a system does to a wave of one [frequency], as a complex number. Its size is the gain, and its angle is the phase. */
public class FrequencyResponse(public val frequency: Double, public val real: Double, public val imaginary: Double) {
    /** The gain in decibels. */
    public val decibels: Double get() = 20 * log10(hypot(real, imaginary))
}

/** The phase of each response in degrees, without the jumps of 360 degrees. */
internal fun phases(responses: List<FrequencyResponse>): DoubleArray {
    val out = DoubleArray(responses.size)
    var last = Double.NaN
    for ((i, r) in responses.withIndex()) {
        var p = atan2(r.imaginary, r.real) * 180 / PI
        if (!last.isNaN()) p -= 360 * round((p - last) / 360)
        out[i] = p
        if (p.isFinite()) last = p
    }
    return out
}

/** A Bode plot of [responses], in the order of their frequency: the gain in decibels above the phase in degrees, over a log axis. */
public fun bodePlot(responses: List<FrequencyResponse>, title: CharSequence? = null): FigureSpec {
    val phase = phases(responses)
    return figure(2, 1) {
        this.title = title
        shareX = Share.Column
        panel(0, 0) {
            xAxis { log() }
            yAxis { this.title = "Gain (dB)" }
            line(responses, x = { it.frequency }, y = { it.decibels }) { name = "Gain"; showInLegend = false }
        }
        panel(1, 0) {
            xAxis { log(); this.title = "Frequency" }
            yAxis { this.title = "Phase (°)" }
            line(responses.indices.toList(), x = { responses[it].frequency }, y = { phase[it] }) { name = "Phase"; showInLegend = false }
        }
    }
}

/**
 * A Nyquist plot: the real and the imaginary part of [responses], in their order. A closed loop is stable or not by how the
 * line goes around the cross at -1. [mirrored] adds the line of the negative frequencies.
 */
public fun CartesianScope.nyquist(responses: List<FrequencyResponse>, mirrored: Boolean = true, style: CurveScope<FrequencyResponse>.() -> Unit = {}) {
    equalAspect()
    xAxis { title = "Real" }
    yAxis { title = "Imaginary" }
    inOrder(responses, { it.real }, { it.imaginary }) { name = "Response"; showInLegend = false; style() }
    if (mirrored) inOrder(responses, { it.real }, { -it.imaginary }) { name = "Mirror"; showInLegend = false; sharesColor(); style(); dash(5f) }
    critical(-1.0, 0.0)
}

/** A Nichols plot: the gain in decibels over the phase in degrees, for [responses] in their order. The cross marks -180 degrees at 0 dB. */
public fun CartesianScope.nichols(responses: List<FrequencyResponse>, style: CurveScope<Int>.() -> Unit = {}) {
    xAxis { title = "Phase (°)" }
    yAxis { title = "Gain (dB)" }
    val phase = phases(responses)
    inOrder(responses.indices.toList(), { phase[it] }, { responses[it].decibels }) { name = "Response"; showInLegend = false; style() }
    critical(-180.0, 0.0)
}

// The point that a stable system keeps away from.
private fun CartesianScope.critical(x: Double, y: Double) {
    point(listOf(0), x = { x }, y = { y }) {
        shape(io.github.yuroyami.kiteplot.scene.MarkerShape.Cross)
        color(io.github.yuroyami.kiteplot.color.PlotColor.rgb(0xD1242F))
        size(10f)
        describe { "critical point" }
        showInLegend = false
    }
}
