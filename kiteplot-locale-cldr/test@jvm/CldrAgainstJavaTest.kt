/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.locale

import io.github.yuroyami.kiteplot.format.NumberFormat
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The JDK has the same data. Another JDK than 25 has another version of the CLDR, so these tests do nothing there. */
class CldrAgainstJavaTest {
    private val isJdk25 = System.getProperty("java.specification.version") == "25"
    private fun plain(s: String) = s.filter { it !in "\u200e\u200f\u061c" }

    @Test
    fun theNumbersAndDatesAgreeWithJava() {
        if (!isJdk25) return
        val differ = ArrayList<String>()
        val languages = cldrLocaleTags.filter { '-' !in it }.toSet()
        val all = Locale.getAvailableLocales().filter { it.language in languages && it.variant.isEmpty() && !it.hasExtensions() }.map { it.toLanguageTag() }
        assertTrue(all.size > 400, "${all.size}")
        for (tag in all + all.map { "$it-u-nu-latn" }) {
            val javaLocale = Locale.forLanguageTag(tag)
            val ours = cldrLocale(tag)!!
            val number = java.text.NumberFormat.getNumberInstance(javaLocale).format(1234567.5)
            val mine = NumberFormat.fixed(symbols = ours.numbers).format(1234567.5)
            // Java has no groups of two digits.
            if (!ours.numbers.groupsByTwo && plain(number) != plain(mine)) differ += "$tag: java '$number', ours '$mine'"
            for (month in 1..12) {
                val date = LocalDate.of(2026, month, 9)
                val theirs = DateTimeFormatter.ofPattern(ours.calendar.date, javaLocale).withDecimalStyle(DecimalStyle.STANDARD).format(date)
                val order = java.time.format.DateTimeFormatterBuilder::class.java
                    .getMethod("getLocalizedDateTimePattern", String::class.java, java.time.chrono.Chronology::class.java, Locale::class.java)
                    .invoke(null, "yMMMd", java.time.chrono.IsoChronology.INSTANCE, javaLocale)
                if (order != ours.calendar.date) differ += "$tag: java '$order', ours '${ours.calendar.date}'"
                val alone = java.time.Month.of(month).getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, javaLocale).trim()
                if (alone != ours.calendar.standaloneMonths[month - 1]) differ += "$tag: java '$alone', ours '${ours.calendar.standaloneMonths[month - 1]}'"
                val name = ours.calendar.shortMonths[month - 1]
                if ("MMM" in ours.calendar.date && name !in theirs) differ += "$tag: java '$theirs' has no '$name'"
            }
        }
        assertEquals("", differ.joinToString("\n"))
    }

    @Test
    fun theTableIsTheOutputOfItsGenerator() {
        if (!isJdk25) return
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "tools/GenLocales.java").exists() }
        val run = ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-Dstdout.encoding=UTF-8", "tools/GenLocales.java").directory(root)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val fresh = run.inputStream.readBytes().decodeToString()
        assertTrue(run.waitFor() == 0 && fresh == File(root, "kiteplot-locale-cldr/src/Table.kt").readText(), "run tools/GenLocales.java again")
    }
}
