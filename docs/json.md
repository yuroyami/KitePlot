# Plots as JSON

A plot that names its data by column is data itself, so it can go to a server, a database or another tool as JSON:

```kotlin
--8<-- "samples/src/Json.kt:write"
```

The file names the table and holds no rows. A setting with its default is not in it:

```kotlin
--8<-- "samples/src/Json.kt:json"
```

To read it back, give the tables by the same names:

```kotlin
--8<-- "samples/src/Json.kt:read"
```

The plot is then equal to the one that you wrote, over the table that you give.

- A plot with one table needs no name for it: `PlotJson.write(spec)` and `PlotJson.read(json, table)`.
- A lambda is code, so a plot with one can not be written. The error names the layer and the channel. The same holds for a function, a custom mark, a grid of values and a live stream.
- A locale is written as its language tag. To read any other than English, give the `locales` parameter.
- A wrong file gives an error with the place, such as `$.layers[0].channels.x: the table has no column 'day'`.

## The format

The first member, `kiteplot`, holds the version of the format. A newer KitePlot reads all older versions.

[The JSON Schema](schema/plot-1.json) describes every setting. An editor completes and checks the file when it starts with this line:

```json
"$schema": "https://yuroyami.github.io/KitePlot/schema/plot-1.json"
```
