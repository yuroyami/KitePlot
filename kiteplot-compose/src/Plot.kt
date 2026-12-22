/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.interact.Motion
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.pipeline.PlotPipeline
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The theme of plots whose spec has none. Null follows the light or dark mode of [Plot]. The Material3 module
 * provides one made from the color scheme of the app.
 */
public val LocalPlotTheme: ProvidableCompositionLocal<Theme?> = staticCompositionLocalOf { null }

/**
 * Shows [spec]. Give it a size with [modifier].
 *
 * With [interactive], a pinch or the mouse wheel zooms, a drag pans a zoomed plot, a double tap resets the view,
 * and a tap on a legend entry hides or shows its series. A tap or the mouse shows a [tooltip].
 *
 * When the plot has focus, the left and right arrows move between the marks of a series, up and down move to
 * another series, Home and End go to the ends, and Page Up and Page Down jump a tenth of the marks. Each move is
 * announced to screen readers. Enter selects the mark, and Escape clears it, or resets the view when nothing is
 * focused. Shift with an arrow pans, plus and minus zoom, and 0 resets the view.
 *
 * A new spec animates from the last one when [animate] is true and the system does not ask for reduced motion.
 * Screen readers read a summary of the data, or the description of the spec, and one item per visible mark.
 *
 * The scene is recorded into a graphics layer. A hover or a tooltip redraws that layer, and does not draw the
 * scene again.
 *
 * @param state the zoom, the selection and the hidden series, to read them or to change them from outside.
 * @param readout what the plot shows now, for [PlotLegend], [PlotDataTable] or your own content.
 * @param dark picks the default dark theme. A theme in the spec or in [LocalPlotTheme] wins.
 * @param tooltip the content of the tooltip, or null for none.
 * @param empty shown over the plot when the spec has no rows to draw, or null for nothing.
 * @param hover which marks the tooltip shows: the nearest one, or one per series at the same x.
 * @param brush what a brush does. A brush is a drag with Shift held on a mouse, or a drag after a long press
 *   on a touch screen.
 * @param wheelZoom when the mouse wheel zooms. Use [WheelZoom.WithModifier] for a plot in a scrolling page, so
 *   the wheel scrolls the page unless Ctrl or Cmd is held.
 * @param loading shown over the plot while it is not null, for data that is still loading. The empty state is
 *   not shown then. [PlotLoading] is a default.
 * @throws io.github.yuroyami.kiteplot.PlotSpecException when the spec can not be built.
 */
