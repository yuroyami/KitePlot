/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.export.video

import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.render.raster.PlotAnimation
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/** On every platform, which also shows that the encoders are linked in. */
class Mp4BytesTest {
    private fun bars(vararg totals: Double) = plot { bar(totals.toList().mapIndexed { i, v -> "ABC"[i].toString() to v }, x = { it.first }, y = { it.second }) }

    @Test
    fun theSameAnimationGivesTheSameBytes() {
        val moving = PlotAnimation.between(listOf(bars(1.0, 5.0, 3.0), bars(4.0, 2.0, 6.0)), 160f, 100f, holdMillis = 400, moveMillis = 200)
        // Mobile builds have no VP9 encoder.
        for (f in listOf(VideoFormat.Vp9, VideoFormat.Mpeg4)) if (f == VideoFormat.Mpeg4 || f.isAvailable) {
            val bytes = moving.toMp4(f)
            assertContentEquals(bytes, moving.toMp4(f), "$f")
            assertTrue(bytes.decodeToString(4, 8) == "ftyp" && bytes.size > 1000, "$f")
        }
    }
}
