/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Draws 3D marks with a depth buffer in plain Kotlin, so surfaces that cross each other are right on every platform.
 *
 * It keeps its buffers for the next frame. Give each plot its own one, and use it on one thread at a time.
 *
 * @param samples the samples along each edge of a pixel, from 1 to 4. With 2, each pixel takes the mean of four and edges are smooth.
 */
@ExperimentalKitePlotApi
public class SoftwareRenderer3D(private val samples: Int = 2) : Renderer3D {
    init {
        require(samples in 1..4) { "samples must be from 1 to 4, got $samples" }
    }

    private var width = 0
    private var height = 0

    // The colors have premultiplied alpha.
    private var colors = IntArray(0)
    private var depths = FloatArray(0)

    // The screen x, the screen y and the depth of each vertex of one mesh, and its color with light.
    private class Placed(val at: FloatArray, val paint: IntArray)

    override fun render(frame: Frame3D): IntArray {
        width = frame.width * samples
        height = frame.height * samples
        if (colors.size != width * height) {
            colors = IntArray(width * height)
            depths = FloatArray(width * height)
        } else colors.fill(0)
        depths.fill(Float.POSITIVE_INFINITY)
        val shapes = frame.shapes
        val meshes = shapes.meshes.map { Placed(place(frame, it.positions, 0f), light(frame, it)) }
        val points = shapes.points.map { Placed(place(frame, it.positions, Frame3D.NEARER), it.colors) }
        val lines = shapes.lines.map { Placed(place(frame, it.positions, Frame3D.NEARER), IntArray(0)) }
        val zoom = frame.pixelScale * samples / 2
        // See-through shapes wait here, each with its layer and its place in it.
        val later = Waiting()
        meshes.forEachIndexed { m, mesh ->
            val v = shapes.meshes[m].indices
            for (t in v.indices step 3) {
                val a = v[t]; val b = v[t + 1]; val c = v[t + 2]
                if ((mesh.paint[a] and mesh.paint[b] and mesh.paint[c]) ushr 24 == 255) triangle(mesh, a, b, c)
                else later.add(m, t, (mesh.at[a * 3 + 2] + mesh.at[b * 3 + 2] + mesh.at[c * 3 + 2]) / 3)
            }
        }
        points.forEachIndexed { p, layer ->
            for (i in layer.paint.indices) {
                if (layer.paint[i] ushr 24 == 255) capsule(layer.at, i * 3, i * 3, shapes.points[p].size * zoom, layer.paint[i])
                else later.add(meshes.size + p, i, layer.at[i * 3 + 2])
            }
        }
        lines.forEachIndexed { l, layer ->
            val line = shapes.lines[l]
            for (i in layer.at.indices step 6) {
                if (line.color ushr 24 == 255) capsule(layer.at, i, i + 3, line.width * zoom, line.color)
                else later.add(meshes.size + points.size + l, i, (layer.at[i + 2] + layer.at[i + 5]) / 2)
            }
        }
        for (volume in shapes.volumes) cloud(frame, volume)
        later.forEachFromFar { layer, i ->
            val p = layer - meshes.size
            val l = p - points.size
            when {
                p < 0 -> shapes.meshes[layer].indices.let { v -> triangle(meshes[layer], v[i], v[i + 1], v[i + 2]) }
                l < 0 -> capsule(points[p].at, i * 3, i * 3, shapes.points[p].size * zoom, points[p].paint[i])
                else -> capsule(lines[l].at, i, i + 3, shapes.lines[l].width * zoom, shapes.lines[l].color)
            }
        }
        return resolved(frame.width, frame.height)
    }

    private fun place(frame: Frame3D, from: FloatArray, nearer: Float): FloatArray {
        val m = frame.matrix
        val out = FloatArray(from.size)
        for (i in from.indices step 3) {
            val x = from[i]; val y = from[i + 1]; val z = from[i + 2]
            val w = m[3] * x + m[7] * y + m[11] * z + m[15]
            out[i] = ((m[0] * x + m[4] * y + m[8] * z + m[12]) / w + 1) / 2 * width
            out[i + 1] = (1 - (m[1] * x + m[5] * y + m[9] * z + m[13]) / w) / 2 * height
            out[i + 2] = (m[2] * x + m[6] * y + m[10] * z + m[14]) / w - nearer
        }
        return out
    }

