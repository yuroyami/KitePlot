/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * A place in data values, as in [ViewRange]: a number, epoch milliseconds on a time axis, or a count of bands from 0 on a category
 * axis. A drawing that starts there stays there when the plot zooms.
 */
public class DrawingPoint(public val x: Double, public val y: Double) {
    /** A place on a time axis. */
    @OptIn(ExperimentalTime::class)
    public constructor(x: Instant, y: Double) : this(x.toEpochMilliseconds().toDouble(), y)

    init {
        require(x.isFinite() && y.isFinite()) { "a drawing needs finite places, got $x, $y" }
    }

    override fun equals(other: Any?): Boolean = other is DrawingPoint && other.x == x && other.y == y
    override fun hashCode(): Int = x.hashCode() * 31 + y.hashCode()
    override fun toString(): String = "DrawingPoint($x, $y)"
}

/** A line that a person draws on a plot, for example on prices. [PlotView.drawings] holds the ones of a plot. */
public sealed class PlotDrawing {
    /** The places that define the drawing. A person can drag each one. */
    public abstract val points: List<DrawingPoint>

    /** This drawing with other [points], as many as it has now. */
    public abstract fun with(points: List<DrawingPoint>): PlotDrawing

    /** A straight line on the screen between two places. */
    public class TrendLine(public val from: DrawingPoint, public val to: DrawingPoint) : PlotDrawing() {
        override val points: List<DrawingPoint> get() = listOf(from, to)
        override fun with(points: List<DrawingPoint>): TrendLine = TrendLine(points[0], points[1])
    }

    /** A line across the whole plot at the y value of [at]. */
    public class HorizontalLine(public val at: DrawingPoint) : PlotDrawing() {
        override val points: List<DrawingPoint> get() = listOf(at)
        override fun with(points: List<DrawingPoint>): HorizontalLine = HorizontalLine(points[0])
    }

    /**
     * The Fibonacci levels of a move of the price [from] one place [to] another: lines at 0, 23.6, 38.2, 50, 61.8, 78.6 and 100
     * percent of the way back. The end of the move is 0 percent.
     */
    public class Fibonacci(public val from: DrawingPoint, public val to: DrawingPoint) : PlotDrawing() {
        override val points: List<DrawingPoint> get() = listOf(from, to)
        override fun with(points: List<DrawingPoint>): Fibonacci = Fibonacci(points[0], points[1])

        /** The y value at [ratio] of the way back from [to] to [from]. */
        public fun valueAt(ratio: Double): Double = to.y + (from.y - to.y) * ratio

        public companion object {
            /** The part of the way back at each level. */
            public val ratios: List<Double> = listOf(0.0, 0.236, 0.382, 0.5, 0.618, 0.786, 1.0)
        }
    }

    override fun equals(other: Any?): Boolean = other is PlotDrawing && other::class == this::class && other.points == points
    override fun hashCode(): Int = points.hashCode()
    override fun toString(): String = "${this::class.simpleName}(${points.joinToString { "${it.x}, ${it.y}" }})"
}

/** What a drag on a plot draws. A drag that starts on a drawing moves it, whatever the tool. */
public enum class DrawingTool {
    TrendLine,

    /** A tap is enough for it. */
    HorizontalLine,
    Fibonacci,

    /** A tap on a drawing takes it away. */
    Eraser,
}
