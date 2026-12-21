# Module kiteplot-compose-material3

Gives KitePlot plots the colors of a Material3 color scheme.

```kotlin
MaterialTheme(colorScheme = scheme) {
    MaterialPlotTheme {
        Plot(spec, Modifier.fillMaxWidth().height(240.dp))
    }
}
```

The background, text, axes and grid follow the scheme. Series keep the Kite palette, which is checked for
contrast and for color blindness. To use other series colors, pass a `base` theme to `ColorScheme.toPlotTheme`.

# Package io.github.yuroyami.kiteplot.compose.material3

`MaterialPlotTheme` and `ColorScheme.toPlotTheme`.

`ColorScheme.toPlotTheme(harmonize = true)` turns the series colors toward the primary color, by up to 15 degrees of hue. It keeps the old palette when this makes the colors too close for readers with color blindness.
