/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.hierarchy

import io.github.yuroyami.kiteplot.FigureSpec
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.figure
import io.github.yuroyami.kiteplot.format.NumberFormat
import io.github.yuroyami.kiteplot.Share
import io.github.yuroyami.kiteplot.tile

/**
 * A heatmap of [values] with a dendrogram on its left and above it. Rows that are alike stand together, and so do columns, so
 * groups show as blocks of one color.
 *
 * Each item of [values] is a row, with one finite number for each of [columnNames]. [linkage] measures how far apart two groups
 * are. [colormap] gives the colors, and [center] is the value of its middle color, such as 0 for values with two signs.
 * With [clusterColumns] set to false, the columns keep their order, as for steps in time.
 */
public fun clusteredHeatmap(
    values: List<DoubleArray>, rowNames: List<String>, columnNames: List<String>, linkage: Linkage = Linkage.Average, title: CharSequence? = null,
    colormap: Colormap? = null, center: Double? = null, clusterColumns: Boolean = true,
): FigureSpec {
    require(values.size >= 2 && columnNames.size >= 2) { "a clustered heatmap needs 2 rows and 2 columns or more, got ${values.size} and ${columnNames.size}" }
    require(rowNames.size == values.size) { "a clustered heatmap needs a name for each row, got ${values.size} rows and ${rowNames.size} names" }
    values.forEachIndexed { i, row ->
        require(row.size == columnNames.size) { "row $i has ${row.size} values, but there are ${columnNames.size} columns" }
        require(row.all { it.isFinite() }) { "row $i has a missing value, and a distance needs all of them" }
    }
    val rowTree = cluster(distances(values), linkage)
    val columnTree = if (clusterColumns) cluster(distances(columnNames.indices.map { j -> DoubleArray(values.size) { values[it][j] } }), linkage) else null
    val rows = rowTree.rows
    val columns = columnTree?.rows ?: columnNames.indices.toList()

    class Cell(val x: Int, val y: Int) {
        val value = values[rows[y]][columns[x]]
    }

    val cells = List(rows.size * columns.size) { Cell(it % columns.size, it / columns.size) }
    val top = if (columnTree != null) 1 else 0
    val colors = colormap ?: if (center != null) Colormap.RdBu else null
    val number = NumberFormat.significant(4)
    fun reach(tree: Cluster) = if (tree.height > 0) tree.height * 1.04 else 1.0
    return figure(1 + top, 2) {
        this.title = title
        gap = 4f
        // The trees move with the matrix when it zooms.
        shareX = Share.Column
        shareY = Share.Row
        widths(1f, 4f)
        if (columnTree != null) {
            heights(1f, 4f)
            panel(0, 1) {
                xAxis { limits(-0.5, columns.size - 0.5); hide() }
                yAxis { limits(0.0, reach(columnTree)); hide() }
                joins(columnTree, sideways = false) {}
            }
        }
        panel(top, 0) {
            // The tree grows to the left, and its first row is at the top.
            xAxis { limits(0.0, reach(rowTree)); reverse(); hide() }
            yAxis { limits(-0.5, rows.size - 0.5); reverse(); hide() }
            joins(rowTree, sideways = true) {}
        }
        panel(top, 1) {
            this.colormap = colors
            if (center != null) colorRange(center = center)
            xAxis { limits(-0.5, columns.size - 0.5); ticks(columns.indices.map { it.toDouble() }, columns.map { columnNames[it] }) }
            yAxis { limits(-0.5, rows.size - 0.5); reverse(); ticks(rows.indices.map { it.toDouble() }, rows.map { rowNames[it] }) }
            tile(cells, x = { it.x }, y = { it.y }, value = { it.value }) {
                describe { "${rowNames[rows[it.y]]}, ${columnNames[columns[it.x]]}: ${number.format(it.value)}" }
            }
        }
    }
}