    private fun light(frame: Frame3D, mesh: Mesh3D): IntArray {
        val n = mesh.normals ?: return mesh.colors
        val t = frame.toward
        return IntArray(mesh.colors.size) { i ->
            val c = mesh.colors[i]
            val facing = minOf(abs(n[i * 3] * t[0] + n[i * 3 + 1] * t[1] + n[i * 3 + 2] * t[2]), 1f)
            val shine = 0.12f * power30(facing)
            val dim = (0.5f + 0.5f * facing) * (1 - shine)
            fun part(shift: Int) = ((c ushr shift and 255) * dim + 255 * shine + 0.5f).toInt() shl shift
            (c and 0xFF000000.toInt()) or part(16) or part(8) or part(0)
        }
    }

    private fun power30(v: Float): Float {
        val v2 = v * v
        val v4 = v2 * v2
        val v8 = v4 * v4
        return v8 * v8 * v8 * v4 * v2
    }

    /** Fills the samples with their center in the triangle. Two triangles that share an edge share no sample and leave none out. */
    private fun triangle(mesh: Placed, a: Int, b: Int, c: Int) {
        val at = mesh.at
        // From the highest corner to the lowest one, so both triangles of an edge walk it the same way.
        var p = a; var q = b; var r = c
        if (at[q * 3 + 1] < at[p * 3 + 1]) { val s = p; p = q; q = s }
        if (at[r * 3 + 1] < at[q * 3 + 1]) { val s = q; q = r; r = s }
        if (at[q * 3 + 1] < at[p * 3 + 1]) { val s = p; p = q; q = s }
        val px = at[p * 3]; val py = at[p * 3 + 1]; val pz = at[p * 3 + 2]
        val qx = at[q * 3]; val qy = at[q * 3 + 1]
        val rx = at[r * 3]; val ry = at[r * 3 + 1]
        val first = maxOf(ceil(py - 0.5f).toInt(), 0)
        val end = minOf(ceil(ry - 0.5f).toInt(), height)
        if (first >= end) return
        val ux = qx - px; val uy = qy - py
        val vx = rx - px; val vy = ry - py
        val area = ux * vy - uy * vx
        if (area == 0f) return
        val cp = mesh.paint[p]; val cq = mesh.paint[q]; val cr = mesh.paint[r]
        val flat = cp == cq && cq == cr
        val dz1 = at[q * 3 + 2] - pz; val dz2 = at[r * 3 + 2] - pz
        val zx = (dz1 * vy - dz2 * uy) / area; val zy = (dz2 * ux - dz1 * vx) / area
        for (row in first until end) {
            val y = row + 0.5f
            val long = px + (y - py) * (rx - px) / (ry - py)
            val short = if (y < qy) px + (y - py) * (qx - px) / (qy - py) else qx + (y - qy) * (rx - qx) / (ry - qy)
            val from = maxOf(ceil(minOf(long, short) - 0.5f).toInt(), 0)
            val to = minOf(ceil(maxOf(long, short) - 0.5f).toInt(), width)
            for (x in from until to) {
                val dx = x + 0.5f - px
                val z = pz + dx * zx + (y - py) * zy
                val i = row * width + x
                if (z > depths[i]) continue
                if (flat) put(i, z, cp) else {
                    val shareQ = ((dx * vy - (y - py) * vx) / area).coerceIn(0f, 1f)
                    val shareR = ((ux * (y - py) - uy * dx) / area).coerceIn(0f, 1f)
                    val shareP = maxOf(1 - shareQ - shareR, 0f)
                    var mix = 0
                    for (shift in 0..24 step 8) {
                        val v = (cp ushr shift and 255) * shareP + (cq ushr shift and 255) * shareQ + (cr ushr shift and 255) * shareR + 0.5f
                        mix = mix or (minOf(v.toInt(), 255) shl shift)
                    }
                    put(i, z, mix)
                }
            }
        }
    }

