/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.text

import io.github.yuroyami.kiteplot.KitePlotExtensionApi
import io.github.yuroyami.kiteplot.scene.TextStyle

/**
 * The size of a measured line of text in scene units.
 *
 * [ascent] is the height above the baseline and [descent] the depth below it, both positive.
 * [missingCodePoints] lists the characters that no font could draw.
 */
public class TextMetrics(
    public val width: Float,
    public val ascent: Float,
    public val descent: Float,
    public val missingCodePoints: Set<Int> = emptySet(),
) {
    public val height: Float get() = ascent + descent

    override fun equals(other: Any?): Boolean = other is TextMetrics && other.width == width &&
        other.ascent == ascent && other.descent == descent && other.missingCodePoints == missingCodePoints

    override fun hashCode(): Int = (width.hashCode() * 31 + ascent.hashCode()) * 31 + descent.hashCode()
    override fun toString(): String = "TextMetrics(width=$width, ascent=$ascent, descent=$descent)"
}

/**
 * Measures text. Layout measures every label through one shaper, so labels fit where the backend draws them.
 *
 * On screen, the Compose module gives a shaper that uses Compose text. Headless output uses the shaper of
 * `kiteplot-text`. Tests use [TextShaper.Monospace].
 */
@SubclassOptInRequired(KitePlotExtensionApi::class)
public interface TextShaper {
    /** Measures one line of [text] in [style]. */
    public fun measure(text: String, style: TextStyle): TextMetrics

    public companion object {
        /**
         * A shaper for tests and for servers with no fonts: every character is 0.6 em wide, the ascent is 0.8 em
         * and the descent 0.2 em. Its results are the same on every platform.
         */
        public val Monospace: TextShaper = MonospaceShaper(coverage = null)

        /** Like [Monospace], but characters for which [covers] is false are reported as missing. */
        public fun monospace(covers: (Int) -> Boolean): TextShaper = MonospaceShaper(covers)
    }
}

private class MonospaceShaper(private val coverage: ((Int) -> Boolean)?) : TextShaper {
    override fun measure(text: String, style: TextStyle): TextMetrics {
        var count = 0
        var missing: MutableSet<Int>? = null
        forEachCodePoint(text) { cp ->
            count++
            if (coverage != null && !coverage.invoke(cp)) (missing ?: mutableSetOf<Int>().also { missing = it }).add(cp)
        }
        return TextMetrics(count * 0.6f * style.size, 0.8f * style.size, 0.2f * style.size, missing ?: emptySet())
    }
}

/**
 * Caches the results of another shaper by text and style, so a plot that redraws measures each label once.
 * When the cache holds [capacity] entries, it removes the oldest one.
 */
public class CachingTextShaper(private val shaper: TextShaper, private val capacity: Int = 2048) : TextShaper {
    init {
        require(capacity >= 1) { "capacity must be 1 or more, got $capacity" }
    }

    private class Key(val text: String, val style: TextStyle) {
        override fun equals(other: Any?): Boolean = other is Key && other.text == text && other.style == style
        override fun hashCode(): Int = text.hashCode() * 31 + style.hashCode()
    }

    // LinkedHashMap keeps insertion order on every platform, so the first key is the oldest.
    private val cache = LinkedHashMap<Key, TextMetrics>()
    private val missing = mutableSetOf<Int>()

    /** Every code point that no font could draw, over all measured text. */
    public val missingCodePoints: Set<Int> get() = missing.toSet()

    /** The number of cached results. */
    public val size: Int get() = cache.size

    /** Forgets every result, for example after the fonts changed. */
    public fun clear() {
        cache.clear()
        missing.clear()
    }

    override fun measure(text: String, style: TextStyle): TextMetrics {
        val key = Key(text, style)
        cache[key]?.let { return it }
        val metrics = shaper.measure(text, style)
        missing += metrics.missingCodePoints
        if (cache.size >= capacity) cache.remove(cache.keys.first())
        cache[key] = metrics
        return metrics
    }
}

/** Calls [action] for each Unicode code point of [text]. A lone surrogate counts as its own code point. */
internal inline fun forEachCodePoint(text: String, action: (Int) -> Unit) {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            action(((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00) + 0x10000)
            i += 2
        } else {
            action(c.code)
            i++
        }
    }
}
