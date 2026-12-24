/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.three

/** Numbers in a box of [columns] by [rows] by [layers] nodes, for a volume. [values] goes along the columns first, then the rows. */
public class ValueCube(public val columns: Int, public val rows: Int, public val layers: Int, internal val values: FloatArray) {
    init {
        require(columns > 1 && rows > 1 && layers > 1) { "a cube needs at least two nodes in each direction, got $columns × $rows × $layers" }
        require(values.size == columns * rows * layers) { "values must hold $columns × $rows × $layers numbers, got ${values.size}" }
    }

    public operator fun get(column: Int, row: Int, layer: Int): Float = values[(layer * rows + row) * columns + column]

    override fun toString(): String = "ValueCube($columns × $rows × $layers)"

    public companion object {
        /** A cube with the value [f] (column, row, layer) at each node. */
        public inline fun of(columns: Int, rows: Int, layers: Int, f: (column: Int, row: Int, layer: Int) -> Number): ValueCube {
            val v = FloatArray(columns * rows * layers)
            var i = 0
            for (l in 0 until layers) for (r in 0 until rows) for (c in 0 until columns) v[i++] = f(c, r, l).toFloat()
            return ValueCube(columns, rows, layers, v)
        }
    }
}
