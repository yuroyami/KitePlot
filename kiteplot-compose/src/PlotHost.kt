/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextMeasurer
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.PlotSpecException
import io.github.yuroyami.kiteplot.format.PlotLocale
import io.github.yuroyami.kiteplot.format.PlotWords
import io.github.yuroyami.kiteplot.interact.DrawingTool
import io.github.yuroyami.kiteplot.interact.MarkKey
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.interact.PlotView
import io.github.yuroyami.kiteplot.interact.ViewRules
import io.github.yuroyami.kiteplot.pipeline.DrawingDrag
import io.github.yuroyami.kiteplot.pipeline.PlotFrame
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.SceneRect
import io.github.yuroyami.kiteplot.scene.TextStyle
import io.github.yuroyami.kiteplot.text.TextMetrics
import io.github.yuroyami.kiteplot.text.TextShaper
import io.github.yuroyami.kiteplot.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

/** Everything that decides how one frame looks. */
internal class FrameInputs(
    val spec: PlotSpec,
    /** The spec that the plot animates from, or null when it stands still. */
    val from: PlotSpec?,
    val progress: Double,
    val width: Float,
    val height: Float,
    val pixelScale: Float,
    val dark: Boolean,
    val theme: Theme?,
    val locale: PlotLocale,
    val view: PlotView,
    val rules: ViewRules,
    val pausedAt: Long?,
    val moves: Boolean,
    val stagger: Boolean,
    val marginHold: Float,
)

private fun PlotPipeline.frame(i: FrameInputs): PlotFrame {
    fallbackTheme = i.theme
    fallbackLocale = i.locale
    streamPausedAt = i.pausedAt
    streamAnimate = i.moves
    marginHold = i.marginHold
    return if (i.from == null) {
        frame(i.spec, i.width, i.height, i.dark, i.pixelScale, i.view, i.rules)
    } else {
        tween(i.from, i.spec, if (i.stagger) i.progress else Motion.fastOutSlowIn(i.progress), i.width, i.height, i.dark, i.pixelScale, i.view, i.rules, i.stagger)
    }
}

/**
 * What one [Plot] keeps between compositions. The inputs of a plot are states here, and [frame] follows them, so a
 * change of any input makes the parts that read the frame run again, and nothing else.
 *
 * A plot with few rows makes its frame on the spot, when the first part asks for it. A plot with more than
 * [LARGE_ROWS] rows makes it on a background thread and shows the last frame until the next one is ready. On the web, which has
 * no other thread, such a plot reads its data in short slices between the frames of the page.
 */
@Stable
internal class PlotHost(private val measurer: TextMeasurer, override val density: Float, private val hasThreads: Boolean = hasBackgroundThreads) : InputTarget {
    var spec: PlotSpec? by mutableStateOf(null)
        private set
    private var from: PlotSpec? by mutableStateOf(null)
    private var progress = Animatable(1f)

    var state: PlotState by mutableStateOf(PlotState())
    var dark: Boolean by mutableStateOf(false)
    var theme: Theme? by mutableStateOf(null)
    var locale: PlotLocale by mutableStateOf(PlotLocale.English)
    override val words: PlotWords get() = (spec?.locale ?: locale).words
    val isRightToLeft: Boolean get() = (spec?.locale ?: locale).isRightToLeft
    var moves: Boolean by mutableStateOf(true)
    var stagger: Boolean by mutableStateOf(false)
    var audio: PlotAudio? = null

    /** The size of the plot in pixels. */
    var size: Size by mutableStateOf(Size.Zero)

    /** The time of the last display frame, for a live plot, which changes without any new input. */
    val clock = mutableLongStateOf(0L)

    /** The stream time that a press holds, or null. */
    override var pressPause: Long? by mutableStateOf(null)

    override var brushBox: Rect? by mutableStateOf(null)

    private var kept: KeptBox? by mutableStateOf(null)

    override val selectionBox: Rect?
        get() {
            val k = kept ?: return null
            val view = state.view
            return k.box.takeIf { frame?.panel == k.panel && view.x == k.x && view.y == k.y && view.selection == k.selection }
        }

    override fun selectBox(box: Rect) {
        val f = frame ?: return
        val keys = f.marksIn(SceneRect(box.left / density, box.top / density, box.right / density, box.bottom / density))
        state.select(keys)
        val view = state.view
        kept = if (keys.isEmpty()) null else KeptBox(box, f.panel, view.x, view.y, view.selection)
    }

    override val tool: DrawingTool? get() = state.tool
    override fun startDrawing(at: Offset, reach: Float): DrawingDrag? = tool?.let { frame?.drawingDrag(it, at.x / density, at.y / density, reach / density) }
    override val drawingHandles: FloatArray get() = frame?.drawingHandles() ?: FloatArray(0)

    override var lasso: List<Offset> by mutableStateOf(emptyList())
    override var isFocused: Boolean by mutableStateOf(false)

