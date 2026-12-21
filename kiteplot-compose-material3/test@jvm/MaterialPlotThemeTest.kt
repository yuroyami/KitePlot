/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.material3

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.line
import io.github.yuroyami.kiteplot.compose.toPlotColor
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalKitePlotApi::class)
class MaterialPlotThemeTest {
    @Test
    fun theDefaultSchemesGiveReadableThemes() {
        for (scheme in listOf(lightColorScheme(), darkColorScheme())) {
            val theme = scheme.toPlotTheme()
            assertEquals(scheme.surface.toPlotColor(), theme.background)
            assertEquals(scheme.onSurface.toPlotColor(), theme.typography.legend.color)
            val report = ThemeValidator.validate(theme)
            assertTrue(report.passes, report.toString())
        }
        assertTrue(darkColorScheme().toPlotTheme().isDark)
        assertFalse(lightColorScheme().toPlotTheme().isDark)
        assertEquals(Theme.KiteDark.palette.colors.size, darkColorScheme().toPlotTheme().palette.colors.size)
    }

    @Test
    fun materialPlotThemeProvidesTheSchemeToPlots() = runComposeUiTest {
        var provided: Theme? = null
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                MaterialPlotTheme { provided = LocalPlotTheme.current }
            }
        }
        waitForIdle()
        assertEquals(darkColorScheme().surface.toPlotColor(), provided?.background)
        assertEquals(androidx.compose.material3.Typography().bodySmall.fontSize.value, provided?.typography?.tickLabel?.size)
    }

    @Test
    fun aPlotWithOneSeriesUsesThePrimaryColor() {
        val scheme = lightColorScheme()
        val theme = scheme.toPlotTheme()
        assertEquals(scheme.primary.toPlotColor(), theme.accent)
        val one = io.github.yuroyami.kiteplot.plot { line(listOf(1.0, 2.0, 3.0), x = { it }, y = { it }) }
        val two = io.github.yuroyami.kiteplot.plot {
            line(listOf(1.0, 2.0, 3.0), x = { it }, y = { it })
            line(listOf(1.0, 2.0, 3.0), x = { it }, y = { 4 - it })
        }
        fun strokes(spec: io.github.yuroyami.kiteplot.PlotSpec) = io.github.yuroyami.kiteplot.pipeline.PlotPipeline()
            .apply { fallbackTheme = theme }.scene(spec, 300f, 200f).layers.first { it.id == "marks" }.items
            .filterIsInstance<io.github.yuroyami.kiteplot.scene.PolylineBatch>().map { it.stroke.color }
        assertEquals(listOf(scheme.primary.toPlotColor()), strokes(one))
        assertEquals(theme.palette.colors.take(2), strokes(two))
    }

    @Test
    fun aHarmonizedPaletteMovesTowardPrimaryAndKeepsItsCvdDistance() {
        val scheme = lightColorScheme()
        val base = Theme.KiteLight.palette
        val theme = scheme.toPlotTheme(harmonize = true)
        val cvd = io.github.yuroyami.kiteplot.color.Cvd
        assertTrue(theme.palette.colors != base.colors, "the palette did not move")
        assertTrue(cvd.minDistance(theme.palette.colors) >= cvd.minDistance(base.colors) * 0.85)
        assertTrue(ThemeValidator.validate(theme).passes, ThemeValidator.validate(theme).toString())
    }
}