@Composable
public fun Plot(
    spec: PlotSpec,
    modifier: Modifier = Modifier,
    state: PlotState = rememberPlotState(),
    readout: PlotReadout = rememberPlotReadout(),
    dark: Boolean = isSystemInDarkTheme(),
    animate: Boolean = true,
    interactive: Boolean = true,
    tooltip: (@Composable (hits: List<PlotHit>) -> Unit)? = { PlotTooltip(it, dark) },
    empty: (@Composable () -> Unit)? = { PlotEmpty(dark) },
    hover: HoverMode = HoverMode.Nearest,
    brush: BrushMode = BrushMode.Zoom,
    wheelZoom: WheelZoom = WheelZoom.Always,
    loading: (@Composable () -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val density = LocalDensity.current
    val theme = LocalPlotTheme.current
    val host = remember(measurer, density) { Host(PlotPipeline(ComposeTextShaper(measurer, density.density), densityThreshold = if (isPhone) 50_000 else 200_000)) }
    SideEffect { host.pipeline.fallbackTheme = theme }
    val layer = rememberGraphicsLayer()
    val moves = animate && !reducedMotion()

    // A new spec starts a new progress at 0. The spec shown before it is the start of the animation.
    val from = remember(spec) { host.shown.takeIf { moves && it != null && it != spec }.also { host.shown = spec } }
    val progress = remember(spec) { Animatable(if (from == null) 1f else 0f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) progress.animateTo(1f, tween(Motion.DURATION_MILLIS, easing = LinearEasing))
    }

    // A zoom or a pan moves the marks, so the tooltip and the focus ring go away.
    LaunchedEffect(state, readout) {
        snapshotFlow { state.view.x to state.view.y }.collect {
            readout.hits = emptyList()
            readout.focusedMark = null
        }
    }

    // A live plot draws again on each frame. The frame time is read in the draw phase only.
    val frame = remember { mutableLongStateOf(0L) }
    if (spec.isLive) LaunchedEffect(Unit) { while (true) withFrameNanos { frame.longValue = it } }

    var summary by remember { mutableStateOf("") }
    var marks by remember { mutableStateOf(emptyList<SemanticAnchor>()) }
    Box(modifier.defaultMinSize(minWidth = 160.dp, minHeight = 120.dp)) {
        var canvas: Modifier = Modifier.fillMaxSize()
            .semantics { contentDescription = summary }
        if (spec.isLive) {
            // A press holds the stream still while the ring keeps filling. The release goes back to live.
            canvas = canvas.pointerInput(host) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = host.pipeline.streamNewest
                    host.pressPause = start
                    // A sideways drag while paused moves through the history. The trace follows the finger.
                    while (start != null) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val window = host.pipeline.streamWindow ?: continue
                        val panel = host.pipeline.panel ?: continue
                        if (panel.width <= 0f) continue
                        val dx = (change.position.x - down.position.x).toDp().value
                        val earliest = minOf(start, (host.pipeline.streamOldest ?: start) + window)
                        host.pressPause = (start - (dx / panel.width * window).toLong()).coerceIn(earliest, start)
                    }
                    host.pressPause = null
                }
            }
        }
        if (interactive) {
            canvas = canvas.gestures(host, state, readout, hover, brush, wheelZoom).semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction("Reset view") { host.dispatch(state, PlotAction.Reset); true })
                    for (item in readout.legend) {
                        val verb = if (item.hidden) "Show" else "Hide"
                        add(CustomAccessibilityAction("$verb ${item.label}") { state.hide(item.series, !item.hidden); true })
                    }
                }
            }
        }
        Spacer(
            canvas.drawBehind {
                if (size.minDimension <= 0f) return@drawBehind
                if (spec.isLive) {
                    frame.longValue
                    host.pipeline.streamPausedAt = state.streamPausedAt ?: host.pressPause
                    host.pipeline.streamAnimate = moves
                }
                val d = density.density
                val w = size.width / d
                val h = size.height / d
                val p = progress.value
                val scene = if (from != null && p < 1f) {
                    host.pipeline.tween(from, spec, Motion.fastOutSlowIn(p.toDouble()), w, h, dark, d, state.view, state.rules)
                } else {
                    host.pipeline.scene(spec, w, h, dark, d, state.view, state.rules)
                }
                state.axes = host.pipeline.axes
                // The pipeline returns the same scene object when nothing changed, so the layer is reused.
                if (scene !== host.scene || size != host.size) {
                    host.scene = scene
                    host.size = size
                    layer.record { SceneDrawer(this, measurer, host.images).draw(scene) }
                    // Plain fields hold the last values, so the draw phase does not read the state it writes.
                    val s = host.pipeline.summary()
                    if (s != host.summary) {
                        host.summary = s
                        summary = s
                    }
                    val all = scene.anchors().filter { it.role == "point" || it.role == "bar" }
                    val m = all.take(MAX_MARK_NODES)
                    val shown = all.map { it.key to it.label }
                    if (shown != host.shownMarks) {
                        host.shownMarks = shown
                        readout.visibleMarks = all.mapNotNull { it.toHit() }
                    }
                    val legend = host.pipeline.legend
                    if (legend != readout.legend) readout.legend = legend
                    if (m.map { it.key } != host.marks) {
                        host.marks = m.map { it.key }
                        marks = m
                    }
                }
                drawLayer(layer)
            },
        )
        MarkNodes(marks, density.density)
        if (interactive) FocusOverlay(host, readout, theme?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328))
        if (loading != null) loading() else if (empty != null && spec.isEmpty) empty()
        val hits = readout.hits
        if (tooltip != null && hits.isNotEmpty()) {
            val first = hits.first()
            TooltipPopup(Offset(first.x * density.density, first.y * density.density), readout.hitsFromTouch) { tooltip(hits) }
        }
    }
}

/**
 * Shows the plot that [block] builds. A state read in [block] builds the plot again, and does not recompose
 * the caller. Read the state in the block itself: accessors such as `y = { }` run later, so a read there is
 * not tracked.
 *
 * ```kotlin
 * Plot(Modifier.height(200.dp)) {
 *     val shown = days.value
 *     line(shown, x = { it.date }, y = { it.steps })
 * }
 * ```
 */