    /** Where the mouse is, or where the last tap was, in scene units. The tooltip belongs to this point. */
    override var pointer: Pair<Float, Float>? = null
        set(value) {
            field = value
            val linked = state.linked ?: return
            if (linked.hover) linked.link.hoveredX = value?.let { frame?.xAt(it.first, it.second) }
        }

    /** The x value of the line that linked plots show, or null. */
    val crosshair: Double? get() = state.linked?.takeIf { it.hover }?.link?.hoveredX
    var hover: HoverMode = HoverMode.Nearest

    /** Shows [new]. It animates from the spec before it when [moves] is true. */
    fun show(new: PlotSpec) {
        val old = spec
        // Equal specs can hold different lambda objects. They look the same, so nothing starts again.
        if (new === old || new == old) return
        from = old.takeIf { moves }
        spec = new
    }

    /** Runs the animation of each new spec. */
    suspend fun animate(): Unit = snapshotFlow { spec to from }.collectLatest { (_, start) ->
        if (start == null) return@collectLatest
        progress.snapTo(0f)
        progress.animateTo(1f, tween(if (stagger) Motion.MAX_STAGGER_MILLIS else Motion.DURATION_MILLIS, easing = LinearEasing))
        from = null
    }

    private fun inputs(): FrameInputs? {
        val spec = spec ?: return null
        if (size.minDimension <= 0f) return null
        if (spec.isLive) clock.longValue
        return FrameInputs(
            spec, from, if (from == null) 1.0 else progress.value.toDouble(), size.width / density, size.height / density, density, dark, theme, locale,
            state.view, state.rules, state.streamPausedAt ?: pressPause, moves, stagger, calm.hold,
        )
    }

    private val isLarge: Boolean get() = spec?.let { !it.isLive && it.rowCount > LARGE_ROWS } == true
    private val inBackground: Boolean get() = hasThreads && isLarge

    /** What a build depends on. Two keys with the same spec object are equal, so a comparison reads no data. */
    private class BuildKey(val spec: PlotSpec, val dark: Boolean, val theme: Theme?, val locale: PlotLocale) {
        override fun equals(other: Any?): Boolean = other is BuildKey && other.spec === spec && other.dark == dark && other.theme == theme && other.locale == locale
        override fun hashCode(): Int = locale.hashCode()
    }

    // The large plot that still has to be read in slices, or null when a frame can be made at once.
    private val toPrepare: BuildKey? get() = if (hasThreads || !isLarge) null else BuildKey(spec!!, dark, theme, locale)
    private var prepared: BuildKey? by mutableStateOf(null)

    /** Reads the data of large plots between the frames of the page. A new spec ends the work on the one before it. */
    suspend fun prepareLargeSpecs() {
        if (hasThreads) return
        snapshotFlow { toPrepare }.collectLatest { key ->
            if (key == null) return@collectLatest
            direct.fallbackTheme = key.theme
            direct.fallbackLocale = key.locale
            val budget = FrameBudget()
            try {
                direct.prepare(key.spec, key.dark) { budget.pause() }
            } catch (_: PlotSpecException) {
                // The frame throws it again, where the error shows.
            }
            prepared = key
        }
    }

    private fun pipeline(shaper: TextShaper) = PlotPipeline(shaper, densityThreshold = if (isPhone) 50_000 else 200_000)

    // Each way has a pipeline of its own, so two threads never share one.
    private val direct = pipeline(ComposeTextShaper(measurer, density))
    private var lastDirect = Attempt(null, null)
    private val directFrame by derivedStateOf {
        if (toPrepare.let { it != null && it != prepared }) lastDirect
        else (inputs()?.let { attempt { direct.frame(it) } } ?: Attempt(null, null)).also { lastDirect = it }
    }
    private var backgroundFrame: Attempt by mutableStateOf(Attempt(null, null))

    /** False shows the message of a spec that can not be built, in place of throwing it. */
    var throwsErrors: Boolean by mutableStateOf(true)

    private class Attempt(val frame: PlotFrame?, val error: PlotSpecException?)

    private inline fun attempt(make: () -> PlotFrame): Attempt = try {
        Attempt(make(), null)
    } catch (e: PlotSpecException) {
        if (throwsErrors) throw e
        Attempt(null, e)
    }

    private val shown: Attempt get() = if (inBackground) backgroundFrame else directFrame

    /** Why there is no frame, when the spec can not be built and errors do not throw. */
    val error: PlotSpecException? by derivedStateOf { shown.error }

    /** The frame to draw and to ask about marks. Null before the plot has a size, or before the first large frame is ready. */
    val frame: PlotFrame? get() = shown.frame

