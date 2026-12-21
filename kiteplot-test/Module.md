# Module kiteplot-test

Test tools for code that makes plots. KitePlot runs its own tests on them.

- `assertSceneDump` compares the text dump of a scene with an expected text. A failure names the first line that
  differs.
- `GoldenImages` compares a scene with a stored PNG file, the golden image. A failure writes the actual image and
  a diff image next to the golden image.
- `SceneInspector` reads texts, layers and semantic anchors from a scene.

```kotlin
val goldens = GoldenImages.fromEnvironment("src/test/goldens")
goldens.assertMatches("steps-line", spec.toScene(400f, 300f))
```

Set `KITEPLOT_RECORD_GOLDENS=1` and run the tests once to record new golden images. `fromEnvironment` is on the
JVM only. On other targets, pass `record` to the constructor.

# Package io.github.yuroyami.kiteplot.test

The test kit.
