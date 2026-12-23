/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.locale

import io.github.yuroyami.kiteplot.format.CalendarNames
import io.github.yuroyami.kiteplot.format.NumberSymbols
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.ShortForm

/** The languages and regions that [cldrLocale] has data for. A region that is not here has the same data as the nearest tag that is. */
public val cldrLocaleTags: List<String> by lazy { ROWS.keys.filter { "-u-" !in it } }

/**
 * The number marks, digits, month names and date order of the language [tag], such as "de" or "pt-BR". They are the same on every
 * platform. The result is null for a language that is not in [cldrLocaleTags], and a plot with a null locale follows its host.
 *
 * A tag can choose the digits: "ar-EG-u-nu-latn" writes 0 to 9.
 */
public fun cldrLocale(tag: String): PlotLocale? {
    val name = tag.replace('_', '-').substringBefore("-u-")
    val row = nearest(name) ?: return null
    val digits = tag.replace('_', '-').lowercase().substringAfter("-u-", "").substringAfter("nu-", "").substringBefore('-')
    val p = (if (digits == "latn") ROWS["$row-u-nu-latn"] else null) ?: ROWS.getValue(row)
    val zero = ZEROS[digits] ?: p[5][0]
    return PlotLocale(
        tag,
        NumberSymbols(
            decimal = p[1], group = p[2], minus = p[3], percent = p[4],
            digits = CharArray(10) { zero + it }.concatToString(),
            shortForms = ShortForm.of(name),
            currency = p[10],
            groupsByTwo = p[11] == "2",
        ),
        CalendarNames(p[6].split(';'), p[7], p[8], p[9], p[12].ifEmpty { p[6] }.split(';')),
    )
}

private val ROWS: Map<String, List<String>> by lazy { TABLE.map { it.split('|') }.associateBy { it[0] } }

// The first digit of the number systems that a tag can name.
private val ZEROS = mapOf(
    "latn" to '0', "arab" to '\u0660', "arabext" to '\u06f0', "deva" to '\u0966', "beng" to '\u09e6', "guru" to '\u0a66', "gujr" to '\u0ae6',
    "tamldec" to '\u0be6', "telu" to '\u0c66', "knda" to '\u0ce6', "mlym" to '\u0d66', "thai" to '\u0e50', "laoo" to '\u0ed0', "mymr" to '\u1040', "khmr" to '\u17e0',
)

private val OLD_NAMES = mapOf("iw" to "he", "in" to "id", "tl" to "fil")

/** The row for [tag]: its own, the one of its script, the one of a wider region, or the one of its language. tools/GenLocales.java has the same rules. */
private fun nearest(tag: String): String? {
    val parts = tag.split('-')
    val language = parts[0].lowercase().let { OLD_NAMES[it] ?: it }
    val script = parts.drop(1).firstOrNull { it.length == 4 && it[0].isLetter() }?.lowercase()?.replaceFirstChar { it.uppercase() }
    val region = parts.drop(1).firstOrNull { it.length == 2 || it.length == 3 && it.all { c -> c in '0'..'9' } }?.uppercase()
    // The regions that KitePlot has no row for follow a wider region first, as in the CLDR.
    val wider = when {
        region == null -> null
        language == "en" -> "en-001"
        language == "es" && region in LATIN_AMERICA -> "es-419"
        language == "pt" -> "pt-PT"
        else -> null
    }
    val withScript = if (script == null) emptyList() else listOf("$language-$script-$region", "$language-$script")
    return (withScript + listOf("$language-$region", wider, language)).firstOrNull { it in ROWS }
}

private val LATIN_AMERICA = setOf("AR", "BO", "BR", "BZ", "CL", "CO", "CR", "CU", "DO", "EC", "GT", "HN", "MX", "NI", "PA", "PE", "PR", "PY", "SV", "US", "UY", "VE")
