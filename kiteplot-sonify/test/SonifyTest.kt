/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.sonify

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.colorBy
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.plot
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class SonifyTest {
    private fun series(vararg y: Double, name: String = "s") = SoundSeries(name, DoubleArray(y.size) { it.toDouble() }, y)
    private fun PlotSound.values() = tones.filter { it.cue == null }
    private fun PlotSound.cues() = tones.filter { it.cue != null }.distinctBy { it.cue to it.series }.map { it.cue }

    @Test
    fun aKnownSeriesGivesKnownNotes() {
        val sound = sonify(listOf(series(0.0, 1.0, 2.0, 3.0)), SoundOptions(secondsPerSeries = 4.0))
        val notes = sound.values()
        // C3, C4, C5 and C6.
        listOf(130.81, 261.63, 523.25, 1046.50).forEachIndexed { i, hz -> assertEquals(hz, notes[i].frequency, 0.01) }
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), notes.map { it.start })
        assertEquals(listOf(1.0, 1.0, 1.0, 1.0), notes.map { it.duration })
        assertEquals(-1f, notes.first().pan)
        assertEquals(1f, notes.last().pan)
        assertEquals(4.0, sound.duration)
    }

    @Test
    fun pentatonicNotesAreOnTheScale() {
        val sound = sonify(listOf(series(*DoubleArray(40) { it.toDouble() })), SoundOptions(pitches = Pitches.Pentatonic))
        for (t in sound.values()) {
            val note = 69 + 12 * kotlin.math.log2(t.frequency / 440)
            assertEquals(kotlin.math.round(note), note, 1e-6)
            assertTrue((kotlin.math.round(note).toInt() - 48) % 12 in setOf(0, 2, 4, 7, 9))
        }
    }

    @Test
    fun cuesMarkWhatTheyShould() {
        assertEquals(setOf(Cue.Lowest, Cue.Highest, Cue.ZeroCrossing), sonify(listOf(series(-1.0, 2.0, 1.0))).cues().toSet())
        assertEquals(setOf(Cue.Lowest, Cue.Highest, Cue.Gap), sonify(listOf(series(-1.0, Double.NaN, 1.0))).cues().toSet())
        assertEquals(emptyList(), sonify(listOf(series(2.0, 2.0))).cues())
        assertEquals(emptyList(), sonify(listOf(series(-1.0, 2.0)), SoundOptions(cues = emptySet())).cues())
        // The gap is silent for the tone of the values.
        assertEquals(listOf(0.0, 2.0), sonify(listOf(series(-1.0, Double.NaN, 1.0)), SoundOptions(secondsPerSeries = 3.0)).values().map { it.start })
    }

    @Test
    fun seriesPlayInTurnAndShareTheirPitches() {
        val sound = sonify(listOf(series(0.0, 10.0, name = "a"), series(0.0, 5.0, name = "b")))
        val a = sound.values().filter { it.series == "a" }
        val b = sound.values().filter { it.series == "b" }
        assertTrue(a.maxOf { it.start + it.duration } < b.minOf { it.start })
        assertTrue(b.last().frequency < a.last().frequency)
        assertTrue(a[0].timbre != b[0].timbre)
    }

    @Test
    fun manyValuesStayShortAndInside() {
        val rnd = Random(3)
        for (n in listOf(1, 2, 99, 101, 5000)) {
            val s = SoundSeries("s", DoubleArray(n) { rnd.nextDouble() }, DoubleArray(n) { if (rnd.nextInt(20) == 0) Double.NaN else rnd.nextDouble(-1.0, 1.0) })
            val sound = sonify(listOf(s))
            assertTrue(sound.values().size <= 100)
            for (t in sound.tones) assertTrue(t.start >= 0 && t.start + t.duration <= sound.duration + 1e-9 && t.frequency in 80.0..2100.0, "$n: $t")
        }
        assertEquals(0, sonify(listOf(series(Double.NaN))).tones.size)
        assertEquals(0, sonify(emptyList()).render().size)
    }

    @Test
    fun aPlotSoundsAsItLooks() {
        val rows = listOf(1.0, 10.0, 100.0)
        val spec = plot { line(rows, x = { it }, y = { it }) { name = "L" }; yAxis { log() }; xAxis { log() } }
        val notes = sonify(PlotPipeline().frame(spec, 400f, 300f)).values()
        // Equal steps on a log axis are equal steps in pitch.
        assertEquals(notes[1].frequency / notes[0].frequency, notes[2].frequency / notes[1].frequency, 0.01)
        assertTrue(notes[2].frequency > notes[0].frequency)
    }

    @Test
    fun aPlotPlaysItsGapsAndItsZeroCrossings() {
        val rows = listOf(-1.0, 2.0, Double.NaN, 3.0, -2.0)
        fun cues(spec: io.github.yuroyami.kiteplot.PlotSpec) = sonify(PlotPipeline().frame(spec, 400f, 300f)).cues()
        val frame = plot { line(rows.indices.toList(), x = { it }, y = { rows[it] }) }
        assertEquals(sonify(listOf(series(*rows.toDoubleArray()))).cues(), cues(frame))
        val positive = plot { line(rows.indices.toList(), x = { it }, y = { 5 + rows[it] }) }
        assertEquals(setOf(Cue.Lowest, Cue.Highest, Cue.Gap), sonify(PlotPipeline().frame(positive, 400f, 300f)).tones.mapNotNull { it.cue }.toSet())
        // On a log axis a value below zero has no place, so it is a gap, and nothing crosses zero.
        val log = plot { line(rows.indices.toList(), x = { it }, y = { rows[it] }); yAxis { log() } }
        assertTrue(sonify(PlotPipeline().frame(log, 400f, 300f)).tones.none { it.cue == Cue.ZeroCrossing })
    }

    @Test
    fun linesOfDifferentCategoriesPlayInTurnAndColoredBarsPlayTogether() {
        val rows = listOf("a", "b").flatMap { g -> (0..3).map { Triple(g, it, it * (if (g == "a") 1.0 else 2.0)) } }
        val lines = sonify(PlotPipeline().frame(plot { line(rows, x = { it.second }, y = { it.third }) { colorBy { it.first } } }, 400f, 300f))
        assertEquals(listOf("a", "b"), lines.values().map { it.series }.distinct())
        assertEquals(10.5, lines.duration, 1e-9)
        val bars = sonify(PlotPipeline().frame(plot { bar(rows.take(4), x = { "x" + it.second }, y = { it.third }) { colorBy { it.second.toString() } } }, 400f, 300f))
        assertEquals(5.0, bars.duration, 1e-9)
        // The pitch of a bar is its value, not the middle of its box.
        val f = bars.values().map { it.frequency }
        assertEquals(f[1] / f[0], f[2] / f[1], 1e-6)
    }

    @Test
    fun oneMarkSoundsAsInTheWholePlot() {
        val rows = listOf(3.0, 1.0, 2.0)
        val frame = PlotPipeline().frame(plot { line(rows.indices.toList(), x = { it }, y = { rows[it] }) { name = "L" } }, 400f, 300f)
        val whole = sonify(frame).values()
        frame.marks.forEachIndexed { i, mark ->
            val one = sonify(frame, mark).tones.single()
            assertEquals(whole[i].frequency, one.frequency, 0.01)
            assertEquals(whole[i].pan, one.pan, 0.01f)
        }
    }

    @Test
    fun theSamplesHoldTheTone() {
        val samples = sonify(listOf(series(1.0)), SoundOptions(secondsPerSeries = 1.0)).render(8000)
        assertEquals(16000, samples.size)
        assertTrue(samples.all { abs(it) <= 1f })
        assertEquals(0f, samples[0])
        // One value sits in the middle of the range, at 369.99 Hz. The power at that frequency is far above the one beside it.
        fun power(hz: Double): Double {
            var a = 0.0
            var b = 0.0
            for (i in 0 until 8000) {
                a += samples[2 * i] * sin(2 * kotlin.math.PI * hz * i / 8000)
                b += samples[2 * i] * kotlin.math.cos(2 * kotlin.math.PI * hz * i / 8000)
            }
            return sqrt(a * a + b * b)
        }
        assertTrue(power(369.99) > 50 * power(420.0))
        assertFailsWith<IllegalArgumentException> { sonify(listOf(series(1.0))).render(100) }
    }
}
