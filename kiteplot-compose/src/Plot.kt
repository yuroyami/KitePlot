/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import io.github.yuroyami.kiteplot.CartesianScope
import io.github.yuroyami.kiteplot.ExperimentalKitePlotApi
import io.github.yuroyami.kiteplot.PlotSpec
import io.github.yuroyami.kiteplot.interact.PlotAction
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.plot
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.theme.Theme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The theme of plots whose spec has none. Null follows the light or dark mode of [Plot]. The Material3 module
 * provides one made from the color scheme of the app.
 */
public val LocalPlotTheme: ProvidableCompositionLocal<Theme?> = staticCompositionLocalOf { null }

/**
 * Shows [spec]. It fills the space that its parent offers. Give it a size with [modifier]. In a scrolling column it is
 * 240 dp high by default.
 *
 * With [interactive], a pinch or the mouse wheel zooms, a drag pans a zoomed plot, a double tap resets the view,
 * and a tap on a legend entry hides or shows its series. A long press on the entry, or a click with Shift, shows only that
 * series, and the mouse over it fades the others. A tap or the mouse shows a [tooltip]. With
 * [BrushMode.None], a finger that stays down for a moment moves the tooltip.
 *
 * When the plot has focus, the left and right arrows move between the marks of a series, up and down move to
 * another series, Home and End go to the ends, and Page Up and Page Down jump a tenth of the marks. Each move is
 * announced to screen readers. Enter selects the mark, and Escape clears it, or resets the view when nothing is
 * focused. Shift with an arrow pans, plus and minus zoom, and 0 resets the view.
 * With a [LocalPlotAudio], S plays the plot as sound or stops it, and each mark that an arrow reaches plays a tone.
 *
 * A new spec animates from the last one when [animate] is true and the system does not ask for reduced motion.
 * Screen readers read a summary of the data, or the description of the spec, and one item per visible mark.
 *
 * A plot with more than 20,000 rows is computed on a background thread, on every platform that has one. It appears
 * when its first frame is ready, and it keeps showing the last frame while the next one is on its way.
 *
 * Numbers and dates follow the language of the device, unless the spec has a locale or [LocalPlotLocale] gives one.
 * An `Instant` shows at the local time of the device, unless its axis has a zone or [LocalPlotTimeZone] gives one.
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
 * @param stagger starts the marks of an animation one after another from left to right. All of them end within 600 ms. Lines move as
 *   one. For a plot with a few dozen bars or points.
 * @throws io.github.yuroyami.kiteplot.PlotSpecException when the spec can not be built. [LocalPlotErrors] can show the message
 *   in its place.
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
    stagger: Boolean = false,
) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val density = LocalDensity.current
    val theme = LocalPlotTheme.current
    val locale = currentPlotLocale()
    val zone = currentPlotTimeZone()
    val words = (spec.locale ?: locale).words
    val audio = LocalPlotAudio.current
    val moves = animate && !reducedMotion()
    val throwsErrors = plotErrorsThrow()
    val hasThreads = LocalHasBackgroundThreads.current
    val host = remember(measurer, density) { PlotHost(measurer, density.density, hasThreads) }
    SideEffect {
        host.state = state
        host.dark = dark
        host.theme = theme
        host.locale = locale
        host.moves = moves
        host.stagger = stagger
        host.audio = audio
        host.throwsErrors = throwsErrors
        host.hover = hover
        host.show(spec.inTimeZone(zone))
        readout.host = host
    }
    LaunchedEffect(host) { launch { host.animate() }; launch { host.makeLargeFrames() }; launch { host.prepareLargeSpecs() }; launch { host.calm.settle { host.moves } } }
    LaunchedEffect(host, readout) { host.follow(readout) }
    DisposableEffect(host) { onDispose { if (host.pointer != null) host.pointer = null } }
    // A live plot draws again on each display frame.
    if (spec.isLive) LaunchedEffect(host) { while (true) withFrameNanos { host.clock.longValue = it } }

    val layer = rememberGraphicsLayer()
    val drawn = remember(host) { Drawn() }
    Box(modifier.plotSize().onSizeChanged { host.size = it.toSize() }) {
        Spacer(
            Modifier.matchParentSize()
                .semantics {
                    contentDescription = host.summary
                    if (interactive) customActions = buildList {
                        add(CustomAccessibilityAction(words.resetView) { host.dispatch(PlotAction.Reset); true })
                        if (audio != null) add(CustomAccessibilityAction(if (audio.isPlaying) words.stopSound else words.playSound) { host.toggleSound() })
                        for (item in readout.legend) {
                            val label = item.label.toString()
                            add(CustomAccessibilityAction(if (item.hidden) words.show(label) else words.hide(label)) { state.hide(item.series, !item.hidden); true })
                            if (readout.legend.size > 1) add(CustomAccessibilityAction(words.showOnly(label)) { state.isolate(item.series, readout.legend); true })
                        }
                    }
                }
                .plotInput(host, readout, brush, wheelZoom, interactive, spec.isLive)
                .drawBehind {
                    val frame = host.frame ?: return@drawBehind
                    state.frame = frame
                    // The same frame draws the recorded layer again, for example when a tooltip opens over the plot.
                    if (frame.scene !== drawn.scene || size != drawn.size) {
                        drawn.scene = frame.scene
                        drawn.size = size
                        layer.record { SceneDrawer(this, measurer, drawn.images).draw(frame.scene) }
                    }
                    drawLayer(layer)
                },
        )
        if (state.linked != null) Crosshair(host, measurer, Modifier.matchParentSize(), dark, theme)
        MarkNodes(host, Modifier.matchParentSize())
        if (interactive) FocusOverlay(host, readout, brush == BrushMode.Select, theme?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328))
        host.error?.let { PlotFailure(it, dark) }
        if (loading != null) loading() else if (empty != null && spec.isEmpty) empty()
        val hits = readout.hits
        if (tooltip != null && hits.isNotEmpty()) {
            val first = hits.first()
            PlotPopup(host.anchorOf(first), readout.hitsFromTouch) { tooltip(hits) }
        }
    }
}

/** The scene in the graphics layer, to know when it must be recorded again. */
private class Drawn {
    var scene: Scene? = null
    var size: Size = Size.Zero
    val images = ImageCache()
}

