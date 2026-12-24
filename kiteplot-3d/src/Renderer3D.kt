/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kite3d.math.Matrix4
import io.github.yuroyami.kiteplot.KitePlotExtensionApi

/**
 * Draws the marks of a 3D plot into pixels with a depth buffer, for example on a GPU. Without one, a plot sorts its triangles
 * from far to near. The walls, the labels and the legend do not go through it.
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public interface Renderer3D {
    /**
     * The pixels of [frame], row by row from the top, as ARGB with straight alpha. They are transparent where no mark is. Null
     * when this renderer can not draw it, and the plot then sorts its triangles.
     */
    public fun render(frame: Frame3D): IntArray?
}

/** What a [Renderer3D] draws: some [shapes] from one side. */
@KitePlotExtensionApi
public class Frame3D internal constructor(
    /** The same object for every frame of one plot, so a renderer can keep what it made of them. */
    public val shapes: Shapes3D,
    /** The size of the picture in pixels. */
    public val width: Int,
    public val height: Int,
    /** The number of pixels for each unit of a point size or a line width. */
    public val pixelScale: Float,
    /** Takes a position to clip space, column by column. Clip space goes from -1 to 1 with y up and z away from the viewer. */
    public val matrix: FloatArray,
    /** The unit vector from the plot to the viewer, where the light is. */
    public val toward: FloatArray,
) {
    /** The way back from clip space to a position, column by column. */
    public val inverse: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val m = Matrix4().fromArray(DoubleArray(16) { matrix[it].toDouble() }, 0).invert().elements
        FloatArray(16) { m[it].toFloat() }
    }

    public companion object {
        /** How far points and lines move toward the viewer in clip space, so a surface that they lie on does not cover them. */
        public const val NEARER: Float = 0.01f
    }
}

/** The marks of a plot. The arrays belong to the plot: do not change them. */
@KitePlotExtensionApi
public class Shapes3D internal constructor(public val meshes: List<Mesh3D>, public val points: List<Points3D>, public val lines: List<Segments3D>, public val volumes: List<Volume3D>)

/** Triangles. [positions] holds x, y and z of each vertex, [colors] its ARGB color and [indices] three vertices for each triangle. */
@KitePlotExtensionApi
public class Mesh3D internal constructor(
    public val positions: FloatArray,
    /** A unit normal for each vertex, or null for a mesh without light. Both sides of a triangle catch the light. */
    public val normals: FloatArray?,
    public val colors: IntArray,
    public val indices: IntArray,
)

/** Round points with a diameter of [size]. */
@KitePlotExtensionApi
public class Points3D internal constructor(public val positions: FloatArray, public val colors: IntArray, public val size: Float)

/** Straight lines with round ends. [positions] holds x, y and z of both ends of each line. */
@KitePlotExtensionApi
public class Segments3D internal constructor(public val positions: FloatArray, public val color: Int, public val width: Float)

/** A cloud in the box from [low] to [high]. A ray through it takes a color and an opacity every [step] and mixes them from near to far. */
@KitePlotExtensionApi
public class Volume3D internal constructor(
    public val low: FloatArray,
    public val high: FloatArray,
    /** The number of nodes along x, y and z. The first and the last ones lie on the faces of the box. */
    public val columns: Int,
    public val rows: Int,
    public val layers: Int,
    /** The place in [colors] of each node from 0 to 1, along x first and then along y. NaN is empty space. */
    public val places: FloatArray,
    /** 256 opaque colors. */
    public val colors: IntArray,
    /** For each color, how much one step covers, from 0 to 1. */
    public val opacities: FloatArray,
    public val step: Float,
)
