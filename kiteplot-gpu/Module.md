# Module kiteplot-gpu

Draws the marks of 3D plots on the GPU. A turn stays fast with a million points, and a volume keeps its full detail while it moves.

```kotlin
Plot3D(spec, renderer = gpuRenderer())
```

- In the browser it uses WebGL 2, with four samples for each pixel.
- The other platforms have no GPU renderer. `gpuRenderer()` gives null there, and the plot draws in plain Kotlin.
- See-through marks mix by their depth, in any order.

A `Renderer3D` of your own works in the same place.

# Package io.github.yuroyami.kiteplot.gpu

`gpuRenderer`, the renderer that `Plot3D` takes.
