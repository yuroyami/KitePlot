/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.json

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.format.PlotLocale
import kotlinx.serialization.json.Json

/**
 * Plots as JSON, for a server, a database or another tool.
 *
 * Only a plot that names its data by column can be written, such as `line(table, x = "day", y = "price")`. A lambda is code, so a plot
 * with one throws a [PlotSpecException] that names the layer. The file holds no data either: a layer names its table, and [read] gets
 * the tables. A setting that has its default is not in the file.
 *
 * The file starts with the [VERSION] of the format, and [read] takes every version up to this one. The JSON Schema of the format is in
 * the documentation.
 */
@ExperimentalKitePlotApi
public object PlotJson {
    /** The version of the format that [write] writes. */
    public const val VERSION: Int = 1

    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /**
     * [spec] as JSON. [tables] gives the name of each table in it. A plot with one table needs no name: the table is then `"data"`.
     * A locale is written as its language tag only. The file is indented when [indent] is true.
     */
    public fun write(spec: PlotSpec, tables: Map<String, DataTable> = emptyMap(), indent: Boolean = true): String {
        val tree = JsonWriter(tables).plot(spec)
        return if (indent) pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), tree) else tree.toString()
    }

    /**
     * The plot of [json] over [tables], by the names that the file uses. [locales] gives the locale for a language tag in the file, such as
     * the locales of `kiteplot-locale-cldr`. Throws a [PlotSpecException] that says where the file is wrong, also for a setting that this
     * version does not know.
     */
    public fun read(json: String, tables: Map<String, DataTable>, locales: (tag: String) -> PlotLocale? = { null }): PlotSpec = JsonReader(tables, locales).plot(json)

    /** [read] for a plot with one table, whatever name it has in the file. */
    public fun read(json: String, table: DataTable): PlotSpec = JsonReader(AnyName(table), { null }).plot(json)

    private class AnyName(private val table: DataTable) : AbstractMap<String, DataTable>() {
        override val entries: Set<Map.Entry<String, DataTable>> get() = emptySet()
        override fun get(key: String): DataTable = table
    }
}
