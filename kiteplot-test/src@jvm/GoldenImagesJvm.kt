/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

/**
 * Golden images in [directory] that record when the environment variable `KITEPLOT_RECORD_GOLDENS` is `1` or
 * `true`. Run the tests once with it set to write new golden images.
 */
public fun GoldenImages.Companion.fromEnvironment(directory: String, tolerance: Int = 1): GoldenImages =
    GoldenImages(directory, record = System.getenv(RECORD_VARIABLE).let { it == "1" || it == "true" }, tolerance = tolerance)
