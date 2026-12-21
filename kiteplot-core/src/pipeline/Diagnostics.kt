/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

/** Why a value was not drawn. */
public enum class DropReason(internal val text: String) {
    /** The value was null or NaN. */
    Missing("missing"),

    /** The value was infinite. */
    Infinite("infinite"),

    /** The scale can not show the value, for example zero or less on a log scale. */
    OutOfScale("outside what the scale can show"),

    /** The value had the wrong type for the channel. */
    WrongType("of the wrong type"),

    /** The value was outside fixed axis limits. */
    OutOfLimits("outside the axis limits"),
}

/** Values that one layer did not draw for one reason. */
public class DroppedValues(public val layer: String, public val channel: String, public val reason: DropReason, public val count: Int) {
    override fun toString(): String = "$count ${reason.text} ${if (count == 1) "value" else "values"} in '$layer' ($channel)"
}

/**
 * What the pipeline did not draw, and why. A plot never drops a value without a report: a callback receives the
 * diagnostics, and the accessibility summary mentions them.
 */
public class PlotDiagnostics(
    public val dropped: List<DroppedValues>,
    /** Problems that drew nothing wrong in the data, such as an unknown command in a math label. */
    public val warnings: List<String> = emptyList(),
) {
    /** The number of values that were not drawn. */
    public val droppedCount: Int get() = dropped.sumOf { it.count }

    /** A short sentence for readers, for example "3 missing values not shown". Null when nothing was dropped. */
    public fun summary(): String? {
        if (dropped.isEmpty()) return null
        val byReason = dropped.groupBy { it.reason }.map { (reason, list) ->
            val n = list.sumOf { it.count }
            "$n ${reason.text} ${if (n == 1) "value" else "values"}"
        }
        return byReason.joinToString(", ") + " not shown"
    }

    override fun toString(): String = summary() ?: "PlotDiagnostics(none)"

    public companion object {
        public val None: PlotDiagnostics = PlotDiagnostics(emptyList())
    }
}

internal class DiagnosticsCollector {
    private val counts = LinkedHashMap<Triple<String, String, DropReason>, Int>()
    private val warnings = ArrayList<String>()

    fun warn(text: String) {
        if (text !in warnings) warnings += text
    }

    fun add(layer: String, channel: String, reason: DropReason, count: Int = 1) {
        if (count <= 0) return
        val key = Triple(layer, channel, reason)
        counts[key] = (counts[key] ?: 0) + count
    }

    fun build(): PlotDiagnostics =
        if (counts.isEmpty() && warnings.isEmpty()) PlotDiagnostics.None
        else PlotDiagnostics(counts.map { (k, n) -> DroppedValues(k.first, k.second, k.third, n) }, warnings.toList())
}
