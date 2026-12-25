---
hide:
  - navigation
  - toc
---

<div class="kite-hero" markdown>

# KitePlot

2D and 3D plots for Kotlin Multiplatform and Compose. One plot draws the same on screen, in an SVG file and in a PNG file.

<div class="kite-hero-actions" markdown>
[Get started](get-started.md){ .kite-primary }
[Gallery](gallery.md)
[Choosing a chart](choosing.md)
</div>

</div>

[![Two round waves that meet, drawn as a 3D surface from violet to yellow](readme/waves.svg#only-light){ .kiteplot-wide }![Two round waves that meet, drawn as a 3D surface from violet to yellow](readme/waves-dark.svg#only-dark){ .kiteplot-wide }](3d.md)

## A plot is a value

Describe it once. Then show it in Compose:

<div class="kiteplot-pair" markdown>
<div markdown>

```kotlin
--8<-- "gallery/src/docs/ReadmeSamples.kt:first"
```

</div>
<div markdown>

![Seven bars with the steps of each day of a week](readme/steps.svg#only-light)
![Seven bars with the steps of each day of a week](readme/steps-dark.svg#only-dark)

</div>
</div>

Or save it to a file, with no user interface:

```kotlin
val svg: String = steps.toSvg(640f, 320f)
```

## Pick your way in

<div class="kite-cards" markdown>
[**Learn the basics** Axes, colors, labels and the few ideas behind every plot.](concepts.md){ .kite-card }
[**Follow live data** Time zones, durations and streams from a sensor.](time.md){ .kite-card }
[**Draw a million points** Long signals, and what keeps them fast.](big-data.md){ .kite-card }
[**Build a dashboard** Plots that zoom and select together.](dashboards.md){ .kite-card }
[**Draw a map** Regions, routes and symbols in ten projections.](maps.md){ .kite-card }
[**Write a file** SVG, PNG, animations and video.](export.md){ .kite-card }
</div>