@Composable
public fun Plot(
    modifier: Modifier = Modifier,
    state: PlotState = rememberPlotState(),
    readout: PlotReadout = rememberPlotReadout(),
    dark: Boolean = isSystemInDarkTheme(),
    animate: Boolean = true,
    interactive: Boolean = true,
    tooltip: (@Composable (hits: List<PlotHit>) -> Unit)? = { PlotTooltip(it, dark) },
    empty: (@Composable () -> Unit)? = { PlotEmpty(dark) },
    hover: HoverMode = HoverMode.Nearest,
    brush: BrushMode = BrushMode.Zoom,
    wheelZoom: WheelZoom = WheelZoom.Always,
    loading: (@Composable () -> Unit)? = null,
    block: CartesianScope.() -> Unit,
) {
    val spec by remember(block) { derivedStateOf { plot(block) } }
    Plot(spec, modifier, state, readout, dark, animate, interactive, tooltip, empty, hover, brush, wheelZoom, loading)
}

/** When the mouse wheel zooms a [Plot]. */
public enum class WheelZoom {
    /** The wheel always zooms. */
    Always,

    /** The wheel zooms only with Ctrl or Cmd held, and scrolls the page otherwise. */
    WithModifier,

    /** The wheel never zooms. */
    Never,
}

/** What a brush on a [Plot] does. */
public enum class BrushMode {
    /** A brush does nothing. */
    None,

    /** The plot zooms to the box. */
    Zoom,

    /** The marks in the box become the selection. */
    Select,
}

/** Which marks the tooltip of a [Plot] shows. */
public enum class HoverMode {
    /** The mark nearest to the pointer, within 24 dp. */
    Nearest,

    /** For each series, the mark nearest in x to the pointer: a shared tooltip. */
    SharedX,
}

/** Screen readers get at most this many mark items. The summary covers the rest. */
private const val MAX_MARK_NODES = 200

/** One invisible node per mark, at its place, so a screen reader can move through the marks. */
@Composable
private fun MarkNodes(marks: List<SemanticAnchor>, density: Float) {
    if (marks.isEmpty()) return
    Layout(
        content = {
            for (m in marks) {
                key(m.key) { Spacer(Modifier.semantics { contentDescription = m.label }) }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val placeables = measurables.mapIndexed { i, child ->
            val b = marks[i].bounds
            val w = ((b.right - b.left) * density).roundToInt().coerceAtLeast(1)
            val h = ((b.bottom - b.top) * density).roundToInt().coerceAtLeast(1)
            child.measure(Constraints.fixed(w, h))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, p ->
                val b = marks[i].bounds
                p.place((b.left * density).roundToInt(), (b.top * density).roundToInt())
            }
        }
    }
}

/** A default loading state: a short line in the middle of the plot, read by screen readers. */
@Composable
public fun PlotLoading(dark: Boolean = isSystemInDarkTheme()) {
    val color = LocalPlotTheme.current?.typography?.caption?.color?.toColor() ?: if (dark) Color(0xFFA0A0A0) else Color(0xFF6B6B6B)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText("Loading", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = TextStyle(color = color, fontSize = 13.sp))
    }
}

/** The default empty state: a short line in the middle of the plot. */
@Composable
public fun PlotEmpty(dark: Boolean = isSystemInDarkTheme()) {
    val color = LocalPlotTheme.current?.typography?.caption?.color?.toColor() ?: if (dark) Color(0xFFA0A0A0) else Color(0xFF6B6B6B)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText("No data", style = TextStyle(color = color, fontSize = 13.sp))
    }
}

/** What a [Plot] keeps between frames, outside of Compose state. */
internal class Host(val pipeline: PlotPipeline) {
    var shown: PlotSpec? = null
    var scene: Scene? = null
    var size: Size = Size.Zero
    var summary: String = ""
    var marks: List<Any?> = emptyList()
    val focused = mutableStateOf(false)
    val brushBox = mutableStateOf<Rect?>(null)
    var shownMarks: List<Pair<Any?, String>> = emptyList()
    var pressPause: Long? = null

    fun hitsAt(x: Float, y: Float, mode: HoverMode, previous: PlotHit?): List<PlotHit> = when (mode) {
        HoverMode.Nearest -> listOfNotNull(pipeline.nearest(x, y, previous = previous))
        HoverMode.SharedX -> pipeline.panel?.takeIf { x >= it.left && x <= it.right }?.let { pipeline.atX(x) } ?: emptyList()
    }

