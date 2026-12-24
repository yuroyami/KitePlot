# Module kiteplot-gpu

Draws the marks of 3D plots on the GPU. Surfaces that cross each other cover each other in the right places, and a turn stays fast with a million points.

```kotlin
Plot3D(spec, renderer = gpuRenderer())
```

- In the browser it uses WebGL 2, with four samples for each pixel.
- The other platforms have no GPU renderer yet. `gpuRenderer()` gives null there, and the plot draws as it does without this module.
- See-through marks mix by their depth, in any order.

A `Renderer3D` of your own works in the same place.

# Package io.github.yuroyami.kiteplot.gpu
