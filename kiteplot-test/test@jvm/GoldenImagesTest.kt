/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.bar
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.pipeline.toScene
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.point
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalKitePlotApi::class)
class GoldenImagesTest {
    private val dir = File("build/kit-test").apply { deleteRecursively(); mkdirs() }.path

    private fun bars(color: PlotColor) = plot { bar(listOf("a" to 2.0, "b" to 3.0), x = { it.first }, y = { it.second }) { color(color) } }.toScene(200f, 150f)

    @Test
    fun aRecordedGoldenMatchesTheSameScene() {
        GoldenImages(dir, record = true, tolerance = 0).assertMatches("bars", bars(PlotColor.rgb(0x2C29E2)))
        GoldenImages(dir, tolerance = 0).assertMatches("bars", bars(PlotColor.rgb(0x2C29E2)))
    }

    @Test
    fun aChangedColorFailsAndWritesADiff() {
        GoldenImages(dir, record = true).assertMatches("color", bars(PlotColor.rgb(0x2C29E2)))
        val error = assertFailsWith<AssertionError> { GoldenImages(dir).assertMatches("color", bars(PlotColor.rgb(0x2C29E3 + 0x000300))) }
        assertTrue("pixels differ" in error.message!!, error.message)
        assertTrue(File(dir, "color.diff.png").length() > 0 && File(dir, "color.actual.png").length() > 0)
    }

    @Test
    fun aMissingGoldenFails() {
        val error = assertFailsWith<AssertionError> { GoldenImages(dir).assertMatches("none", bars(PlotColor.Black)) }
        assertTrue("record = true" in error.message!!, error.message)
    }

    @Test
    fun aDumpFailureNamesTheFirstDifferentLine() {
        val scene = bars(PlotColor.Black)
        val wrong = scene.dump().lines().toMutableList().also { it[2] = "something else" }.joinToString("\n")
        val error = assertFailsWith<AssertionError> { assertSceneDump(wrong, scene) }
        assertTrue("line 3" in error.message!! && "something else" in error.message!!, error.message)
        assertSceneDump(scene.dump(), scene)
    }

    @Test
    fun theInspectorFindsTextsAndAnchors() {
        val scene = plot { point(listOf(1.0, 2.0), x = { it }, y = { it }) }.toScene(300f, 200f)
        val inspector = SceneInspector(scene)
        assertEquals(2, inspector.anchorsWithRole("point").size)
        val a = inspector.anchorsWithRole("point").first()
        assertEquals(a, inspector.anchorAt((a.bounds.left + a.bounds.right) / 2, (a.bounds.top + a.bounds.bottom) / 2))
        assertTrue("marks" in inspector.layerIds && inspector.texts.isNotEmpty())
    }
}