    /** The marks a keyboard moves through: points and bars, by series, in x order. */
    fun series(): List<List<SemanticAnchor>> = (scene?.anchors() ?: emptyList())
        .filter { it.role == "point" || it.role == "bar" }
        .groupBy { it.key?.series }
        .values.map { marks -> marks.sortedBy { it.bounds.left + it.bounds.right } }
    val images = ImageCache()

    /** Applies [action] with the axes of this plot, since other plots can share the [state]. */
    fun dispatch(state: PlotState, action: PlotAction): Unit = state.dispatch(action, pipeline.axes)

    fun legendAt(x: Float, y: Float): String? = scene?.anchors()?.firstOrNull {
        it.role == "legend" && x >= it.bounds.left && x <= it.bounds.right && y >= it.bounds.top && y <= it.bounds.bottom
    }?.series
}

private fun Modifier.gestures(host: Host, state: PlotState, readout: PlotReadout, hover: HoverMode, brush: BrushMode, wheelZoom: WheelZoom): Modifier = this
    .pointerInput(host, state, readout) {
        // Two fingers always zoom and pan. One finger pans only a zoomed plot, so in the full view the drag
        // reaches a scrolling parent.
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                val fingers = event.changes.count { it.pressed }
                val zoomed = state.view.isZoomed
                val panel = host.pipeline.panel
                if (panel != null && fingers > 0 && (fingers >= 2 || zoomed) && event.changes.none { it.isConsumed }) {
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = false)
                    val pw = panel.width * density
                    val ph = panel.height * density
                    if (zoom != 1f && centroid != Offset.Unspecified) {
                        val fx = ((centroid.x - panel.left * density) / pw).toDouble().coerceIn(0.0, 1.0)
                        val fy = ((centroid.y - panel.top * density) / ph).toDouble().coerceIn(0.0, 1.0)
                        host.dispatch(state, PlotAction.ZoomAt(zoom.toDouble(), fx, fy))
                    }
                    if (pan != Offset.Zero) host.dispatch(state, PlotAction.PanBy((pan.x / pw).toDouble(), (pan.y / ph).toDouble()))
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(host, state, readout) {
        detectTapGestures(
            onDoubleTap = { host.dispatch(state, PlotAction.Reset) },
            onPress = { readout.hitsFromTouch = true },
            onTap = { o ->
                val x = o.x / density
                val y = o.y / density
                val series = host.legendAt(x, y)
                if (series != null) {
                    host.dispatch(state, PlotAction.ToggleSeries(series))
                } else {
                    val hits = host.hitsAt(x, y, hover, readout.hits.firstOrNull())
                    readout.hits = hits
                    readout.focusedMark = null
                }
            },
        )
    }
    .pointerInput(host, state, readout) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: continue
                when (event.type) {
                    PointerEventType.Scroll -> {
                        val mods = event.keyboardModifiers
                        if (wheelZoom == WheelZoom.Never) continue
                        if (wheelZoom == WheelZoom.WithModifier && !mods.isCtrlPressed && !mods.isMetaPressed) continue
                        val panel = host.pipeline.panel ?: continue
                        val fx = ((change.position.x - panel.left * density) / (panel.width * density)).toDouble().coerceIn(0.0, 1.0)
                        val fy = ((change.position.y - panel.top * density) / (panel.height * density)).toDouble().coerceIn(0.0, 1.0)
                        host.dispatch(state, PlotAction.ZoomAt(1.1.pow(-change.scrollDelta.y.toDouble()), fx, fy))
                        change.consume()
                    }
                    PointerEventType.Move -> if (change.type == PointerType.Mouse) {
                        val hits = host.hitsAt(change.position.x / density, change.position.y / density, hover, readout.hits.firstOrNull())
                        if (hits.map { it.key } != readout.hits.map { it.key }) {
                            readout.hitsFromTouch = false
                            readout.hits = hits
                        }
                    }
                    PointerEventType.Exit -> if (readout.hits.isNotEmpty()) {
                        readout.hits = emptyList()
                    }
                }
            }
        }
    }
    .pointerInput(host, state, brush) {
        if (brush == BrushMode.None) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse) {
                if (!currentEvent.keyboardModifiers.isShiftPressed) return@awaitEachGesture
            } else {
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            val start = down.position
            host.brushBox.value = Rect(start, start)
            down.consume()
            val ended = drag(down.id) { change ->
                host.brushBox.value = Rect(
                    Offset(minOf(start.x, change.position.x), minOf(start.y, change.position.y)),
                    Offset(maxOf(start.x, change.position.x), maxOf(start.y, change.position.y)),
                )
                change.consume()
            }
            val box = host.brushBox.value
            host.brushBox.value = null
            val panel = host.pipeline.panel
            if (!ended || box == null || panel == null || box.width < 4.dp.toPx() || box.height < 4.dp.toPx()) return@awaitEachGesture
            when (brush) {
                BrushMode.Zoom -> {
                    fun fx(v: Float) = ((v / density - panel.left) / panel.width).toDouble().coerceIn(0.0, 1.0)
                    fun fy(v: Float) = ((v / density - panel.top) / panel.height).toDouble().coerceIn(0.0, 1.0)
                    host.dispatch(state, PlotAction.ZoomToBox(fx(box.left), fy(box.top), fx(box.right), fy(box.bottom)))
                }
                BrushMode.Select -> state.select(
                    host.series().flatten().filter {
                        val cx = (it.bounds.left + it.bounds.right) / 2 * density
                        val cy = (it.bounds.top + it.bounds.bottom) / 2 * density
                        box.contains(Offset(cx, cy))
                    }.mapNotNull { it.key }.toSet(),
                )
                BrushMode.None -> Unit
            }
        }
    }
    .onKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
        if (e.isShiftPressed) {
            val pan = when (e.key) {
                Key.DirectionLeft -> PlotAction.PanBy(KEY_PAN, 0.0)
                Key.DirectionRight -> PlotAction.PanBy(-KEY_PAN, 0.0)
                Key.DirectionUp -> PlotAction.PanBy(0.0, KEY_PAN)
                Key.DirectionDown -> PlotAction.PanBy(0.0, -KEY_PAN)
                else -> null
            }
            if (pan != null) {
                host.dispatch(state, pan)
                return@onKeyEvent true
            }
        }
        when (e.key) {
            Key.DirectionLeft -> moveFocus(host, readout, 0, -1)
            Key.DirectionRight -> moveFocus(host, readout, 0, 1)
            Key.DirectionUp -> moveFocus(host, readout, -1, 0)
            Key.DirectionDown -> moveFocus(host, readout, 1, 0)
            Key.MoveHome -> moveFocus(host, readout, 0, Int.MIN_VALUE)
            Key.MoveEnd -> moveFocus(host, readout, 0, Int.MAX_VALUE)
            Key.PageUp -> moveFocus(host, readout, 0, PAGE_BACK)
            Key.PageDown -> moveFocus(host, readout, 0, PAGE_FORWARD)
            Key.Enter, Key.NumPadEnter -> readout.focusedMark?.let { state.select(setOf(it)) } ?: return@onKeyEvent false
            Key.Plus, Key.Equals, Key.NumPadAdd -> host.dispatch(state, PlotAction.ZoomAt(KEY_ZOOM))
            Key.Minus, Key.NumPadSubtract -> host.dispatch(state, PlotAction.ZoomAt(1 / KEY_ZOOM))
            Key.Zero -> host.dispatch(state, PlotAction.Reset)
            Key.Escape -> if (readout.focusedMark != null || state.view.selection.isNotEmpty()) {
                readout.focusedMark = null
                readout.hits = emptyList()
                host.dispatch(state, PlotAction.ClearSelection)
            } else {
                host.dispatch(state, PlotAction.Reset)
            }
            else -> return@onKeyEvent false
        }
        true
    }
    .onFocusChanged { host.focused.value = it.isFocused }
    .focusable()