    /** A line with round ends between two places in [at], or a circle where both are the same. */
    private fun capsule(at: FloatArray, a: Int, b: Int, radius: Float, color: Int) {
        val ax = at[a]; val ay = at[a + 1]
        val dx = at[b] - ax; val dy = at[b + 1] - ay
        val square = dx * dx + dy * dy
        val first = maxOf(ceil(minOf(ay, ay + dy) - radius - 0.5f).toInt(), 0)
        val end = minOf(floor(maxOf(ay, ay + dy) + radius - 0.5f).toInt() + 1, height)
        val length = sqrt(square)
        val nx = if (length > 0) -dy / length * radius else 0f
        val ny = if (length > 0) dx / length * radius else 0f
        for (row in first until end) {
            val y = row + 0.5f
            var left = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            // The shape has no dents, so its part of the row goes from its leftmost to its rightmost place.
            for (side in 0..1) {
                val cy = y - ay - dy * side
                val h = radius * radius - cy * cy
                if (h >= 0) {
                    val half = sqrt(h)
                    val cx = ax + dx * side
                    if (cx - half < left) left = cx - half
                    if (cx + half > right) right = cx + half
                }
                val sy = ay + (if (side == 0) ny else -ny)
                val t = if (dy != 0f) (y - sy) / dy else -1f
                if (t in 0f..1f) {
                    val x = ax + (if (side == 0) nx else -nx) + dx * t
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
            for (x in maxOf(ceil(left - 0.5f).toInt(), 0)..minOf(floor(right - 0.5f).toInt(), width - 1)) {
                val t = if (square > 0) (((x + 0.5f - ax) * dx + (y - ay) * dy) / square).coerceIn(0f, 1f) else 0f
                val z = at[a + 2] + (at[b + 2] - at[a + 2]) * t
                val i = row * width + x
                if (z <= depths[i]) put(i, z, color)
            }
        }
    }

    // A see-through color goes over the one that is there, and leaves the depth of what is behind.
    private fun put(i: Int, z: Float, color: Int) {
        val alpha = color ushr 24
        if (alpha == 255) {
            depths[i] = z
            colors[i] = color
            return
        }
        val under = colors[i]
        var mix = 0
        for (shift in 0..24 step 8) {
            val over = if (shift == 24) alpha * 255 else (color ushr shift and 255) * alpha
            mix = mix or ((over + (under ushr shift and 255) * (255 - alpha) + 127) / 255 shl shift)
        }
        colors[i] = mix
    }

    // A ray for each pixel, or for each block of two by two when a pixel has one sample.
    private fun cloud(frame: Frame3D, volume: Volume3D) {
        val block = maxOf(samples, 2)
        val ray = Ray(frame.inverse, volume, if (samples == 1) 2 else 1)
        for (top in 0 until height step block) for (left in 0 until width step block) {
            val bottom = minOf(top + block, height)
            val right = minOf(left + block, width)
            var near = Float.POSITIVE_INFINITY
            var far = Float.NEGATIVE_INFINITY
            for (y in top until bottom) for (x in left until right) {
                val z = minOf(depths[y * width + x], 1f)
                near = minOf(near, z); far = maxOf(far, z)
            }
            // At the edge of a solid mark, each sample needs its own ray.
            val isEdge = far - near > 0.02f
            var color = if (isEdge) 0 else ray.color((left + right) * 1f / width - 1, 1 - (top + bottom) * 1f / height, far)
            for (y in top until bottom) for (x in left until right) {
                val i = y * width + x
                if (isEdge) color = ray.color((x + 0.5f) * 2 / width - 1, 1 - (y + 0.5f) * 2 / height, minOf(depths[i], 1f))
                if (color == 0) continue
                val under = colors[i]
                val clear = 255 - (color ushr 24)
                var mix = 0
                for (shift in 0..24 step 8) mix = mix or (minOf((color ushr shift and 255) + ((under ushr shift and 255) * clear + 127) / 255, 255) shl shift)
                colors[i] = mix
            }
        }
    }

    /** Mixes the colors along a line of sight. Each step is [stride] steps of [volume]. */
    private class Ray(private val inverse: FloatArray, private val volume: Volume3D, stride: Int) {
        private val step = volume.step * stride
        private val opacities = if (stride == 1) volume.opacities else FloatArray(256) { 1 - (1 - volume.opacities[it]).pow(stride) }
        private val start = FloatArray(3)
        private val end = FloatArray(3)

        private fun place(x: Float, y: Float, z: Float, out: FloatArray) {
            val m = inverse
            val w = m[3] * x + m[7] * y + m[11] * z + m[15]
            for (k in 0 until 3) out[k] = (m[k] * x + m[4 + k] * y + m[8 + k] * z + m[12 + k]) / w
        }

        /** The color with premultiplied alpha at a place in clip space, in front of what has the depth [z]. */
        fun color(x: Float, y: Float, z: Float): Int {
            place(x, y, -1f, start)
            place(x, y, z, end)
            var from = 0f
            var to = 1f
            for (k in 0 until 3) {
                val way = end[k] - start[k]
                if (abs(way) < 1e-9f) {
                    if (start[k] < volume.low[k] || start[k] > volume.high[k]) return 0
                    continue
                }
                val a = (volume.low[k] - start[k]) / way
                val b = (volume.high[k] - start[k]) / way
                from = maxOf(from, minOf(a, b))
                to = minOf(to, maxOf(a, b))
            }
            if (from >= to) return 0
            val dx = end[0] - start[0]; val dy = end[1] - start[1]; val dz = end[2] - start[2]
            val part = step / sqrt(dx * dx + dy * dy + dz * dz)
            var red = 0f; var green = 0f; var blue = 0f
            var clear = 1f
            var t = from + part / 2
            while (t < to && clear > 0.01f) {
                val share = share(start[0] + dx * t, start[1] + dy * t, start[2] + dz * t)
                t += part
                if (share.isNaN()) continue
                val i = (share * 255 + 0.5f).toInt()
                val cover = opacities[i] * clear
                if (cover <= 0f) continue
                val c = volume.colors[i]
                red += (c ushr 16 and 255) * cover; green += (c ushr 8 and 255) * cover; blue += (c and 255) * cover
                clear -= cover
            }
            fun part(v: Float) = minOf((v + 0.5f).toInt(), 255)
            return (part((1 - clear) * 255) shl 24) or (part(red) shl 16) or (part(green) shl 8) or part(blue)
        }

        private val places = volume.places
        private val row = volume.columns
        private val sheet = volume.columns * volume.rows
        private val nodes = floatArrayOf(volume.columns - 1f, volume.rows - 1f, volume.layers - 1f)
        private val scales = FloatArray(3) { nodes[it] / (volume.high[it] - volume.low[it]) }

        private fun along(v: Float, axis: Int): Float {
            val at = (v - volume.low[axis]) * scales[axis]
            return if (at < 0f) 0f else if (at > nodes[axis]) nodes[axis] else at
        }

        /** The value between the eight nodes around a place. Nodes without a value do not count, and with most of them it is NaN. */
        private fun share(x: Float, y: Float, z: Float): Float {
            val u = along(x, 0); val v = along(y, 1); val w = along(z, 2)
            val c = minOf(u.toInt(), volume.columns - 2); val r = minOf(v.toInt(), volume.rows - 2); val l = minOf(w.toInt(), volume.layers - 2)
            val fu = u - c; val fv = v - r; val fw = w - l
            val at = l * sheet + r * row + c
            val a0 = places[at]; val a1 = places[at + row]; val b0 = places[at + sheet]; val b1 = places[at + sheet + row]
            val a = a0 + (places[at + 1] - a0) * fu; val b = a1 + (places[at + row + 1] - a1) * fu
            val d = b0 + (places[at + sheet + 1] - b0) * fu; val e = b1 + (places[at + sheet + row + 1] - b1) * fu
            val near = a + (b - a) * fv
            val mean = near + (d + (e - d) * fv - near) * fw
            if (!mean.isNaN()) return if (mean > 1f) 1f else if (mean < 0f) 0f else mean
            // At least one node is empty.
            var sum = 0f
            var weight = 0f
            for (corner in 0 until 8) {
                val value = places[at + (corner and 1) + (corner shr 1 and 1) * row + (corner shr 2) * sheet]
                if (value.isNaN()) continue
                val q = (if (corner and 1 == 0) 1 - fu else fu) * (if (corner and 2 == 0) 1 - fv else fv) * (if (corner and 4 == 0) 1 - fw else fw)
                sum += value * q
                weight += q
            }
            return if (weight < 0.5f) Float.NaN else minOf(sum / weight, 1f)
        }
    }

    /** The mean of the samples of each pixel, with straight alpha. */
    private fun resolved(w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var a = 0; var r = 0; var g = 0; var b = 0
            for (sy in 0 until samples) {
                val row = (y * samples + sy) * width + x * samples
                for (i in row until row + samples) {
                    val c = colors[i]
                    a += c ushr 24; r += c ushr 16 and 255; g += c ushr 8 and 255; b += c and 255
                }
            }
            if (a == 0) continue
            val n = samples * samples
            fun straight(v: Int) = minOf((v * 255 + a / 2) / a, 255)
            out[y * w + x] = ((a + n / 2) / n shl 24) or (straight(r) shl 16) or (straight(g) shl 8) or straight(b)
        }
        return out
    }

    /** See-through shapes that are drawn from far to near, over everything solid. */
    private class Waiting {
        private var layers = IntArray(16)
        private var places = IntArray(16)
        private var depths = FloatArray(16)
        private var size = 0

        fun add(layer: Int, place: Int, depth: Float) {
            if (size == layers.size) {
                layers = layers.copyOf(size * 2); places = places.copyOf(size * 2); depths = depths.copyOf(size * 2)
            }
            layers[size] = layer; places[size] = place; depths[size] = depth
            size++
        }

        fun forEachFromFar(draw: (layer: Int, place: Int) -> Unit) {
            // The depth in the high half of a number and the place in the low half sort without objects.
            val order = LongArray(size) { ((-depths[it] * (1 shl 29)).toLong() shl 32) or it.toLong() }
            order.sort()
            for (key in order) { val i = key.toInt(); draw(layers[i], places[i]) }
        }
    }
}
