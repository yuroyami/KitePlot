/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.material3

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.compose.toPlotColor
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.theme.Theme
import io.github.yuroyami.kiteplot.theme.ThemeValidator
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.theme.Typography

/**
 * A plot theme from this color scheme. The background, text, axes and grid follow the scheme. The series
 * colors stay those of [base], because its palette is checked for color blindness. A series color that has
 * less than 3 to 1 contrast against the surface becomes darker or lighter until it has enough. A plot with one
 * series uses [ColorScheme.primary], with the same contrast rule.
 *
 * @param base the theme to start from. The default is the Kite theme that matches the lightness of the surface.
 */
public fun ColorScheme.toPlotTheme(base: Theme = Theme.default(surface.luminance() < 0.5f)): Theme {
    val dark = surface.luminance() < 0.5f
    val outline = outline.toPlotColor()
    val grid = outlineVariant.toPlotColor()
    return base.copy(
        name = "Material",
        background = surface.toPlotColor(),
        panelBackground = surface.toPlotColor(),
        typography = Typography.of(onSurface.toPlotColor(), onSurfaceVariant.toPlotColor()),
        axisLine = base.axisLine.copy(color = outline),
        tick = base.tick.copy(color = outline),
        gridMajor = base.gridMajor.copy(color = grid),
        gridMinor = base.gridMinor.copy(color = grid.withAlpha(0.5f)),
        palette = ThemeValidator.withContrast(base.palette, surface.toPlotColor()),
        accent = ThemeValidator.withContrast(Palette("primary", listOf(primary.toPlotColor())), surface.toPlotColor()).colors[0],
        isDark = dark,
    )
}

/**
 * Gives every plot in [content] the colors of [MaterialTheme], unless its spec sets a theme. Text sizes follow
 * the Material type scale: titleMedium for the title, bodySmall for tick labels and labelLarge for the legend.
 */
@Composable
public fun MaterialPlotTheme(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val theme = remember(scheme, type) {
        val t = scheme.toPlotTheme()
        fun TextStyle.sized(size: androidx.compose.ui.unit.TextUnit) = if (size.isSp) TextStyle(size.value, color, weight, family, italic) else this
        val ty = t.typography
        t.copy(
            typography = Typography(
                title = ty.title.sized(type.titleMedium.fontSize),
                subtitle = ty.subtitle.sized(type.bodyMedium.fontSize),
                caption = ty.caption.sized(type.bodySmall.fontSize),
                axisTitle = ty.axisTitle.sized(type.labelMedium.fontSize),
                tickLabel = ty.tickLabel.sized(type.bodySmall.fontSize),
                legend = ty.legend.sized(type.labelLarge.fontSize),
                dataLabel = ty.dataLabel.sized(type.labelSmall.fontSize),
                annotation = ty.annotation.sized(type.labelSmall.fontSize),
                tooltip = ty.tooltip.sized(type.bodySmall.fontSize),
            ),
        )
    }
    CompositionLocalProvider(LocalPlotTheme provides theme, content = content)
}
