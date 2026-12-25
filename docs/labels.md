# Labels and reference lines

## Mark a value or a range

`hline` and `vline` mark a value, and `hband` and `vband` mark a range. `abline` draws `y = slope * x + intercept` and does not change the axes. `text` writes a label at each point, and `nudge` moves it away:

```kotlin
--8<-- "samples/src/Guides.kt:reference"
```

![Predicted against measured values with the line where both are equal](images/reference.svg)

## Point at one place

`callout(7, 342.seconds, "Steep hill")` writes one text about a place, with a line that leads to it. `leader()` draws the same line for each text of a `text` mark.

## Write math

Titles, legends and text marks take TeX math. `math` writes the formula, and `labelOf` joins it with plain text:

```kotlin
--8<-- "samples/src/Guides.kt:math"
```

![An exponential decay with a formula in its title](images/math.svg)

It covers scripts, fractions, roots, growing brackets, Greek letters, symbols, large operators, accents and math fonts.
