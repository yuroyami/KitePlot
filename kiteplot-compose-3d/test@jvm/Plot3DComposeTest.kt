/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose.three

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteplot.ValueGrid
import io.github.yuroyami.kiteplot.three.Frame3D
import io.github.yuroyami.kiteplot.three.Projection3D
import io.github.yuroyami.kiteplot.three.Renderer3D
import io.github.yuroyami.kiteplot.three.View3D
import io.github.yuroyami.kiteplot.three.plot3D
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class Plot3DComposeTest {
    private val spec = plot3D { title = "Hill"; surface(ValueGrid.of(20, 20) { c, r -> sin(c / 5.0) * sin(r / 5.0) }) }

    @Test
    fun aDragTurnsThePlotAndADoubleTapResetsIt() = runComposeUiTest {
        val state = Plot3DState()
        setContent { Plot3D(spec, Modifier.size(300.dp).testTag("plot"), state, dark = false) }
        onNodeWithContentDescription("Hill", substring = true).assertExists()
        val before = onNodeWithTag("plot").captureToImage().toPixelMap()
        assertTrue((0 until before.width).map { before[it, before.height / 2] }.distinct().size > 10, "the surface is drawn")
        onNodeWithTag("plot").performTouchInput { down(center); moveBy(Offset(width / 6f, 0f)); moveBy(Offset(0f, height / 12f)); advanceEventTime(200); up() }
        runOnIdle {
            assertEquals(-90.0, state.view.azimuth, 0.01, "a sixth of the width is 30 degrees")
            assertEquals(45.0, state.view.elevation, 0.01)
        }
        val after = onNodeWithTag("plot").captureToImage().toPixelMap()
        assertTrue((0 until after.width step 5).any { after[it, after.height / 2] != before[it, before.height / 2] }, "the picture follows")
        onNodeWithTag("plot").performTouchInput { doubleClick() }
        runOnIdle { assertEquals(state.home, state.view) }
    }

    @Test
    fun aMovingPlotIsCoarseAndGetsSharpAtRest() = runComposeUiTest {
        val state = Plot3DState()
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { Plot3D(spec, Modifier.size(150.dp).testTag("plot"), state, dark = false) } }
        fun picture() = onNodeWithTag("plot").captureToImage().toPixelMap().let { p -> List(p.width * p.height) { p[it % p.width, it / p.width] } }
        val first = picture()
        mainClock.autoAdvance = false
        state.view = state.home.orbited(1.0, 0.0)
        mainClock.advanceTimeBy(50)
        val moving = picture()
        assertNotEquals(first, moving)
        mainClock.advanceTimeBy(500)
        val rest = picture()
        assertNotEquals(moving, rest)
        // Back at the first view and at rest, the picture is the first one.
        state.view = state.home
        mainClock.advanceTimeBy(500)
        assertEquals(first, picture())
    }

    @Test
    fun aRendererDrawsTheMarksAtThePixelsOfTheScreen() = runComposeUiTest {
        val state = Plot3DState()
        val sizes = ArrayList<Pair<Int, Int>>()
        val green = object : Renderer3D {
            override fun render(frame: Frame3D): IntArray {
                sizes += frame.width to frame.height
                return IntArray(frame.width * frame.height) { 0xFF00FF00.toInt() }
            }
        }
        setContent { CompositionLocalProvider(LocalDensity provides Density(2f)) { Plot3D(spec, Modifier.size(100.dp).testTag("plot"), state, dark = false, renderer = green) } }
        assertEquals(Color.Green, onNodeWithTag("plot").captureToImage().toPixelMap()[100, 100])
        val drawn = sizes.size
        runOnIdle { state.view = View3D.Top }
        waitForIdle()
        assertTrue(sizes.size > drawn, "a turn draws again")
        assertEquals(setOf(200 to 200), sizes.toSet())
    }

    @Test
    fun aQuickDragKeepsTurningAndAPressStopsIt() = runComposeUiTest {
        val state = Plot3DState()
        val still = Plot3DState()
        setContent {
            Column {
                Plot3D(spec, Modifier.size(300.dp).testTag("plot"), state, dark = false)
                Plot3D(spec, Modifier.size(300.dp).testTag("still"), still, dark = false, animate = false)
            }
        }
        fun drag(tag: String) = onNodeWithTag(tag).performTouchInput { swipe(center, center + Offset(width / 6f, 0f), durationMillis = 100) }
        drag("still")
        runOnIdle { assertEquals(-90.0, still.view.azimuth, 0.01) }
        mainClock.autoAdvance = false
        drag("plot")
        assertEquals(-90.0, state.view.azimuth, 0.5)
        mainClock.advanceTimeBy(100)
        val moving = state.view.azimuth
        assertTrue(moving < -95, "the turn goes on: $moving")
        onNodeWithTag("plot").performTouchInput { down(center) }
        val held = state.view
        mainClock.advanceTimeBy(1_000)
        assertEquals(held, state.view)
        onNodeWithTag("plot").performTouchInput { up() }
        drag("plot")
        mainClock.advanceTimeBy(5_000)
        val rest = state.view
        // 300 degrees per second that slow down over 0.3 seconds come to 90 degrees.
        assertEquals(120.0, (held.azimuth - rest.azimuth).mod(360.0), 15.0)
        mainClock.advanceTimeBy(1_000)
        assertEquals(rest, state.view)
    }

    @Test
    fun theWheelZoomsAtThePointerAndAPinchZooms() = runComposeUiTest {
        val state = Plot3DState()
        setContent { Plot3D(spec, Modifier.size(300.dp).testTag("plot"), state) }
        onNodeWithTag("plot").performMouseInput { moveTo(Offset(width * 0.75f, height * 0.5f)); scroll(-2f) }
        runOnIdle {
            assertTrue(state.view.zoom > 1.1, "${state.view}")
            assertTrue(state.view.panX < 0, "the point under the mouse stays")
            state.reset()
        }
        onNodeWithTag("plot").performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(80f, 0f), center + Offset(20f, 0f), center + Offset(80f, 0f))
        }
        runOnIdle {
            assertTrue(state.view.zoom > 2, "${state.view}")
            assertEquals(state.home.azimuth, state.view.azimuth, "two fingers do not turn the plot")
        }
    }

    @Test
    fun keysTurnMoveAndZoom() = runComposeUiTest {
        val state = Plot3DState()
        setContent { Plot3D(spec, Modifier.size(300.dp).testTag("plot"), state) }
        onNode(isFocusable()).requestFocus()
        onNodeWithTag("plot").performKeyInput { pressKey(Key.DirectionLeft); pressKey(Key.DirectionDown) }
        runOnIdle { assertEquals(View3D(azimuth = -55.0, elevation = 35.0), state.view) }
        onNodeWithTag("plot").performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionRight); keyUp(Key.ShiftLeft); pressKey(Key.Equals) }
        runOnIdle { assertTrue(state.view.panX > 0 && state.view.zoom == 1.25, "${state.view}") }
        onNodeWithTag("plot").performKeyInput { pressKey(Key.Escape) }
        runOnIdle { assertEquals(state.home, state.view) }
    }

    @Test
    fun theTooltipFollowsTheMouseAndATapAndNeverShowsAnOldView() = runComposeUiTest {
        val state = Plot3DState()
        setContent { Plot3D(spec, Modifier.size(300.dp).testTag("plot"), state) }
        onNodeWithTag("plot").performMouseInput { moveTo(center) }
        fun text() = onNodeWithText("z ", substring = true).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val first = text()
        runOnIdle { state.view = View3D.Top }
        assertNotEquals(first, text(), "a turn under a resting mouse shows the value of the new place")
        onNodeWithTag("plot").performMouseInput { exit() }
        onNodeWithText("z ", substring = true).assertDoesNotExist()
        onNodeWithTag("plot").performTouchInput { click(center) }
        onNodeWithText("z ", substring = true).assertExists()
        onNodeWithTag("plot").performTouchInput { down(center); moveBy(Offset(60f, 40f)); up() }
        onNodeWithText("z ", substring = true).assertDoesNotExist()
    }

    @Test
    fun aSavedViewComesBack() {
        val saver = Plot3DState.saver()
        for (view in listOf(View3D(10.0, 20.0, 2.0, 0.1, -0.1), View3D(projection = Projection3D.Perspective(50.0)))) {
            val saved = with(saver) { SaverScope { true }.save(Plot3DState().apply { this.view = view }) }!!
            assertEquals(view, saver.restore(saved)!!.view)
        }
    }
}
