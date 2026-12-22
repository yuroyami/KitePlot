/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.pipeline.LayoutEngine
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextAnchor
import io.github.yuroyami.kiteplot.scene.TextRun
import io.github.yuroyami.kiteplot.scene.TextStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Writes labels into lines, as on a contour map: each line gets a gap with its label along the line. */
internal class LineLabels(private val text: LayoutEngine, private val panel: SceneRect) {
    // The center and the radius of each label so far, so no two touch.
    private val placed = ArrayList<FloatArray>()

    /** The labels placed so far. */
    val runs = ArrayList<TextRun>()

    /**
     * [lines] with a gap for [label] in each line that has room. The label takes the straight stretch nearest the
     * middle. A line that is too short, too curved or too near another label stays whole.
     */
    fun cut(lines: Lines, label: String, style: TextStyle): Lines {
        val pts = lines.points
        val starts = lines.startArray()
        val th = text.h(label, style)
        val gap = text.w(label, style) + 6f
        val out = Lines()
        for (k in starts.indices) {
            val line = Measured(pts, starts[k], if (k + 1 < starts.size) starts[k + 1] else pts.size / 2)
            val center = place(line, label, style, gap, th)
            if (center == null) {
                line.copy(0f, line.length, out)
            } else {
                line.copy(0f, center - gap / 2, out)
                line.copy(center + gap / 2, line.length, out)
            }
        }
        return out
    }

    // Finds a spot for the label and returns its distance along the line, or null.
    private fun place(line: Measured, label: String, style: TextStyle, gap: Float, th: Float): Float? {
        if (line.length < gap * 2.5f) return null
        val e = FloatArray(4)
        // Centers from the middle outward, in steps of 5% of the line.
        for (step in 0..18) {
            val c = (0.5f + (if (step % 2 == 0) 1 else -1) * ((step + 1) / 2) * 0.05f) * line.length
            if (c - gap / 2 < 0f || c + gap / 2 > line.length) continue
            line.at(c - gap / 2, e, 0)
            line.at(c + gap / 2, e, 2)
            val cx = (e[0] + e[2]) / 2
            val cy = (e[1] + e[3]) / 2
            if (cx - gap / 2 < panel.left || cx + gap / 2 > panel.right || cy - th < panel.top || cy + th > panel.bottom) continue
            // Straight enough: no point of the stretch is farther than a third of the text height from its chord.
            if (line.bend(c - gap / 2, c + gap / 2, e) > th / 3) continue
            val r = gap / 2 + th / 2
            if (placed.any { hypot(it[0] - cx, it[1] - cy) < it[2] + r }) continue
            placed += floatArrayOf(cx, cy, r)
            var angle = (atan2(e[3] - e[1], e[2] - e[0]) * 180.0 / PI).toFloat()
            if (angle > 90f) angle -= 180f
            if (angle <= -90f) angle += 180f
            runs += TextRun(label, cx, cy, style, TextAnchor.Center, rotation = angle)
            return c
        }
        return null
    }

    /** One line of a batch with the distance of each point from its start. */
    private class Measured(private val pts: FloatList, private val from: Int, to: Int) {
        private val m = to - from
        private val s = FloatArray(m)
        val length: Float get() = if (m > 0) s[m - 1] else 0f

        init {
            for (j in 1 until m) s[j] = s[j - 1] + hypot(x(j) - x(j - 1), y(j) - y(j - 1))
        }

        private fun x(j: Int) = pts[2 * (from + j)]
        private fun y(j: Int) = pts[2 * (from + j) + 1]

        /** Writes the point at distance [d] into [out] at [offset]. */
        fun at(d: Float, out: FloatArray, offset: Int) {
            var j = 1
            while (j < m - 1 && s[j] < d) j++
            val span = (s[j] - s[j - 1]).takeIf { it > 0f } ?: 1f
            val f = ((d - s[j - 1]) / span).coerceIn(0f, 1f)
            out[offset] = x(j - 1) + f * (x(j) - x(j - 1))
            out[offset + 1] = y(j - 1) + f * (y(j) - y(j - 1))
        }

        /** The farthest distance of the points between [a] and [b] from the chord between [ends]. */
        fun bend(a: Float, b: Float, ends: FloatArray): Float {
            val dx = ends[2] - ends[0]
            val dy = ends[3] - ends[1]
            val chord = hypot(dx, dy)
            if (chord <= 0f) return Float.MAX_VALUE
            var most = 0f
            for (j in 0 until m) if (s[j] > a && s[j] < b) most = maxOf(most, abs((x(j) - ends[0]) * dy - (y(j) - ends[1]) * dx) / chord)
            return most
        }

        /** Copies the part from distance [a] to [b] into [out]. */
        fun copy(a: Float, b: Float, out: Lines) {
            val part = FloatList()
            val p = FloatArray(2)
            if (a > 0f) { at(a, p, 0); part.add(p[0], p[1]) }
            for (j in 0 until m) if ((s[j] > a && s[j] < b) || (a == 0f && s[j] == 0f) || (b == length && s[j] == length)) part.add(x(j), y(j))
            if (b < length) { at(b, p, 0); part.add(p[0], p[1]) }
            if (part.size < 4) return
            out.start()
            for (j in 0 until part.size step 2) out.points.add(part[j], part[j + 1])
        }
    }
}