/**
 * Fills the space that the parent offers. In a parent with no end, such as a scrolling column, there is nothing to
 * fill, so the plot takes a default size there.
 */
private fun Modifier.plotSize(): Modifier = layout { measurable, constraints ->
    fun pick(isBounded: Boolean, least: Int, most: Int, default: Dp) = if (isBounded) most else maxOf(least, default.roundToPx())
    val w = pick(constraints.hasBoundedWidth, constraints.minWidth, constraints.maxWidth, 320.dp)
    val h = pick(constraints.hasBoundedHeight, constraints.minHeight, constraints.maxHeight, 240.dp)
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(w, h) { placeable.place(0, 0) }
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
    stagger: Boolean = false,
    block: CartesianScope.() -> Unit,
) {
    val spec by remember(block) { derivedStateOf { plot(block) } }
    Plot(spec, modifier, state, readout, dark, animate, interactive, tooltip, empty, hover, brush, wheelZoom, loading, stagger)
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

    /**
     * The marks in the box become the selection. The box stays, and a drag moves it or one of its sides. It goes away when the
     * selection or the zoom changes in another way.
     */
    Select,

    /** The brush draws a free outline, and the marks inside become the selection. */
    Lasso,
}

/** Which marks the tooltip of a [Plot] shows. */
public enum class HoverMode {
    /** The mark nearest to the pointer, within 24 dp. */
    Nearest,

    /** For each series, the mark nearest in x to the pointer: a shared tooltip. */
    SharedX,
}

