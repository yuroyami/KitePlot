/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.data.DataTable
import io.github.yuroyami.kiteplot.json.PlotJson
import io.github.yuroyami.kiteplot.plot

@OptIn(ExperimentalKitePlotApi::class)
// --8<-- [start:write]
fun salesAsJson(sales: DataTable): String {
    val spec = plot {
        title = "Sales by region"
        bar(sales, x = "region", y = "total") { name = "Sales" }
        yAxis { unit("€", prefix = true) }
    }
    return PlotJson.write(spec, tables = mapOf("sales" to sales))
}
// --8<-- [end:write]

/** What [salesAsJson] gives. */
// --8<-- [start:json]
val salesJson = """{
  "kiteplot": 1,
  "title": "Sales by region",
  "y": {
    "unit": {
      "symbol": "€",
      "prefix": true
    }
  },
  "layers": [
    {
      "mark": "bar",
      "name": "Sales",
      "data": "sales",
      "channels": {
        "x": "region",
        "y": "total"
      }
    }
  ]
}"""
// --8<-- [end:json]

@OptIn(ExperimentalKitePlotApi::class)
// --8<-- [start:read]
fun salesFromJson(json: String, sales: DataTable): PlotSpec = PlotJson.read(json, tables = mapOf("sales" to sales))
// --8<-- [end:read]
