/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.export.video

import io.github.yuroyami.kiteffmpeg.MediaSource
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.render.raster.PlotAnimation
import io.github.yuroyami.kiteplot.scene.Layer
import io.github.yuroyami.kiteplot.scene.RectBatch
import io.github.yuroyami.kiteplot.scene.Scene
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Mp4Test {
    /** The formats whose encoder is in the library. H.264 comes from the machine, and not every machine has it. */
    private val formats = listOf(VideoFormat.Vp9, VideoFormat.Mpeg4)

    /** A black box that is at [x] on white. */
    private fun box(x: Float, width: Float = 64f) = Scene(width, 32f, listOf(Layer("box", listOf(RectBatch(floatArrayOf(x, 0f, x + 16f, 32f), intArrayOf(PlotColor.Black.argb))))))

    /** The width and height of each picture and its light in the middle row. */
    private fun read(bytes: ByteArray): List<Triple<Int, Int, List<Int>>> {
        val file = File.createTempFile("plot", ".mp4")
        try {
            file.writeBytes(bytes)
            val out = ArrayList<Triple<Int, Int, List<Int>>>()
            MediaSource.open(file.path).use { source ->
                runBlocking {
                    source.decodedFrames(source.streams.single()).collect { frame ->
                        frame.use {
                            val w = it.info.width
                            val h = it.info.height
                            val light = it.copyPlanesToByteArray()
                            out += Triple(w, h, List(w) { x -> light[h / 2 * w + x].toInt() and 0xFF })
                        }
                    }
                }
            }
            return out
        } finally {
            file.delete()
        }
    }

    @Test
    fun everyFrameShowsItsOwnTime() {
        val moving = PlotAnimation(1000, 10) { box(it / 25f) }
        for (f in formats) {
            val frames = read(moving.toMp4(f))
            assertEquals(10, frames.size, "$f")
            for ((i, frame) in frames.withIndex()) {
                // Video range: black is 16 and white is 235.
                val dark = frame.third.indices.filter { frame.third[it] < 126 }
                assertTrue(abs(dark.first() - i * 4) <= 1 && abs(dark.last() - (i * 4 + 15)) <= 1, "$f, frame $i: dark from ${dark.first()} to ${dark.last()}")
                assertTrue(frame.third[dark.first() + 8] < 24 && frame.third[60] > 227, "$f, frame $i: ${frame.third}")
            }
        }
    }

    @Test
    fun theFileCoversTheWholeTimeAtEveryRate() {
        for (rate in listOf(7, 24, 60, 120)) assertEquals(rate, read(PlotAnimation(1000) { box(it / 25f) }.toMp4(VideoFormat.Mpeg4, rate)).size, "$rate frames each second")
        assertEquals(1, frames(1, 25))
        assertEquals(26, frames(1001, 25))
        // The product does not fit in 32 bits.
        assertEquals(257698038, frames(Int.MAX_VALUE, 120))
    }

    @Test
    fun anOddSizeGrowsByOneAndRepeatsTheEdge() {
        val (w, h, row) = read(PlotAnimation(200) { box(47f, width = 63f) }.toMp4(VideoFormat.Mpeg4)).first()
        assertEquals(64 to 32, w to h)
        assertTrue(row.last() < 40, "the new column shows ${row.last()}")
    }

    @Test
    fun aFileOnDiskHasTheSamePicturesAndItsIndexInFront() {
        val moving = PlotAnimation(500, 10) { box(it / 25f) }
        val file = File.createTempFile("plot", ".mp4")
        try {
            moving.writeMp4(file.path, VideoFormat.Vp9)
            val bytes = file.readBytes()
            assertEquals(read(moving.toMp4(VideoFormat.Vp9)), read(bytes))
            val text = bytes.toString(Charsets.ISO_8859_1)
            assertTrue(text.indexOf("moov") in 0 until text.indexOf("mdat"), "a browser has to load the whole file first")
        } finally {
            file.delete()
        }
    }

    @Test
    fun withNoFormatTheFirstOneOfTheMachineIsTaken() {
        assertTrue(formats.all { it.isAvailable })
        assertEquals(3, read(PlotAnimation(300, 10) { box(it / 25f) }.toMp4()).size)
        if (!VideoFormat.H264.isAvailable) {
            val e = assertFailsWith<IllegalStateException> { PlotAnimation(300, 10) { box(0f) }.toMp4(VideoFormat.H264) }
            assertEquals("this machine has no encoder that writes H264 with 64 by 32 pixels", e.message)
        }
    }

    @Test
    fun wrongInputIsAClearError() {
        val still = PlotAnimation(300, 10) { box(0f) }
        assertFailsWith<IllegalArgumentException> { still.toMp4(framesPerSecond = 0) }
        assertFailsWith<IllegalArgumentException> { still.toMp4(bitsPerSecond = 0) }
        val e = assertFailsWith<IllegalArgumentException> { PlotAnimation(300, 10) { box(0f, if (it < 200) 64f else 66f) }.toMp4(VideoFormat.Mpeg4) }
        assertEquals("the scene at 200 ms has another size than the first one: 66.0 by 32.0", e.message)
    }
}
