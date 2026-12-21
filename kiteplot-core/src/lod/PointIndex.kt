/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.lod

/**
 * A packed Hilbert R-tree over points: it finds the points inside a box without a look at every point.
 *
 * The points are sorted along a Hilbert curve, so points that are near each other in the plane are near each
 * other in the order. Each node holds the bounding box of [NODE_SIZE] entries of the level below. The tree is
 * built once and does not change. NaN and infinite points are left out.
 */
public class PointIndex(xs: DoubleArray, ys: DoubleArray) {
    /** The number of points in the index. */
    public val size: Int

    // The row of each point and its coordinates, in Hilbert order.
    private val ids: IntArray
    private val px: DoubleArray
    private val py: DoubleArray

    // levels[0] boxes each cover NODE_SIZE points; levels[k] boxes cover NODE_SIZE boxes of levels[k - 1].
    private val levels = ArrayList<DoubleArray>()

    init {
        require(xs.size == ys.size) { "x and y must have the same size, got ${xs.size} and ${ys.size}" }
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        var n = 0
        for (i in xs.indices) {
            val x = xs[i]
            val y = ys[i]
            if (!x.isFinite() || !y.isFinite()) continue
            n++
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        size = n
        // Sort keys: the Hilbert value in the high 32 bits and the row in the low 32 bits.
        val keys = LongArray(n)
        val sx = if (maxX > minX) 65535.0 / (maxX - minX) else 0.0
        val sy = if (maxY > minY) 65535.0 / (maxY - minY) else 0.0
        var k = 0
        for (i in xs.indices) {
            val x = xs[i]
            val y = ys[i]
            if (!x.isFinite() || !y.isFinite()) continue
            val h = hilbert(((x - minX) * sx).toInt(), ((y - minY) * sy).toInt()).toLong() and 0xFFFFFFFFL
            keys[k++] = (h shl 32) or i.toLong()
        }
        keys.sort()
        ids = IntArray(n) { keys[it].toInt() }
        px = DoubleArray(n) { xs[ids[it]] }
        py = DoubleArray(n) { ys[ids[it]] }

        var count = (n + NODE_SIZE - 1) / NODE_SIZE
        var below: DoubleArray? = null
        while (count > 0) {
            val boxes = DoubleArray(count * 4)
            for (b in 0 until count) {
                var x0 = Double.POSITIVE_INFINITY
                var y0 = Double.POSITIVE_INFINITY
                var x1 = Double.NEGATIVE_INFINITY
                var y1 = Double.NEGATIVE_INFINITY
                val from = b * NODE_SIZE
                if (below == null) {
                    for (j in from until minOf(n, from + NODE_SIZE)) {
                        if (px[j] < x0) x0 = px[j]
                        if (px[j] > x1) x1 = px[j]
                        if (py[j] < y0) y0 = py[j]
                        if (py[j] > y1) y1 = py[j]
                    }
                } else {
                    for (j in from until minOf(below.size / 4, from + NODE_SIZE)) {
                        if (below[j * 4] < x0) x0 = below[j * 4]
                        if (below[j * 4 + 1] < y0) y0 = below[j * 4 + 1]
                        if (below[j * 4 + 2] > x1) x1 = below[j * 4 + 2]
                        if (below[j * 4 + 3] > y1) y1 = below[j * 4 + 3]
                    }
                }
                boxes[b * 4] = x0; boxes[b * 4 + 1] = y0; boxes[b * 4 + 2] = x1; boxes[b * 4 + 3] = y1
            }
            levels += boxes
            below = boxes
            if (count == 1) break
            count = (count + NODE_SIZE - 1) / NODE_SIZE
        }
    }

    /** The rows of the points inside the box, edges included, in no set order. */
    public fun query(minX: Double, minY: Double, maxX: Double, maxY: Double): IntArray {
        val out = IntList()
        if (size == 0) return IntArray(0)
        // A stack of (level, node) pairs, from the top level down.
        var stack = IntArray(64)
        var top = 0
        val last = levels.size - 1
        for (j in 0 until levels[last].size / 4) { stack[top++] = last; stack[top++] = j }
        while (top > 0) {
            val node = stack[--top]
            val level = stack[--top]
            val b = levels[level]
            if (b[node * 4] > maxX || b[node * 4 + 2] < minX || b[node * 4 + 1] > maxY || b[node * 4 + 3] < minY) continue
            val from = node * NODE_SIZE
            if (level == 0) {
                for (j in from until minOf(size, from + NODE_SIZE)) {
                    val x = px[j]
                    val y = py[j]
                    if (x in minX..maxX && y in minY..maxY) out.add(ids[j])
                }
            } else {
                val children = levels[level - 1].size / 4
                for (j in from until minOf(children, from + NODE_SIZE)) {
                    if (top + 2 > stack.size) stack = stack.copyOf(stack.size * 2)
                    stack[top++] = level - 1
                    stack[top++] = j
                }
            }
        }
        return out.toArray()
    }

    // A growable list of ints with no boxing.
    private class IntList {
        private var data = IntArray(16)
        var size: Int = 0
            private set

        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }

        fun toArray(): IntArray = data.copyOf(size)
    }

    public companion object {
        /** The number of entries in each node. */
        public const val NODE_SIZE: Int = 16

        // The position of (x, y) on a Hilbert curve over a 65,536 by 65,536 grid (Warren, Hacker's Delight).
        internal fun hilbert(x: Int, y: Int): Int {
            var a = x xor y
            var b = 0xFFFF xor a
            var c = 0xFFFF xor (x or y)
            var d = x and (y xor 0xFFFF)
            var aa = a or (b ushr 1)
            var bb = (a ushr 1) xor a
            var cc = ((c ushr 1) xor (b and (d ushr 1))) xor c
            var dd = ((a and (c ushr 1)) xor (d ushr 1)) xor d

            a = aa; b = bb; c = cc; d = dd
            aa = (a and (a ushr 2)) xor (b and (b ushr 2))
            bb = (a and (b ushr 2)) xor (b and ((a xor b) ushr 2))
            cc = cc xor ((a and (c ushr 2)) xor (b and (d ushr 2)))
            dd = dd xor ((b and (c ushr 2)) xor ((a xor b) and (d ushr 2)))

            a = aa; b = bb; c = cc; d = dd
            aa = (a and (a ushr 4)) xor (b and (b ushr 4))
            bb = (a and (b ushr 4)) xor (b and ((a xor b) ushr 4))
            cc = cc xor ((a and (c ushr 4)) xor (b and (d ushr 4)))
            dd = dd xor ((b and (c ushr 4)) xor ((a xor b) and (d ushr 4)))

            a = aa; b = bb; c = cc; d = dd
            cc = cc xor ((a and (c ushr 8)) xor (b and (d ushr 8)))
            dd = dd xor ((b and (c ushr 8)) xor ((a xor b) and (d ushr 8)))

            a = cc xor (cc ushr 1)
            b = dd xor (dd ushr 1)
            var i0 = x xor y
            var i1 = b or (0xFFFF xor (i0 or a))
            i0 = spread(i0)
            i1 = spread(i1)
            return (i1 shl 1) or i0
        }

        private fun spread(v: Int): Int {
            var r = v and 0xFFFF
            r = (r or (r shl 8)) and 0x00FF00FF
            r = (r or (r shl 4)) and 0x0F0F0F0F
            r = (r or (r shl 2)) and 0x33333333
            r = (r or (r shl 1)) and 0x55555555
            return r
        }
    }
}
