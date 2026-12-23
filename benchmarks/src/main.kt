/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.benchmarks

/** Prints the table of `BENCHMARKS.md`, or only the scenarios that have [args] in their name. Run it with no other work on the machine. */
fun main(args: Array<String>) {
    println("| Work | Time for one frame | New objects for one frame |")
    println("|---|---|---|")
    for (scenario in scenarios().filter { s -> args.isEmpty() || args.any { it in s.name } }) {
        val cost = measure(scenario)
        println("| ${scenario.name.replaceFirstChar { it.uppercase() }} | ${"%.2f".format(java.util.Locale.ROOT, cost.millis)} ms | ${cost.bytes / 1024} KB |")
    }
}
