/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.scene

/**
 * A vector path: a list of verbs and their points.
 *
 * Build one with [ScenePath.build]. A backend reads it with [forEach], which gives each verb and its points.
 */
public class ScenePath private constructor(private val verbs: ByteArray, private val points: FloatArray) {
    /** One drawing command of a path. */
    public enum class Verb(internal val pointCount: Int) { MoveTo(1), LineTo(1), QuadTo(2), CubicTo(3), Close(0) }

    /** The number of verbs. */
    public val size: Int get() = verbs.size

    /** Calls [action] for each verb with its points as x, y pairs. The array is reused between calls. */
    public fun forEach(action: (verb: Verb, points: FloatArray) -> Unit) {
        val buffer = FloatArray(6)
        var p = 0
        for (v in verbs) {
            val verb = Verb.entries[v.toInt()]
            val n = verb.pointCount * 2
            for (i in 0 until n) buffer[i] = points[p + i]
            p += n
            action(verb, buffer)
        }
    }

    /** The smallest rectangle around every point of the path, control points included. */
    public fun bounds(): SceneRect? {
        if (points.isEmpty()) return null
        var l = Float.POSITIVE_INFINITY
        var t = Float.POSITIVE_INFINITY
        var r = Float.NEGATIVE_INFINITY
        var b = Float.NEGATIVE_INFINITY
        for (i in points.indices step 2) {
            l = minOf(l, points[i]); r = maxOf(r, points[i])
            t = minOf(t, points[i + 1]); b = maxOf(b, points[i + 1])
        }
        return SceneRect(l, t, r, b)
    }

    /** Builds a [ScenePath]. */
    public class Builder {
        private val verbs = ArrayList<Byte>()
        private val points = ArrayList<Float>()

        public fun moveTo(x: Float, y: Float): Builder = add(Verb.MoveTo, x, y)
        public fun lineTo(x: Float, y: Float): Builder = add(Verb.LineTo, x, y)
        public fun quadTo(cx: Float, cy: Float, x: Float, y: Float): Builder = add(Verb.QuadTo, cx, cy, x, y)
        public fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float): Builder =
            add(Verb.CubicTo, c1x, c1y, c2x, c2y, x, y)

        public fun close(): Builder = add(Verb.Close)

        public fun rect(r: SceneRect): Builder =
            moveTo(r.left, r.top).lineTo(r.right, r.top).lineTo(r.right, r.bottom).lineTo(r.left, r.bottom).close()

        public fun circle(cx: Float, cy: Float, radius: Float): Builder {
            // The distance of the control points that makes a quarter of a circle.
            val k = 0.5523f * radius
            return moveTo(cx + radius, cy)
                .cubicTo(cx + radius, cy + k, cx + k, cy + radius, cx, cy + radius)
                .cubicTo(cx - k, cy + radius, cx - radius, cy + k, cx - radius, cy)
                .cubicTo(cx - radius, cy - k, cx - k, cy - radius, cx, cy - radius)
                .cubicTo(cx + k, cy - radius, cx + radius, cy - k, cx + radius, cy)
                .close()
        }

        public fun build(): ScenePath = ScenePath(verbs.toByteArray(), points.toFloatArray())

        private fun add(verb: Verb, vararg p: Float): Builder {
            require(verb == Verb.MoveTo || verbs.isNotEmpty()) { "a path must start with moveTo" }
            verbs += verb.ordinal.toByte()
            p.forEach { points += it }
            return this
        }
    }

    public companion object {
        public fun build(block: Builder.() -> Unit): ScenePath = Builder().apply(block).build()
    }
}
