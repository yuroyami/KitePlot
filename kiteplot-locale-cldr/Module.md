# Module kiteplot-locale-cldr

Number marks, digits, month names and date orders of many languages, the same on every platform. The data is from the Unicode
CLDR, the public collection of language data.

```kotlin
plot {
    locale = cldrLocale("de")
    line(days, x = { it.date }, y = { it.price })
}
```

- `cldrLocale` gives the locale of a language tag, or null for a language that the module does not have.
- `cldrLocaleTags` lists the languages.

# Package io.github.yuroyami.kiteplot.locale

`cldrLocale` and the list of its languages.
