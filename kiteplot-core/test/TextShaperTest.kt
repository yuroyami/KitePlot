/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.CachingTextShaper
import io.github.yuroyami.kiteplot.text.TextMetrics
import io.github.yuroyami.kiteplot.text.TextShaper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TextShaperTest {
    private val style = TextStyle(size = 10f)

    @Test
    fun monospaceCountsCodePointsNotChars() {
        assertEquals(6f * 3, TextShaper.Monospace.measure("abc", style).width, 1e-4f)
        // One emoji is two chars but one code point.
        assertEquals(6f, TextShaper.Monospace.measure("\uD83D\uDE00", style).width, 1e-4f)
        assertEquals(10f, TextShaper.Monospace.measure("x", style).height, 1e-4f)
    }

    @Test
    fun anUncoveredCodePointIsReported() {
        val latinOnly = TextShaper.monospace { it < 0x250 }
        val cached = CachingTextShaper(latinOnly)
        cached.measure("Tokyo \u6771\u4eac", style)
        assertEquals(setOf(0x6771, 0x4EAC), cached.missingCodePoints)
    }

    @Test
    fun theCacheMeasuresEachLabelOnce() {
        var calls = 0
        val counting = object : TextShaper {
            override fun measure(text: String, style: TextStyle): TextMetrics {
                calls++
                return TextMetrics(text.length.toFloat(), 1f, 0f)
            }
        }
        val cached = CachingTextShaper(counting, capacity = 2)
        val first = cached.measure("a", style)
        assertSame(first, cached.measure("a", style))
        assertEquals(1, calls)
        cached.measure("b", style)
        cached.measure("c", style)
        assertEquals(2, cached.size)
        // "a" was the oldest, so it was removed and is measured again.
        cached.measure("a", style)
        assertEquals(4, calls)
        // A different style is a different entry.
        cached.measure("a", TextStyle(size = 20f))
        assertEquals(5, calls)
    }
}
