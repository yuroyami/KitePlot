/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scene

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.format.Decimal
import io.github.yuroyami.kiteplot.format.NumberFormat

// Writes the stable text form of a scene. Numbers go through Decimal, because Float.toString differs between
// the JVM and JavaScript ("1.0" against "1").
@OptIn(ExperimentalKitePlotApi::class)
internal object SceneDump {
    fun write(scene: Scene, maxAnchors: Int): String = buildString {
        append("scene ").append(n(scene.width)).append('x').append(n(scene.height)).append('\n')
        for (layer in scene.layers) {
            append("layer ").append(layer.id)
            layer.clip?.let { append(" clip=").append(clip(it)) }
            if (!layer.transform.isIdentity) append(" transform=").append(transform(layer.transform))
            if (layer.opacity != 1f) append(" opacity=").append(n(layer.opacity))
            if (layer.blend != BlendMode.Normal) append(" blend=").append(layer.blend.name)
            if (layer.volatile) append(" volatile")
            append(" version=").append(layer.version).append('\n')
            items(layer.items, "  ", maxAnchors)
        }
    }

    private fun StringBuilder.items(items: List<SceneItem>, indent: String, maxAnchors: Int) {
        var anchors = 0
        for (item in items) {
            if (item is SemanticAnchor && ++anchors > maxAnchors) continue
            append(indent)
            when (item) {
                is PathItem -> {
                    append("path verbs=").append(item.path.size)
                    item.path.bounds()?.let { append(" bounds=").append(rect(it)) }
                    item.fill?.let { append(" fill=").append(fill(it)) }
                    item.stroke?.let { append(" stroke=").append(stroke(it)) }
                }
                is PolylineBatch -> append("polylines lines=").append(item.lineCount).append(" points=").append(item.pointCount)
                    .append(bounds(item.points, item.pointCount * 2)).append(" stroke=").append(stroke(item.stroke))
                is GradientPolyline -> append("gradient-line points=").append(item.colors.size).append(bounds(item.points))
                    .append(" width=").append(n(item.width)).append(" colors=").append(colors(item.colors))
                is PointBatch -> {
                    append("points shape=").append(item.shape.name).append(" count=").append(item.count)
                        .append(bounds(item.points, item.count * 2)).append(" sizes=").append(range(item.sizes, item.count))
                        .append(" fills=").append(colors(item.fills, item.count))
                    item.stroke?.let { append(" stroke=").append(stroke(it)) }
                }
                is RectBatch -> {
                    append("rects count=").append(item.count).append(bounds4(item.rects, item.count * 4)).append(" fills=").append(colors(item.fills, item.count))
                    item.radii?.let { append(" radii=").append(range(it, item.count)) }
                    item.stroke?.let { append(" stroke=").append(stroke(it)) }
                    if (item.isCrisp) append(" crisp")
                }
                is TriangleMesh -> append("mesh triangles=").append(item.triangleCount).append(bounds(item.vertices))
                    .append(" colors=").append(colors(item.colors))
                is RasterImage -> append("image ").append(item.pixelWidth).append('x').append(item.pixelHeight)
                    .append(" into=").append(rect(item.destination)).append(if (item.smooth) " smooth" else "")
                is TextRun -> {
                    append("text \"").append(item.text).append("\" at=").append(n(item.x)).append(',').append(n(item.y))
                        .append(" align=").append(item.align.name).append(" width=").append(n(item.metrics.width)).append(" size=").append(n(item.style.size))
                        .append(" color=").append(item.style.color.toHex())
                    if (item.style.weight != FontWeight.Normal) append(" weight=").append(item.style.weight.value)
                    if (item.rotation != 0f) append(" rotation=").append(n(item.rotation))
                }
                is Group -> {
                    append("group items=").append(item.items.size)
                    item.clip?.let { append(" clip=").append(clip(it)) }
                    if (!item.transform.isIdentity) append(" transform=").append(transform(item.transform))
                    if (item.opacity != 1f) append(" opacity=").append(n(item.opacity))
                    append('\n')
                    items(item.items, "$indent  ", maxAnchors)
                    continue
                }
                is SemanticAnchor -> append("anchor role=").append(item.role).append(" label=\"").append(item.label)
                    .append("\" bounds=").append(rect(item.bounds))
            }
            append('\n')
        }
        if (anchors > maxAnchors) append(indent).append("anchors +").append(anchors - maxAnchors).append('\n')
    }

