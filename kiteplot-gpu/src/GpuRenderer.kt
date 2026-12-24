/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gpu

import io.github.yuroyami.kiteplot.three.Renderer3D

/**
 * The renderer that draws 3D plots on the GPU, or null where there is none. All plots can share it. Give it to a `Plot3D`,
 * which draws without it when it is null:
 *
 * ```kotlin
 * Plot3D(spec, renderer = gpuRenderer())
 * ```
 *
 * In the browser it needs WebGL 2. The other platforms have no GPU renderer yet and give null.
 *
 * A mesh or a point that is not opaque needs no order: the colors behind each other mix by their depth, which is close to the
 * right mix but not exact.
 */
public expect fun gpuRenderer(): Renderer3D?