// Mark steps with a special meaning: the first or last mark, or a tenth of the marks back or forward.
private const val PAGE_BACK = Int.MIN_VALUE + 1
private const val PAGE_FORWARD = Int.MAX_VALUE - 1

/** Moves the keyboard focus by [seriesStep] series and [markStep] marks, then shows and announces the mark. */
private fun moveFocus(host: Host, readout: PlotReadout, seriesStep: Int, markStep: Int) {
    val all = host.series().filter { it.isNotEmpty() }
    if (all.isEmpty()) return
    val current = readout.focusedMark
    var s = all.indexOfFirst { list -> list.any { it.key == current } }
    var m = if (s >= 0) all[s].indexOfFirst { it.key == current } else -1
    if (s < 0) {
        s = 0
        m = 0
    } else if (seriesStep != 0) {
        // The mark of the next series nearest in x to the current one.
        val cx = all[s][m].bounds.let { it.left + it.right }
        s = (s + seriesStep).coerceIn(0, all.lastIndex)
        m = all[s].indices.minBy { kotlin.math.abs(all[s][it].bounds.let { b -> b.left + b.right } - cx) }
    } else {
        val n = all[s].size
        m = when (markStep) {
            Int.MIN_VALUE -> 0
            Int.MAX_VALUE -> n - 1
            PAGE_BACK -> m - maxOf(1, n / 10)
            PAGE_FORWARD -> m + maxOf(1, n / 10)
            else -> m + markStep
        }.coerceIn(0, n - 1)
    }
    val a = all[s][m]
    val hit = a.toHit() ?: return
    readout.focusedMark = hit.key
    readout.hits = listOf(hit)
    readout.announcement = "${a.label}, ${m + 1} of ${all[s].size}"
}

