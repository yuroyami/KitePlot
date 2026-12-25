/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.export.video

import io.github.yuroyami.kiteffmpeg.CodecId
import io.github.yuroyami.kiteffmpeg.ColorInfo
import io.github.yuroyami.kiteffmpeg.ColorMatrix
import io.github.yuroyami.kiteffmpeg.ColorPrimaries
import io.github.yuroyami.kiteffmpeg.ColorTransfer
import io.github.yuroyami.kiteffmpeg.EncoderId
import io.github.yuroyami.kiteffmpeg.FFmpeg
import io.github.yuroyami.kiteffmpeg.FFmpegException
import io.github.yuroyami.kiteffmpeg.Frame
import io.github.yuroyami.kiteffmpeg.MediaByteSink
import io.github.yuroyami.kiteffmpeg.MediaSink
import io.github.yuroyami.kiteffmpeg.PixelFormat
import io.github.yuroyami.kiteffmpeg.Rational
import io.github.yuroyami.kiteffmpeg.VideoEncoderSpec
import io.github.yuroyami.kiteplot.color.PlotColor
import io.github.yuroyami.kiteplot.render.raster.PlotAnimation
import io.github.yuroyami.kiteplot.render.raster.RasterRenderer
import io.github.yuroyami.kiteplot.scene.Scene

/** How the pictures of a video are stored. */
public enum class VideoFormat(internal val codec: CodecId) {
    /** Plays everywhere. The encoder belongs to the system or the graphics card, so not every machine has one. */
    H264(CodecId.H264),

    /** Plays in every browser and in most players, but not in QuickTime. Every desktop build has its encoder. */
    Vp9(CodecId.Vp9),

    /** Plays in desktop players, but not in browsers. Every build has its encoder. */
    Mpeg4(CodecId.Mpeg4),
    ;

    /** Whether this machine can write the format. The first call tries the encoders, which takes a moment. */
    public val isAvailable: Boolean get() = encoder(SAMPLE, SAMPLE, Rational(25, 1), 1_000_000) != null

    /** The first encoder that takes a picture of this size. A build can have one for hardware that the machine lacks. */
    internal fun encoder(width: Int, height: Int, rate: Rational, bits: Long): EncoderId? = FFmpeg.encodersFor(codec).firstOrNull { id ->
        try {
            Video(MediaSink.open(Bytes(), "mp4"), spec(this, id, width, height, rate, bits)).use { it.add(IntArray(width * height), 0) }
            true
        } catch (_: FFmpegException) {
            false
        }
    }

    private companion object {
        const val SAMPLE = 320
    }
}

/**
 * This animation as the bytes of an MP4 file, with no sound.
 *
 * ```kotlin
 * val mp4 = PlotAnimation.between(plots, 640f, 400f, pixelScale = 2f).toMp4()
 * ```
 *
 * A video has no transparent pixels, so an animation without a background gets a white one. A width or a height
 * with an odd number of pixels grows by one, because the formats need even numbers. A video plays once:
 * [PlotAnimation.loops] is a choice of the player.
 *
 * [VideoFormat.Vp9] and [VideoFormat.Mpeg4] give the same bytes on every run of one machine. [VideoFormat.H264] can differ, because
 * its encoder is part of the hardware.
 *
 * @param format how the pictures are stored, or null for the first of [VideoFormat] that this machine can write.
 * @param framesPerSecond from 1 to 120. A video can have more frames than a GIF.
 * @param bitsPerSecond the size of one second, or null for one that fits the number of pixels.
 * @throws IllegalStateException when this machine has no encoder for [format].
 */
public fun PlotAnimation.toMp4(format: VideoFormat? = null, framesPerSecond: Int = this.framesPerSecond, bitsPerSecond: Long? = null): ByteArray {
    val bytes = Bytes()
    write(format, framesPerSecond, bitsPerSecond) { MediaSink.open(bytes, "mp4") }
    return bytes.toByteArray()
}

/**
 * Writes this animation as an MP4 file to [path], as [toMp4] does. It holds one frame in memory at a time, so the
 * animation can be as long as you want. A file at [path] is replaced.
 */
public fun PlotAnimation.writeMp4(path: String, format: VideoFormat? = null, framesPerSecond: Int = this.framesPerSecond, bitsPerSecond: Long? = null) {
    // The index at the front lets a browser start before it has the whole file.
    write(format, framesPerSecond, bitsPerSecond) { MediaSink.open(path, "mp4", mapOf("movflags" to "+faststart")) }
}

