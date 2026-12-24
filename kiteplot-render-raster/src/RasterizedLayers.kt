/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.render.raster

import io.github.yuroyami.kitecanvas.vector.KiteMatrix
import io.github.yuroyami.kitecanvas.vector.RasterSurface
import io.github.yuroyami.kiteplot.scene.BlendMode
import io.github.yuroyami.kiteplot.scene.Clip
import io.github.yuroyami.kiteplot.scene.GradientPolyline
import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.PathItem
import io.github.yuroyami.kiteplot.scene.PointBatch
import io.github.yuroyami.kiteplot.scene.PolylineBatch
import io.github.yuroyami.kiteplot.scene.RasterImage
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.Transform
import io.github.yuroyami.kiteplot.scene.TriangleMesh
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * This scene with its heavy marks as images, for an SVG that stays small and opens fast. Marks of one kind with more than
 * [limit] shapes or line points together turn into one image. Axes, text, labels and lighter marks stay vector, and every
 * mark keeps its place in the drawing order.
 *
 * An image has [dpi] pixels per inch, where one inch is 96 scene units, as in SVG. A scatter of 100,000 points then takes the
 * space of its pixels and not of its points.
 */
public fun Scene.rasterized(dpi: Float = 300f, limit: Int = 5_000): Scene {
    require(dpi > 0f && dpi.isFinite()) { "dpi must be positive, got $dpi" }
    require(limit >= 0) { "limit must be 0 or more, got $limit" }
    val all = SceneRect(0f, 0f, width, height)
    return Scene(
        width, height,
        layers.map { layer ->
            val items = rasterizeItems(layer.items, visible(all, layer.transform, layer.clip), dpi / 96f * layer.transform.size(), limit)
            if (items === layer.items) layer
            else Layer(layer.id, items, layer.clip, layer.transform, layer.opacity, layer.blend, layer.volatile, layer.version)
        },
    )
}

private fun rasterizeItems(items: List<SceneItem>, area: SceneRect, scale: Float, limit: Int): List<SceneItem> {
    val out = ArrayList<SceneItem>(items.size)
    var changed = false
    var i = 0
    while (i < items.size) {
        val item = items[i]
        if (item is Group) {
            val inner = rasterizeItems(item.items, visible(area, item.transform, item.clip), scale * item.transform.size(), limit)
            if (inner !== item.items) changed = true
            out += if (inner === item.items) item else Group(inner, item.transform, item.clip, item.opacity)
            i++
            continue
        }
        // A mark can write many small items, so neighbors of one kind count together.
        var end = i
        var weight = 0L
        while (end < items.size && items[end]::class == item::class) weight += weight(items[end++])
        val run = items.subList(i, end)
        if (weight > limit) {
            image(run, area, scale)?.let { out += it }
            changed = true
        } else {
            out += run
        }
        i = end
    }
    return if (changed) out else items
}

/** The number of shapes or line points that a vector file has to write for this item. */
private fun weight(item: SceneItem): Int = when (item) {
    is PolylineBatch -> item.pointCount
    is GradientPolyline -> item.colors.size
    is PointBatch -> item.count
    is RectBatch -> item.count
    is TriangleMesh -> item.triangleCount
    is PathItem -> item.path.size
    is RasterImage, is TextRun, is SemanticAnchor, is Group -> 0
}

/** The pixels of [items], or null when nothing of them shows. */
private fun image(items: List<SceneItem>, area: SceneRect, scale: Float): RasterImage? {
    if (!(area.width > 0f && area.height > 0f)) return null
    // One free pixel on each side, so the smooth edge of a clipped mark does not fade.
    val left = floor(area.left * scale) - 1
    val top = floor(area.top * scale) - 1
    val w = (ceil(area.right * scale) + 1 - left).toInt()
    val h = (ceil(area.bottom * scale) + 1 - top).toInt()
    val surface = RasterSurface(w, h)
    Painter(surface).group(items, KiteMatrix(scale.toDouble(), 0.0, 0.0, scale.toDouble(), -left.toDouble(), -top.toDouble()), null, 1f, BlendMode.Normal)
    val pixels = surface.toPixelBuffer()
    // Only the part with paint goes into the file.
    var x0 = w; var x1 = -1; var y0 = h; var y1 = -1
    for (y in 0 until h) for (x in 0 until w) if (pixels.argbAt(x, y) ushr 24 != 0) {
        if (x < x0) x0 = x
        if (x > x1) x1 = x
        if (y < y0) y0 = y
        y1 = y
    }
    if (x1 < 0) return null
    val cw = x1 - x0 + 1
    val ch = y1 - y0 + 1
    val argb = IntArray(cw * ch) { pixels.argbAt(x0 + it % cw, y0 + it / cw) }
    val place = SceneRect((left + x0) / scale, (top + y0) / scale, (left + x1 + 1) / scale, (top + y1 + 1) / scale)
    return RasterImage(argb, cw, ch, place, smooth = true)
}

/** The part of [area] that shows inside a [clip] after [t], in the coordinates before [t]. */
private fun visible(area: SceneRect, t: Transform, clip: Clip?): SceneRect {
    val det = t.a * t.d - t.b * t.c
    if (abs(det) < 1e-12f) return SceneRect(0f, 0f, 0f, 0f)
    val back = Transform(t.d / det, -t.b / det, -t.c / det, t.a / det, (t.c * t.f - t.d * t.e) / det, (t.b * t.e - t.a * t.f) / det)
    val local = back.map(area)
    val c = when (clip) {
        null -> return local
        is Clip.Rect -> clip.rect
        is Clip.Shape -> return local
    }
    return SceneRect(maxOf(local.left, c.left), maxOf(local.top, c.top), minOf(local.right, c.right), minOf(local.bottom, c.bottom))
}

private fun Transform.size(): Float = maxOf(hypot(a, b), hypot(c, d))
