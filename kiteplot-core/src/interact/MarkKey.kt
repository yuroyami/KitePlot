/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

/**
 * Names one mark of a plot: the [series] it belongs to, which is the name of its layer, and its [id] in it. The
 * id is what `key { }` of the layer gives, or the row number.
 */
public class MarkKey(public val series: String, public val id: String) {
    /** The mark of row [row], in a series without `key { }`. */
    public constructor(series: String, row: Int) : this(series, row.toString())

    override fun equals(other: Any?): Boolean = other is MarkKey && other.series == series && other.id == id
    override fun hashCode(): Int = series.hashCode() * 31 + id.hashCode()
    override fun toString(): String = "$series#$id"
}