private fun PlotAnimation.write(format: VideoFormat?, framesPerSecond: Int, bitsPerSecond: Long?, open: () -> MediaSink) {
    require(framesPerSecond in 1..120) { "framesPerSecond must be from 1 to 120, got $framesPerSecond" }
    require(bitsPerSecond == null || bitsPerSecond > 0) { "bitsPerSecond must be positive, got $bitsPerSecond" }
    var shown = scene(0)
    val first = shown
    var picture = Picture(shown, this)
    val width = picture.width
    val height = picture.height
    val rate = Rational(framesPerSecond, 1)
    // A plot has sharp edges and thin text, which need more than a film of the same size.
    val bits = bitsPerSecond ?: maxOf(2_000_000L, width.toLong() * height * framesPerSecond / 5)
    val formats = if (format == null) VideoFormat.entries else listOf(format)
    val spec = formats.firstNotNullOfOrNull { f -> f.encoder(width, height, rate, bits)?.let { spec(f, it, width, height, rate, bits) } }
        ?: error("this machine has no encoder that writes ${format ?: "a video"} with $width by $height pixels")
    Video(open(), spec).use { video ->
        for (i in 0 until frames(durationMillis, framesPerSecond)) {
            val at = (i * 1000L / framesPerSecond).toInt()
            val next = if (i == 0) shown else scene(at)
            if (next !== shown) {
                require(next.width == first.width && next.height == first.height) {
                    "the scene at $at ms has another size than the first one: ${next.width} by ${next.height}"
                }
                picture = Picture(next, this)
                shown = next
            }
            video.add(picture.argb, i)
        }
    }
}

/** The number of frames that start before the end. */
internal fun frames(durationMillis: Int, framesPerSecond: Int): Int = maxOf(1, ((durationMillis.toLong() * framesPerSecond + 999) / 1000).toInt())

/** The pixels of a scene with an even width and height. The last column and row are repeated. */
private class Picture(scene: Scene, animation: PlotAnimation) {
    val width: Int
    val height: Int
    val argb: IntArray

    init {
        val p = RasterRenderer.renderToPixelBuffer(scene, animation.pixelScale, animation.background ?: PlotColor.White)
        width = p.width + p.width % 2
        height = p.height + p.height % 2
        argb = IntArray(width * height) { i ->
            p.ints[p.offset + minOf(i / width, p.height - 1) * p.width + minOf(i % width, p.width - 1)]
        }
    }
}

private val COLOR = ColorInfo(ColorMatrix.Bt709, ColorPrimaries.Bt709, ColorTransfer.Bt709, rangeSpecified = true)

private fun spec(format: VideoFormat, encoder: EncoderId, width: Int, height: Int, rate: Rational, bits: Long): VideoEncoderSpec =
    VideoEncoderSpec(format.codec, width, height, PixelFormat.Yuv420p, rate, bits, color = COLOR, encoder = encoder)

/** An open file with one video track. */
private class Video(private val sink: MediaSink, spec: VideoEncoderSpec) : AutoCloseable {
    private val encoder = try {
        sink.addVideoEncoder(spec)
    } catch (e: Throwable) {
        closeQuietly()
        throw e
    }
    // They are null only in a spec that follows a source, and spec() always sets them.
    private val width = checkNotNull(spec.width)
    private val height = checkNotNull(spec.height)
    private val rate = checkNotNull(spec.frameRate)
    private val rgba = ByteArray(width * height * 4)

    fun add(argb: IntArray, index: Int) {
        for (i in argb.indices) {
            val c = argb[i]
            rgba[i * 4] = (c shr 16).toByte()
            rgba[i * 4 + 1] = (c shr 8).toByte()
            rgba[i * 4 + 2] = c.toByte()
            rgba[i * 4 + 3] = -1
        }
        encoder.encode(Frame.ofVideo(rgba, width, height, PixelFormat.Rgba, index * 1_000_000L / rate.num))
    }

    /** Finishes the file. A failure here means a broken file, so it is not hidden. */
    override fun close() {
        try {
            encoder.finish()
        } catch (e: Throwable) {
            closeQuietly()
            throw e
        }
        sink.close()
    }

    private fun closeQuietly() {
        try {
            sink.close()
        } catch (_: FFmpegException) {
            // The file has no track, and the first error says why.
        }
    }
}

/** A file in memory. */
private class Bytes : MediaByteSink {
    private var bytes = ByteArray(1 shl 16)
    private var size = 0
    private var at = 0

    override val seekable: Boolean get() = true

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (at + length > this.bytes.size) this.bytes = this.bytes.copyOf(maxOf(this.bytes.size * 2, at + length))
        bytes.copyInto(this.bytes, at, offset, offset + length)
        at += length
        size = maxOf(size, at)
    }

    override fun seek(position: Long) {
        at = position.toInt()
    }

    override fun close() {}

    fun toByteArray(): ByteArray = bytes.copyOf(size)
}
