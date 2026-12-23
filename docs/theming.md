# Theming

A theme is a value with every color, text style and line of a plot. Start from a bundled theme and change what you need:

```kotlin
--8<-- "samples/src/Topics.kt:theme"
```

![A scatter plot on a warm paper color](images/theme.svg)

The bundled themes are `KiteLight`, `KiteDark`, `Minimal` for small inline charts, and `Presentation` for slides.

## Which theme wins

1. The theme that the spec sets.
2. In Compose, the theme in `LocalPlotTheme`.
3. `KiteLight` or `KiteDark`. The `dark` parameter picks one, and in Compose it follows the system.

## Material 3

`MaterialPlotTheme` from `kiteplot-compose-material3` gives every plot inside it the colors and text sizes of `MaterialTheme`:

```kotlin
--8<-- "gallery/src/docs/ComposeSamples.kt:material"
```

## Check that people can read it

`ThemeValidator` measures the contrast of each text and each series color against the background, by the rules of WCAG. An empty list means that the theme passes:

```kotlin
--8<-- "samples/src/Topics.kt:contrast"
```

`Cvd.minDistance(colors)` tells how far apart the colors of a palette stay for people with color blindness.
