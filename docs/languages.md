# Languages

A `PlotLocale` holds how a plot writes numbers and dates: the decimal mark, the group mark, the digits, the month names and the order of a date.

## Which locale wins

1. The `locale` that the spec sets.
2. In Compose, the locale in `LocalPlotLocale`.
3. In Compose, the language of the device.
4. English. A plot that becomes a file has no device, so it has the same labels on every machine.

## Choose a language

`platformLocale("de")` in `kiteplot-compose` reads the marks and the month names of a language from the platform. Give it to every plot below a point of your app:

```kotlin
CompositionLocalProvider(LocalPlotLocale provides platformLocale("de")) {
    Plot(spec)
}
```

Two platforms can differ in small things, such as the dot after a short month name. The next section has labels that never differ.

!!! note "On the web"
    Compose draws text with the fonts that your page loads, and its own font has Latin letters only. So the language of the device changes the marks and the order of a date there, but digits stay Latin, and a language with another script gets English month names and no short forms. Load a font for that script and set `LocalPlotLocale` to get its own digits and names.

## The same labels on every platform

`cldrLocale` in the module `kiteplot-locale-cldr` holds the data itself, so a server, a phone and a web page write the same labels. It needs no Compose. The data is from the Unicode CLDR, the public collection of language data.

```kotlin
--8<-- "samples/src/Topics.kt:cldr"
```

- The module has 76 languages with their regions, such as `de-CH` and `ar-JO`. `cldrLocaleTags` lists them.
- For a language that it does not have, `cldrLocale` returns null, and the plot then follows its host.
- Some languages have a second form for a month without a day, such as `май 2026` next to `9 мая 2026`. Each locale has both, as `shortMonths` and `standaloneMonths`.
- `ar-EG-u-nu-latn` keeps the digits 0 to 9.
- In Compose, give it to `LocalPlotLocale`. On the web, load a font for the script first.

## Write a locale yourself

A locale of your own needs no extra module:

```kotlin
--8<-- "samples/src/Topics.kt:locale"
```

## Right-to-left languages

With a locale such as `ar`, `fa` or `he`, the title and the y axis go to the right and the legend goes to the left. In Compose, a plot without a locale of its own follows the layout direction of the app.

- The data still runs from left to right, as is usual for charts of time. `xAxis { reverse() }` turns it too.
- `PlotLocale.withDirection(false)` keeps the left-to-right layout.
- `LegendPosition.Left` and `LegendPosition.Right` mean that side in every language.
- The columns of a figure keep their order, and a 3D plot keeps its layout.

## Number formats

A format such as `NumberFormat.percent()` follows the locale of the plot. With symbols of its own, `NumberFormat.percent(symbols = NumberSymbols.English)`, it stays the same in every language.

On an axis, English shortens 1,500,000 to 1.5M. German writes 1,5 Mio., and Japanese counts in steps of ten thousand: 150万. `ShortForm.of("de")` gives these forms for about 50 languages, the same on every platform. Another language gets the whole number.

`NumberFormat.currency("EUR")` puts the sign where the language wants it: €1.50, and 1,50 € in German. Hindi and Indian English group by two digits: 1,23,45,678.

## Words for screen readers and tooltips

A plot says a few words on its own: "Line plot", "rising", "median", "Reset view". They are English until you give your own. Extend `PlotWords` and override what you need:

```kotlin
--8<-- "samples/src/Topics.kt:words"
```

In Compose, `platformLocale("de").withWords(GermanWords)` goes into `LocalPlotLocale`. KitePlot has no translations of its own.

## What stays in English

- A date that is the name of a category, such as a bar of `countBar`. It is written as 2026-04-06.
- `NumberFormat.ordinal`.
- The tooltips of the recipes for ternary plots, Smith charts and parallel coordinates, and of `kiteplot-geo`. `describe { }` replaces them.
