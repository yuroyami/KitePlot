# Changelog

## 0.1.0

The first release. The [gallery](docs/gallery.md) shows every chart, and the [guide](docs/index.md) explains the parts.

- **Plots**: 2D marks from lines and bars to contours and vector fields, figures with several plots, and live data.
- **3D**: surfaces, meshes, points, lines and volumes.
- **More charts**: maps, finance, trees, networks and sets, each in a module of its own.
- **Compose**: zoom, tooltips, selection, linked plots, keyboard control and screen reader support.
- **Files**: SVG, PNG, WebP, JPEG, animated GIF, APNG and WebP, and MP4 video. A font file draws the text of a PNG. There is no PDF output.
- **Data**: your own objects, columns of numbers, Kotlin DataFrame, and plots as JSON.
- **Languages**: numbers and dates in 76 languages, and right-to-left plots.

KitePlot needs Kotlin 2.5.0 or later with Gradle, or Kotlin Toolchain 0.15.0 or later. Its web and native code is published as a Kotlin Archive (KAR), which older versions can not read.

An API with the marker `ExperimentalKitePlotApi` can change in any release.
