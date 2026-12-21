/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.material3

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.compose.toPlotColor
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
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
    }
}
