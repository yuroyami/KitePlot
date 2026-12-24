/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kite3d.math.Camera
import io.github.yuroyami.kite3d.math.Vector3
import io.github.yuroyami.kiteplot.scene.SceneRect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Maps points of the axis box to the screen for one [view] and one [panel]. The box has its center at the origin and the
 * edge lengths [sizeX], [sizeY] and [sizeZ]. The whole box fits the panel at every angle, so a turn never changes its scale.
 */
internal class Projector(
    val view: View3D,
    val panel: SceneRect,
    sizeX: Double = 1.0,
    sizeY: Double = 1.0,
    sizeZ: Double = 1.0,
) {
    private val camera = Camera()
    private val from = Vector3()
    private val to = Vector3()
    private val centerX = (panel.left + panel.right) / 2.0 + view.panX * (panel.right - panel.left)
    private val centerY = (panel.top + panel.bottom) / 2.0 + view.panY * (panel.bottom - panel.top)
    private val halfWidth = (panel.right - panel.left) / 2.0
    private val halfHeight = (panel.bottom - panel.top) / 2.0

    /** The unit vector from the center of the box to the viewer. */
    val towardX: Double
    val towardY: Double
    val towardZ: Double

    init {
        require(halfWidth > 0 && halfHeight > 0) { "the panel of a 3D plot must not be empty" }
        val a = view.azimuth * PI / 180
        val e = view.elevation * PI / 180
        towardX = cos(e) * cos(a); towardY = cos(e) * sin(a); towardZ = sin(e)
        val radius = sqrt(sizeX * sizeX + sizeY * sizeY + sizeZ * sizeZ) / 2
        val short = min(halfWidth, halfHeight)
        val distance = when (val p = view.projection) {
            Projection3D.Orthographic -> radius * 3
            is Projection3D.Perspective -> radius / sin(p.fieldOfView * PI / 360)
        }
        // The box lies inside its sphere, so these planes never cut it.
        val near = (distance - radius) * 0.99
        val far = (distance + radius) * 1.01
        val reach = when (val p = view.projection) {
            Projection3D.Orthographic -> radius
            is Projection3D.Perspective -> near * tan(p.fieldOfView * PI / 360)
        } / view.zoom
        val w = reach * halfWidth / short
        val h = reach * halfHeight / short
        when (view.projection) {
            Projection3D.Orthographic -> camera.setOrthographic(-w, w, h, -h, near, far)
            is Projection3D.Perspective -> camera.setPerspective(-w, w, h, -h, near, far)
        }
        // The up vector is the direction in which the elevation grows. It never lines up with the view, not even at a pole.
        camera.lookAt(
            Vector3(towardX * distance, towardY * distance, towardZ * distance),
            Vector3(),
            Vector3(-sin(e) * cos(a), -sin(e) * sin(a), cos(e)),
        )
        camera.updateMatrices()
    }

    /** The matrix from the axis box to the clip space of a picture of [width] by [height], column by column. */
    fun clipMatrix(width: Float, height: Float): FloatArray {
        val m = camera.viewProjectionMatrix.elements
        // The panel is a part of the picture: its half size and its center in clip space, with y up.
        val sx = 2 * halfWidth / width
        val sy = 2 * halfHeight / height
        val tx = 2 * centerX / width - 1
        val ty = 1 - 2 * centerY / height
        return FloatArray(16) { i ->
            val column = i / 4 * 4
            val w = m[column + 3]
            when (i % 4) {
                0 -> m[column] * sx + w * tx
                1 -> m[column + 1] * sy + w * ty
                else -> m[i]
            }.toFloat()
        }
    }

    /** Writes the screen x, the screen y and the depth of a box point into [out] from [at]. A smaller depth is nearer. */
    fun project(x: Double, y: Double, z: Double, out: DoubleArray, at: Int = 0) {
        from.x = x; from.y = y; from.z = z
        camera.project(from, to)
        out[at] = centerX + to.x * halfWidth
        out[at + 1] = centerY - to.y * halfHeight
        out[at + 2] = to.z
    }
}
