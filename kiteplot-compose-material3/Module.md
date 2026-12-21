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