    /** Makes the frames of a large plot. Inputs that change during a frame count for the next one. */
    suspend fun makeLargeFrames() {
        val texts = LearnedTextShaper()
        val large = pipeline(texts)
        snapshotFlow { if (inBackground) inputs() else null }.conflate().filterNotNull().collect { inputs ->
            var made = withContext(Dispatchers.Default) { attempt { large.frame(inputs) } }
            // The fonts of Compose are not safe to use from two threads. So a text that the layout meets for the first
            // time gets a guess, the main thread measures it here, and only the layout runs again.
            while (texts.learn(ComposeTextShaper(measurer, density))) {
                made = withContext(Dispatchers.Default) {
                    large.remeasureText()
                    attempt { large.frame(inputs) }
                }
            }
            backgroundFrame = made
        }
    }

    /** The text for screen readers. */
    val summary: String by derivedStateOf { frame?.summary.orEmpty() }

    /** The keys of the marks that screen readers can visit. */
    val nodeKeys: List<MarkKey> by derivedStateOf { frame?.marks.orEmpty().take(MAX_MARK_NODES).map { it.key } }

    /** Applies [action] with the frame of this plot, since other plots can share the state. */
    override fun dispatch(action: PlotAction) {
        calm.on(action)
        state.dispatch(action, frame)
    }

    override val calm: CalmMargins = CalmMargins()

    override val panel: SceneRect? get() = frame?.panel
    override val view: PlotView get() = state.view
    override fun legendAt(x: Float, y: Float): String? = frame?.legendAt(x, y)
    override fun marksInside(outline: FloatArray): Set<MarkKey> = frame?.marksInside(outline).orEmpty()
    override val streamNewest: Long? get() = frame?.streamNewest
    override val streamOldest: Long? get() = frame?.streamOldest
    override val streamWindow: Long? get() = frame?.streamWindow

    /** Shows only [series], or all of them when it is the only one already. */
    override fun isolate(series: String) = state.isolate(series, frame?.legend.orEmpty())

    /** Plays the plot as sound, or ends the sound that plays. False when the plot has none. */
    override fun toggleSound(): Boolean {
        val audio = audio ?: return false
        if (audio.isPlaying) audio.stop() else audio.play(frame ?: return false)
        return true
    }

    override val isPlaying: Boolean get() = audio?.isPlaying == true

    override fun play(mark: PlotHit) {
        audio?.play(frame ?: return, mark)
    }

    override val runs: List<MarkRun> get() = frame?.marks.orEmpty().groupBy { it.series }.values.map { marks -> MarkRun(0, null, marks.sortedBy { it.x }) }
    override var focusedPanel: Int = 0

    /** The marks for a tooltip at ([x], [y]) in scene units. */
    override fun hitsAt(x: Float, y: Float, previous: PlotHit?): List<PlotHit> {
        val f = frame ?: return emptyList()
        return when (hover) {
            HoverMode.Nearest -> listOfNotNull(f.nearest(x, y, previous = previous))
            HoverMode.SharedX -> if (x >= f.panel.left && x <= f.panel.right) f.atX(x) else emptyList()
        }
    }

    /**
     * Keeps [readout] true when the plot changes. A new spec gives the tooltip and the keyboard focus the values
     * that are there now. A zoom or a pan moves the marks, so it clears both.
     */
    suspend fun follow(readout: PlotReadout) {
        var shown: PlotFrame? = null
        snapshotFlow { Triple(if (from == null) frame else null, state.view.x, state.view.y) }.collect { (now, _, _) ->
            if (now == null) return@collect
            val before = shown
            shown = now
            if (before == null || (readout.hits.isEmpty() && readout.focusedMark == null)) return@collect
            if (now.view.x != before.view.x || now.view.y != before.view.y) return@collect readout.clear()
            if (now.spec == before.spec && now.panel == before.panel) return@collect
            val focused = readout.focusedMark
            if (focused != null) {
                val mark = now.marks.firstOrNull { it.key == focused } ?: return@collect readout.clear()
                readout.hits = listOf(mark)
            } else {
                val at = pointer ?: return@collect readout.clear()
                readout.hits = hitsAt(at.first, at.second, null)
            }
        }
    }

    private companion object {
        /** Screen readers get at most this many mark items. The summary covers the rest. */
        const val MAX_MARK_NODES = 200
    }
}

/**
 * Knows the size of each text that [learn] measured, and guesses the size of any other. A background thread can use
 * it, because it never calls into the fonts of Compose.
 */
internal class LearnedTextShaper : TextShaper {
    private data class Key(val text: String, val style: TextStyle)

    private val known = HashMap<Key, TextMetrics>()
    private val unknown = LinkedHashSet<Key>()

    override fun measure(text: String, style: TextStyle): TextMetrics {
        val key = Key(text, style)
        known[key]?.let { return it }
        unknown += key
        return TextShaper.Monospace.measure(text, style)
    }

    /** Measures the guessed texts with [shaper]. True when there were any. */
    fun learn(shaper: TextShaper): Boolean {
        if (unknown.isEmpty()) return false
        // A long pan meets new labels all the time. The old ones are cheap to measure again.
        if (known.size > 4096) known.clear()
        for (key in unknown) known[key] = shaper.measure(key.text, key.style)
        unknown.clear()
        return true
    }
}
