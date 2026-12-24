/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.format.Decimal
import kotlin.test.Test
import kotlin.test.assertEquals

class DigitCountTest {
    @Test
    fun theCountIsTheLengthOfTheDigits() {
        var m = 1L
        repeat(19) {
            for (v in listOf(m, -m, m - 1, m + 1, m * 9 / 7)) Decimal.of(v).let { d -> assertEquals(d.digits.length, d.digitCount, "$v") }
            if (m < Long.MAX_VALUE / 10) m *= 10
        }
        for (v in listOf(0L, Long.MAX_VALUE, -Long.MAX_VALUE)) Decimal.of(v).let { d -> assertEquals(d.digits.length, d.digitCount, "$v") }
    }
}