/** One invisible node per mark, at its place, so a screen reader can move through the marks. */
@Composable
private fun MarkNodes(host: PlotHost, modifier: Modifier) {
    val keys = host.nodeKeys
    if (keys.isEmpty()) return
    // Composition reads only the keys. A pan changes the places, which the layout below reads.
    Layout(
        content = {
            keys.forEachIndexed { i, mark ->
                key(mark) { Spacer(Modifier.semantics { contentDescription = host.frame?.marks?.getOrNull(i)?.text.orEmpty() }) }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val bounds = host.frame?.markBounds.orEmpty()
        val placeables = measurables.mapIndexed { i, child ->
            val b = bounds.getOrNull(i)
            child.measure(Constraints.fixed(((b?.width ?: 0f) * density).roundToInt().coerceAtLeast(1), ((b?.height ?: 0f) * density).roundToInt().coerceAtLeast(1)))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, p -> bounds.getOrNull(i)?.let { p.place((it.left * density).roundToInt(), (it.top * density).roundToInt()) } }
        }
    }
}

/** The line at the x value under the pointer of any linked plot, with the value on the axis. */
@Composable
private fun Crosshair(host: PlotHost, measurer: TextMeasurer, modifier: Modifier, dark: Boolean, theme: Theme?) {
    val ink = theme?.typography?.legend?.color?.toColor() ?: if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    val paper = theme?.background?.toColor() ?: if (dark) Color(0xFF1E1E1E) else Color.White
    Spacer(
        modifier.drawBehind {
            val x = host.crosshair ?: return@drawBehind
            val frame = host.frame ?: return@drawBehind
            val line = frame.lineAt(x) ?: return@drawBehind
            drawLine(ink.copy(alpha = 0.6f), Offset(line.left, line.top) * density, Offset(line.right, line.bottom) * density, 1.dp.toPx())
            val label = measurer.measure(frame.xText(x), TextStyle(color = paper, fontSize = 11.sp, textDirection = TextDirection.ContentOrLtr), maxLines = 1)
            val pad = 4.dp.toPx()
            val box = Size(label.size.width + 2 * pad, label.size.height + pad)
            // Below an upright line, and next to a flat one on a flipped plot, on the side of its axis. It stays inside of the plot.
            val isUpright = line.left == line.right
            val at = if (isUpright) Offset(line.left * density - box.width / 2, line.bottom * density) else Offset(if (host.isRightToLeft) line.right * density else line.left * density - box.width, line.top * density - box.height / 2)
            val corner = Offset(at.x.coerceIn(0f, maxOf(0f, size.width - box.width)), at.y.coerceIn(0f, maxOf(0f, size.height - box.height)))
            drawRoundRect(ink, corner, box, CornerRadius(3.dp.toPx()))
            drawText(label, topLeft = corner + Offset(pad, pad / 2))
        },
    )
}

/** A default loading state: a short line in the middle of the plot, read by screen readers. */
@Composable
public fun PlotLoading(dark: Boolean = isSystemInDarkTheme()) {
    val color = LocalPlotTheme.current?.typography?.caption?.color?.toColor() ?: if (dark) Color(0xFFA0A0A0) else Color(0xFF6B6B6B)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(currentPlotLocale().words.loading, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = TextStyle(color = color, fontSize = 13.sp))
    }
}

/** The default empty state: a short line in the middle of the plot. */
@Composable
public fun PlotEmpty(dark: Boolean = isSystemInDarkTheme()) {
    val color = LocalPlotTheme.current?.typography?.caption?.color?.toColor() ?: if (dark) Color(0xFFA0A0A0) else Color(0xFF6B6B6B)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(currentPlotLocale().words.noData, style = TextStyle(color = color, fontSize = 13.sp))
    }
}

/** The brush, the focus ring around a focused plot or figure, a ring around the focused mark, and the live region for announcements. */
@Composable
internal fun BoxScope.FocusOverlay(host: InputTarget, readout: PlotReadout, keepsBox: Boolean, ink: Color) {
    val announcement = readout.announcement
    Spacer(
        Modifier.matchParentSize()
            .semantics {
                if (announcement.isNotEmpty()) {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                }
            }
            .drawBehind {
                drawBrush(host, keepsBox, ink)
                if (!host.isFocused) return@drawBehind
                val w = 2.dp.toPx()
                drawRoundRect(ink, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(4.dp.toPx()), style = ComposeStroke(w))
                val mark = readout.focusedMark ?: return@drawBehind
                val hit = readout.hits.firstOrNull { it.key == mark } ?: return@drawBehind
                drawCircle(ink, 8.dp.toPx(), Offset(hit.x * density, hit.y * density), style = ComposeStroke(w))
            },
    )
}

/**
 * Shows [content] in a popup next to [anchor], a point in pixels in the parent. With [touch] it sits 48 dp above the
 * point, so the finger does not cover it. It flips below the point and moves sideways at the window edges. A tooltip
 * of your own can use it.
 */
@ExperimentalKitePlotApi
@Composable
public fun PlotPopup(anchor: Offset, touch: Boolean, content: @Composable () -> Unit) {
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
