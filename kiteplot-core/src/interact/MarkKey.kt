/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

/**
 * Names one mark of a plot: the [series] it belongs to, which is the name of its layer, and its [id] in it. The
 * id is what `key { }` of the layer gives, or the row number.
 */
public class MarkKey(public val series: String, public val id: String) {
    /** The mark of row [row], in a series without `key { }`. */
    public constructor(series: String, row: Int) : this(series, row.toString())

    public companion object {
        /** A [series] that stands for all of them. A selection with it covers the mark with the id in each series, for plots that share a selection. */
        public const val ANY_SERIES: String = "*"
    }

    override fun equals(other: Any?): Boolean = other is MarkKey && other.series == series && other.id == id
    override fun hashCode(): Int = series.hashCode() * 31 + id.hashCode()
    override fun toString(): String = "$series#$id"
}
