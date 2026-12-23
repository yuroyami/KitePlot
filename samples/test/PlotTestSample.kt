/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.samples

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.test.SceneInspector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// --8<-- [start:test]
@OptIn(ExperimentalKitePlotApi::class)
class StepsPlotTest {
    private val drawn = SceneInspector(firstPlot().toScene(640f, 320f))

    @Test
    fun showsTheTitleAndOnePointForEachDay() {
        assertTrue("Steps per day" in drawn.texts)
        assertEquals(days.size, drawn.anchorsWithRole("point").size)
    }
}
// --8<-- [end:test]

class ThemeSampleTest {
    @Test
    fun theThemeOfTheDocsIsReadable() = assertEquals(emptyList(), problemsOf(paper))
}
