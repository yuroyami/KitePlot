# Testing your plots

The module `kiteplot-test` reads what a plot draws. A test needs no screen and no device.

```kotlin
--8<-- "samples/test/PlotTestSample.kt:test"
```

`toScene` builds the scene: every line, shape and text of the plot, at its place. `SceneInspector` finds the parts. `texts` lists the texts, `anchorsWithRole` lists the marks, and `anchorAt(x, y)` gives the mark at a place.

## Golden images

`GoldenImages` compares a scene with a stored PNG file and a stored text dump:

```kotlin
private val goldens = GoldenImages.fromEnvironment("goldens")

@Test
fun looksTheSame() = goldens.assertMatches("steps", stepsPlot().toScene(640f, 320f))
```

Run the tests with `KITEPLOT_RECORD_GOLDENS=1` to write the files, and look at them before you commit. When a test fails, it writes `steps.actual.png` and `steps.diff.png` next to the golden image. Red pixels in the diff are different.

The golden image has no text. The text dump catches a wrong label.

## One hash for every platform

In common code, `pixelHash` is enough for a plot with plain data:

```kotlin
@Test
fun hasTheSamePixels() = assertEquals("28286765db0d4aa7", stepsPlot().toScene(400f, 300f).pixelHash())
```

The hash is the same on the JVM, in native code and in Wasm when the data and the plot need no sine, cosine or logarithm. Kotlin/JS can differ, because it computes a `Float` with 64 bits.
