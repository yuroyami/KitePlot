# Module kiteplot-export-video

Writes a `PlotAnimation` of `kiteplot-render-raster` as an MP4 file.

```kotlin
PlotAnimation.between(listOf(before, after), width = 640f, height = 400f, pixelScale = 2f).writeMp4("sales.mp4")
```

The encoders come from KiteFFmpeg, which brings FFmpeg as a native library under the LGPL. It writes no files on the
web, so this module has no web targets.

# Package io.github.yuroyami.kiteplot.export.video

MP4 files.