    // Two decimals are enough to see a real change and hide float noise.
    fun n(v: Float): String = if (v.isFinite()) NumberFormat.plain(Decimal.rounded(v.toDouble(), 2)) else v.toString()

    private fun rect(r: SceneRect) = "[${n(r.left)},${n(r.top)},${n(r.right)},${n(r.bottom)}]"

    private fun clip(c: Clip): String = when (c) {
        is Clip.Rect -> rect(c.rect)
        is Clip.Shape -> "path(verbs=${c.path.size}${c.path.bounds()?.let { " bounds=" + rect(it) } ?: ""})"
    }

    private fun fill(f: Fill): String = when (f) {
        is Fill.Solid -> f.color.toHex()
        is Fill.LinearGradient -> "gradient(${n(f.x0)},${n(f.y0)} to ${n(f.x1)},${n(f.y1)}: " +
            f.colors.indices.joinToString(",") { PlotColor(f.colors[it]).toHex() + "@" + n(f.offsets[it]) } + ")"
    }

    private fun transform(t: Transform) = listOf(t.a, t.b, t.c, t.d, t.e, t.f).joinToString(",", "(", ")") { n(it) }

    private fun stroke(s: Stroke): String = buildString {
        append(s.color.toHex()).append(" w=").append(n(s.width))
        if (s.cap != LineCap.Butt) append(" cap=").append(s.cap.name)
        s.dash?.let { d -> append(" dash=").append(d.joinToString(",") { n(it) }) }
    }

    private fun bounds(xy: FloatArray, size: Int = xy.size): String {
        if (size == 0) return ""
        var l = Float.POSITIVE_INFINITY; var t = Float.POSITIVE_INFINITY
        var r = Float.NEGATIVE_INFINITY; var b = Float.NEGATIVE_INFINITY
        for (i in 0 until size step 2) {
            l = minOf(l, xy[i]); r = maxOf(r, xy[i]); t = minOf(t, xy[i + 1]); b = maxOf(b, xy[i + 1])
        }
        return " bounds=" + rect(SceneRect(l, t, r, b))
    }

    private fun bounds4(rects: FloatArray, size: Int): String {
        if (size == 0) return ""
        var l = Float.POSITIVE_INFINITY; var t = Float.POSITIVE_INFINITY
        var r = Float.NEGATIVE_INFINITY; var b = Float.NEGATIVE_INFINITY
        for (i in 0 until size step 4) {
            l = minOf(l, rects[i], rects[i + 2]); r = maxOf(r, rects[i], rects[i + 2])
            t = minOf(t, rects[i + 1], rects[i + 3]); b = maxOf(b, rects[i + 1], rects[i + 3])
        }
        return " bounds=" + rect(SceneRect(l, t, r, b))
    }

    private fun range(v: FloatArray, count: Int): String =
        if (v.size == 1) n(v[0]) else v.copyOf(count).let { "${n(it.min())}..${n(it.max())}" }

    // Up to four distinct colors in order, then a count of the rest.
    private fun colors(argb: IntArray, count: Int = argb.size): String {
        val distinct = argb.take(count.coerceAtLeast(1)).distinct()
        val shown = distinct.take(4).joinToString(",") { PlotColor(it).toHex() }
        return if (distinct.size > 4) "$shown+${distinct.size - 4}" else shown
    }
}
