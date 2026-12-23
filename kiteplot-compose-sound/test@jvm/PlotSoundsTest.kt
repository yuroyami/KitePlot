/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.sound

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.sonify.SoundOptions
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PlotSoundsTest {
    private class Memory : Speaker {
        val clips: MutableList<FloatArray?> = Collections.synchronizedList(ArrayList())
        var closed = 0
        override val sampleRate = 8000
        override val isOpen get() = closed == 0
        override fun play(samples: FloatArray?) { clips += samples }
        override fun close() { closed++ }
    }

    private val spec = plot { line(listOf(1.0, 3.0, 2.0), x = { it }, y = { it }) { name = "L" } }

    private fun ComposeUiTest.actions(): List<String> =
        onNode(isFocusable()).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    @Test
    fun aPlotPlaysOnlyWhenAsked() = runComposeUiTest {
        val opened = ArrayList<Memory>()
        // Stops the clock, so the sound does not end during the test.
        mainClock.autoAdvance = false
        setContent {
            PlotSounds(SoundOptions(secondsPerSeries = 1.0), false, {}, { Memory().also { opened += it } }) {
                Plot(spec, Modifier.size(300.dp, 200.dp), animate = false)
            }
        }
        mainClock.advanceTimeBy(500)
        assertEquals(0, opened.size)
        assertTrue("Play sound" in actions())
        onNode(isFocusable()).requestFocus()
        onNode(isFocusable()).performKeyInput { pressKey(Key.S) }
        waitUntil(timeoutMillis = 5000) { mainClock.advanceTimeByFrame(); opened.singleOrNull()?.clips?.size == 1 }
        // One second of stereo sound.
        assertEquals(16000, opened[0].clips[0]!!.size)
        assertTrue("Stop sound" in actions())
        onNode(isFocusable()).performKeyInput { pressKey(Key.S) }
        mainClock.advanceTimeByFrame()
        assertEquals(null, opened[0].clips.last())
        mainClock.advanceTimeByFrame()
        assertTrue("Play sound" in actions())
        onNode(isFocusable()).performKeyInput { pressKey(Key.DirectionRight) }
        waitUntil(timeoutMillis = 5000) { mainClock.advanceTimeByFrame(); opened[0].clips.size == 3 }
        // The tone of one mark is short.
        assertEquals(3200, opened[0].clips[2]!!.size)
        // The device closes after a while without sound.
        mainClock.advanceTimeBy(5000)
        assertEquals(1, opened[0].closed)
        assertEquals(1, opened.size)
    }

    @Test
    fun muteAndAMissingDeviceAreSilent() = runComposeUiTest {
        var muted by mutableStateOf(true)
        val errors = ArrayList<Throwable>()
        setContent {
            PlotSounds(SoundOptions(), muted, { errors += it }, { throw UnsupportedOperationException("no device") }) {
                Plot(spec, Modifier.size(300.dp, 200.dp), animate = false)
            }
        }
        waitForIdle()
        assertTrue(actions().none { "sound" in it })
        onNode(isFocusable()).requestFocus()
        onNode(isFocusable()).performKeyInput { pressKey(Key.S) }
        assertEquals(0, errors.size)
        muted = false
        waitForIdle()
        onNode(isFocusable()).performKeyInput { pressKey(Key.S) }
        assertEquals("no device", errors.single().message)
        waitForIdle()
        assertTrue("Play sound" in actions())
    }

    @Test
    fun aNewClipFadesTheOldOneOut() {
        val source = ClipSource(2)
        val out = FloatArray(8)
        source.next = Clip(FloatArray(20) { 1f })
        source.fill(out, 4)
        assertContentEquals(FloatArray(8), out)
        source.fill(out, 4)
        assertContentEquals(FloatArray(8) { 1f }, out)
        source.next = Clip(FloatArray(4) { 0.5f })
        source.fill(out, 4)
        assertContentEquals(floatArrayOf(0.75f, 0.75f, 0.5f, 0.5f, 0.25f, 0.25f, 0f, 0f), out)
        source.fill(out, 4)
        assertContentEquals(floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f, 0f, 0f, 0f, 0f), out)
        val mono = FloatArray(2)
        val one = ClipSource(1)
        one.next = Clip(floatArrayOf(1f, 0f, 0f, 0.5f))
        one.fill(mono, 2)
        one.fill(mono, 2)
        assertContentEquals(floatArrayOf(0.5f, 0.25f), mono)
    }
}
