/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import kotlin.math.abs

/** How a 3D plot turns depth into size. */
public sealed class Projection3D {
    /** Parallel lines stay parallel, so lengths along one axis compare at any depth. */
    public data object Orthographic : Projection3D()

    /** Far things look smaller. [fieldOfView] is the vertical angle of the view in degrees. */
    public data class Perspective(public val fieldOfView: Double = 35.0) : Projection3D() {
        init {
            require(fieldOfView in 1.0..120.0) { "the field of view must be from 1 to 120 degrees, got $fieldOfView" }
        }
    }
}

/**
 * The place a 3D plot is seen from. The viewer turns around the center of the axis box, and z points up.
 *
 * [azimuth] turns around the z axis, in degrees: 0 looks from the end of the x axis and 90 from the end of the y axis.
 * [elevation] is the angle above the floor, from -90 to 90. A [zoom] above 1 makes the box larger. [panX] and [panY]
 * move the picture right and down, as a part of the panel size.
 */
public data class View3D(
    public val azimuth: Double = -60.0,
    public val elevation: Double = 30.0,
    public val zoom: Double = 1.0,
    public val panX: Double = 0.0,
    public val panY: Double = 0.0,
    public val projection: Projection3D = Projection3D.Orthographic,
) {
    init {
        require(azimuth.isFinite()) { "the azimuth must be finite, got $azimuth" }
        require(elevation in -90.0..90.0) { "the elevation must be from -90 to 90 degrees, got $elevation" }
        require(zoom > 0.0 && zoom.isFinite()) { "the zoom must be positive and finite, got $zoom" }
        require(panX.isFinite() && panY.isFinite()) { "the pan must be finite, got $panX, $panY" }
    }

    /** The view after a turn. The elevation stops at the poles, so the plot never stands on its head. */
    public fun orbited(azimuthBy: Double, elevationBy: Double): View3D =
        copy(azimuth = wrap(azimuth + azimuthBy), elevation = (elevation + elevationBy).coerceIn(-90.0, 90.0))

    /**
     * The view after a zoom by [factor] that keeps one point of the picture in place. [x] and [y] are that point, from the
     * center of the panel, as a part of the panel size. The zoom stays between 0.1 and 100.
     */
    public fun zoomedAt(factor: Double, x: Double = 0.0, y: Double = 0.0): View3D {
        val next = (zoom * factor).coerceIn(0.1, 100.0)
        val by = next / zoom
        return copy(zoom = next, panX = x + (panX - x) * by, panY = y + (panY - y) * by)
    }

    /** This view, or the view straight along an axis when it is within [tolerance] degrees of one. */
    public fun snapped(tolerance: Double = 3.0): View3D {
        val pole = if (elevation < 0) -90.0 else 90.0
        val quarter = kotlin.math.round(azimuth / 90.0) * 90.0
        val square = abs(azimuth - quarter) <= tolerance
        return when {
            abs(elevation - pole) <= tolerance -> copy(azimuth = if (square) wrap(quarter) else azimuth, elevation = pole)
            abs(elevation) <= tolerance && square -> copy(azimuth = wrap(quarter), elevation = 0.0)
            else -> this
        }
    }

    public companion object {
        /** From above, with x to the right and y up. */
        public val Top: View3D = View3D(azimuth = -90.0, elevation = 90.0)

        /** From the front, with x to the right and z up. */
        public val Front: View3D = View3D(azimuth = -90.0, elevation = 0.0)

        /** From the side, with y to the right and z up. */
        public val Side: View3D = View3D(azimuth = 0.0, elevation = 0.0)

        /** The three axes at the same angle to the viewer. */
        public val Isometric: View3D = View3D(azimuth = -45.0, elevation = 35.264389682754654)

        private fun wrap(degrees: Double): Double {
            val d = degrees % 360.0
            return if (d > 180.0) d - 360.0 else if (d <= -180.0) d + 360.0 else d
        }
    }
}