/** The focus ring around a focused plot, a ring around the focused mark, and the live region for announcements. */
@Composable
private fun FocusOverlay(host: Host, readout: PlotReadout, ink: Color) {
    val announcement = readout.announcement
    Spacer(
        Modifier.fillMaxSize()
            .semantics {
                if (announcement.isNotEmpty()) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                }
            }
            .drawBehind {
                host.brushBox.value?.let { box ->
                    drawRect(ink.copy(alpha = 0.12f), box.topLeft, box.size)
                    drawRect(ink.copy(alpha = 0.6f), box.topLeft, box.size, style = ComposeStroke(1.dp.toPx()))
                }
                if (!host.focused.value) return@drawBehind
                val w = 2.dp.toPx()
                drawRoundRect(ink, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(4.dp.toPx()), style = ComposeStroke(w))
                val mark = readout.focusedMark ?: return@drawBehind
                val hit = readout.hits.firstOrNull { it.key == mark } ?: return@drawBehind
                drawCircle(ink, 8.dp.toPx(), Offset(hit.x * density, hit.y * density), style = ComposeStroke(w))
            },
    )
}

private const val KEY_PAN = 0.1
private const val KEY_ZOOM = 1.25

/**
 * Shows [content] in a popup next to [anchor], a point in the plot. Over a finger it sits [TOUCH_GAP] above the
 * point, so the finger does not cover it. It flips below the point and moves sideways at the window edges.
 */
@Composable
private fun TooltipPopup(anchor: Offset, touch: Boolean, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val gap = with(density) { (if (touch) TOUCH_GAP else 12.dp).roundToPx() }
    val provider = remember(anchor, gap, touch) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val ax = anchorBounds.left + anchor.x.roundToInt()
                val ay = anchorBounds.top + anchor.y.roundToInt()
                val w = popupContentSize.width
                val h = popupContentSize.height
                var x = if (touch) ax - w / 2 else ax + gap
                if (!touch && x + w > windowSize.width) x = ax - gap - w
                x = x.coerceIn(0, (windowSize.width - w).coerceAtLeast(0))
                var y = ay - gap - h
                if (y < 0) y = ay + gap
                y = y.coerceIn(0, (windowSize.height - h).coerceAtLeast(0))
                return IntOffset(x, y)
            }
        }
    }
    Popup(popupPositionProvider = provider) { content() }
}

private val TOUCH_GAP = 48.dp

/** The default tooltip: the text of each mark, one per line. */
@Composable
public fun PlotTooltip(hits: List<PlotHit>, dark: Boolean = isSystemInDarkTheme()) {
    // The theme of LocalPlotTheme wins, so the tooltip matches the plot. A border sets it apart from the panel.
    val theme = LocalPlotTheme.current
    val background = theme?.background?.toColor()?.copy(alpha = 0.94f) ?: if (dark) Color(0xF0262626) else Color(0xF0FFFFFF)
    val text = theme?.typography?.tooltip?.color?.toColor() ?: if (dark) Color(0xFFEDEDED) else Color(0xFF1A1A1A)
    val edge = theme?.gridMajor?.color?.toColor() ?: if (dark) Color(0xFF3A3A3A) else Color(0xFFDDDDDD)
    val shape = RoundedCornerShape(6.dp)
    BasicText(
        hits.joinToString("\n") { it.text },
        Modifier.background(background, shape).border(1.dp, edge, shape).padding(horizontal = 8.dp, vertical = 6.dp),
        style = TextStyle(color = text, fontSize = 12.sp),
    )
}

/** This anchor as a hit, for the tooltip and the data table. Null when it is not a mark. */
internal fun SemanticAnchor.toHit(): PlotHit? =
    key?.let { PlotHit(it, row, (bounds.left + bounds.right) / 2, (bounds.top + bounds.bottom) / 2, 0f, label) }
