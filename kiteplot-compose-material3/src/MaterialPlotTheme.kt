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
import io.github.yuroyami.kiteplot.color.Cvd
import io.github.yuroyami.kiteplot.color.Oklch
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.color.PlotColor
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
 * @param harmonize turns each series color up to 15 degrees of OKLCH hue toward [ColorScheme.primary], so the
 *   series match the app. When this brings two colors closer than 90% of the old distance under color
 *   blindness, the palette stays as it was.
 */
public fun ColorScheme.toPlotTheme(base: Theme = Theme.default(surface.luminance() < 0.5f), harmonize: Boolean = false): Theme {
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
        palette = ThemeValidator.withContrast(if (harmonize) harmonized(base.palette, primary.toPlotColor()) else base.palette, surface.toPlotColor()),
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
        fun TextStyle.sized(size: androidx.compose.ui.unit.TextUnit) = if (size.isSp) TextStyle(size.value, color, weight, family, italic, tabularFigures) else this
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

// Each color turns toward the hue of [source] by half the angle between them, at most 15 degrees.
internal fun harmonized(palette: Palette, source: PlotColor): Palette {
    val target = source.toOklab().toOklch().h
    val turned = palette.colors.map { c ->
        val lch = c.toOklab().toOklch()
        if (lch.c < 0.02) return@map c
        var d = target - lch.h
        while (d > 180) d -= 360
        while (d < -180) d += 360
        val step = (d / 2).coerceIn(-15.0, 15.0)
        Oklch(lch.l, lch.c, (lch.h + step + 360) % 360).toColor(c.alpha)
    }
    return if (Cvd.minDistance(turned) >= Cvd.minDistance(palette.colors) * 0.9) Palette(palette.name + " harmonized", turned) else palette
}
