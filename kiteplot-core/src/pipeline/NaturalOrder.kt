/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

/** Compares texts with each run of digits as one number, so "item 9" comes before "item 10". Case counts only between equal texts. */
internal object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (isDigit(a[i]) && isDigit(b[j])) {
                val endA = endOfDigits(a, i)
                val endB = endOfDigits(b, j)
                // A number can be longer than a Long, so the digits compare as text without their leading zeros.
                val x = a.substring(i, endA).trimStart('0')
                val y = b.substring(j, endB).trimStart('0')
                val order = if (x.length != y.length) x.length.compareTo(y.length) else x.compareTo(y)
                if (order != 0) return order
                i = endA
                j = endB
            } else {
                val order = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (order != 0) return order
                i++
                j++
            }
        }
        val rest = (a.length - i).compareTo(b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }

    private fun isDigit(c: Char) = c in '0'..'9'

    private fun endOfDigits(text: String, from: Int): Int {
        var end = from
        while (end < text.length && isDigit(text[end])) end++
        return end
    }
}
