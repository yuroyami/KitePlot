/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.scene.Scene
import kotlin.math.abs
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Compares scenes with stored files in [directory]: a PNG file, the golden image, and a text dump of the scene.
 *
 * The image has no text, because it is drawn without a font. The dump `<name>.scene.txt` catches a wrong label.
 *
 * For the image, a scene renders through the raster backend on a white background. The comparison allows [tolerance] steps per
 * channel. Use 0 for scenes with only straight lines and rectangles: their pixels are the same on every platform.
 * Use the default of 1 for scenes with curves, which use trigonometry.
 *
 * When [record] is true, each call writes both files and passes. A failure of the image writes `<name>.actual.png`
 * and `<name>.diff.png` next to the golden image. In the diff, red pixels differ and the rest is a faded copy.
 */
public class GoldenImages(
    public val directory: String,
    public val record: Boolean = false,
    public val tolerance: Int = 1,
    private val fileSystem: FileSystem = SystemFileSystem,
) {
    init {
        require(tolerance >= 0) { "tolerance must be zero or more, got $tolerance" }
    }

    /**
     * Fails with an [AssertionError] unless [scene] matches the golden image [name] (without `.png`).
     * Throws when there is no golden image and [record] is false.
     */
    public fun assertMatches(name: String, scene: Scene, pixelScale: Float = 1f) {
        require(name.isNotEmpty() && '/' !in name && '\\' !in name) { "a golden name must be a plain file name, got '$name'" }
        val png = RasterRenderer.renderToPng(scene, pixelScale, PlotColor.White)
        val golden = Path(directory, "$name.png")
        val dump = Path(directory, "$name.scene.txt")
        if (record) {
            fileSystem.createDirectories(Path(directory))
            write(golden, png)
            write(dump, sceneDump(scene).encodeToByteArray())
            return
        }
        if (!fileSystem.exists(golden)) {
            throw AssertionError("no golden image at $golden. Record it with record = true.")
        }
        if (!fileSystem.exists(dump)) throw AssertionError("no scene dump at $dump. Record it with record = true.")
        val expected = ImageKodec.decode(read(golden))
        val actual = ImageKodec.decode(png)
        val diff = compare(expected, actual, tolerance)
        if (diff != null) {
            write(Path(directory, "$name.actual.png"), png)
            if (diff.image != null) write(Path(directory, "$name.diff.png"), ImageKodec.encodePng(diff.image))
            throw AssertionError("golden image '$name': ${diff.message}. Wrote $name.actual.png and $name.diff.png to $directory.")
        }
        assertSameLines("the scene of golden image '$name'", read(dump).decodeToString().replace("\r\n", "\n"), sceneDump(scene))
    }

    // A large plot has up to 2,000 anchors. A few of them show that their texts are right.
    private fun sceneDump(scene: Scene): String = scene.dump(maxAnchors = 5)

    private fun read(path: Path): ByteArray = fileSystem.source(path).buffered().use { it.readByteArray() }

    private fun write(path: Path, bytes: ByteArray) {
        fileSystem.sink(path).buffered().use { it.write(bytes) }
    }

    public companion object {
        /** The name of the environment variable that turns on recording, for `fromEnvironment` on the JVM. */
        public const val RECORD_VARIABLE: String = "KITEPLOT_RECORD_GOLDENS"
    }
}

/** The outcome of a failed image comparison: a message and a diff image when the sizes match. */
internal class ImageDiff(val message: String, val image: KiteBitmap?)

/** Null when [actual] matches [expected] within [tolerance] steps per channel. */
internal fun compare(expected: KiteBitmap, actual: KiteBitmap, tolerance: Int): ImageDiff? {
    if (expected.width != actual.width || expected.height != actual.height) {
        return ImageDiff("size: expected ${expected.width}x${expected.height}, actual ${actual.width}x${actual.height}", null)
    }
    val w = expected.width
    val h = expected.height
    val out = IntArray(w * h)
    var differing = 0
    var largest = 0
    var first: Pair<Int, Int>? = null
    for (y in 0 until h) for (x in 0 until w) {
        val e = expected[x, y]
        val a = actual[x, y]
        var d = 0
        for (shift in intArrayOf(0, 8, 16, 24)) d = maxOf(d, abs(((e ushr shift) and 0xFF) - ((a ushr shift) and 0xFF)))
        if (d > tolerance) {
            differing++
            largest = maxOf(largest, d)
            if (first == null) first = x to y
            out[y * w + x] = 0xFFFF0000.toInt()
        } else {
            // A faded copy of the expected pixel, so the plot stays readable around the red pixels.
            val r = 255 - (255 - ((e ushr 16) and 0xFF)) / 4
            val g = 255 - (255 - ((e ushr 8) and 0xFF)) / 4
            val b = 255 - (255 - (e and 0xFF)) / 4
            out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    if (differing == 0) return null
    val (fx, fy) = first!!
    return ImageDiff(
        "$differing pixels differ by more than $tolerance, up to $largest; first at ($fx, $fy)",
        KiteBitmap(w, h, out),
    )
}
