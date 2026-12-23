/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yuroyami.kiteplot.color.Colormap
import io.github.yuroyami.kiteplot.color.Cvd
import io.github.yuroyami.kiteplot.color.CvdType
import io.github.yuroyami.kiteplot.color.Palette
import io.github.yuroyami.kiteplot.compose.BrushMode
import io.github.yuroyami.kiteplot.compose.Figure
import io.github.yuroyami.kiteplot.compose.FigureState
import io.github.yuroyami.kiteplot.compose.LocalPlotTheme
import io.github.yuroyami.kiteplot.compose.Plot
import io.github.yuroyami.kiteplot.compose.PlotState
import io.github.yuroyami.kiteplot.compose.three.Plot3D
import io.github.yuroyami.kiteplot.theme.Theme

private class Look(val dark: Boolean) {
    val back = if (dark) Color(0xFF121212) else Color.White
    val panel = if (dark) Color(0xFF1C1F23) else Color(0xFFF3F4F6)
    val chosen = if (dark) Color(0xFF2F3640) else Color(0xFFDDE3EA)
    val ink = if (dark) Color(0xFFE6EDF3) else Color(0xFF1F2328)
    val muted = if (dark) Color(0xFFA0A9B4) else Color(0xFF57606A)
}

/** How a reader sees the colors. A choice other than [All] simulates a type of color blindness. */
private enum class Vision(val label: String, val type: CvdType?) {
    All("All colors", null), Protan("No red", CvdType.Protan), Deutan("No green", CvdType.Deutan), Tritan("No blue", CvdType.Tritan);

    /** The theme that [Plot] would pick, with its palette and its colormap as this reader sees them. */
    fun theme(dark: Boolean): Theme? {
        val type = type ?: return null
        val base = Theme.default(dark)
        return base.copy(
            palette = Palette(base.palette.name, base.palette.colors.map { Cvd.simulate(it, type) }),
            colormap = Colormap.of(base.colormap.name, List(33) { Cvd.simulate(base.colormap.map(it / 32.0), type) }),
        )
    }
}

/** The gallery: a list of charts, the chosen chart to play with, and its code. A narrow window puts the list in a row on top. */
@Composable
fun Gallery() {
    val system = isSystemInDarkTheme()
    var dark by remember { mutableStateOf(system) }
    var entry by remember { mutableStateOf(entries.first()) }
    var vision by remember { mutableStateOf(Vision.All) }
    val look = Look(dark)
    val chart = @Composable { modifier: Modifier ->
        Chart(entry, look, vision, modifier, { dark = !dark }, { vision = Vision.entries[(vision.ordinal + 1) % Vision.entries.size] })
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(look.back)) {
        if (maxWidth < 700.dp) {
            Column {
                LazyRow(Modifier.fillMaxWidth().background(look.panel).padding(8.dp)) {
                    items(entries, key = { it.id }) { Choice(it, it === entry, look) { entry = it } }
                }
                chart(Modifier.weight(1f))
            }
        } else {
            Row {
                LazyColumn(Modifier.width(220.dp).background(look.panel).padding(8.dp)) {
                    for ((group, members) in entries.groupBy { it.group }) {
                        item(group) { BasicText(group, Modifier.padding(8.dp, 14.dp, 8.dp, 4.dp), TextStyle(look.muted, 12.sp, FontWeight.Bold)) }
                        items(members, key = { it.id }) { Choice(it, it === entry, look) { entry = it } }
                    }
                }
                chart(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Choice(entry: Entry, chosen: Boolean, look: Look, onClick: () -> Unit) {
    BasicText(
        entry.name,
        Modifier.clip(RoundedCornerShape(6.dp)).background(if (chosen) look.chosen else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = chosen }.padding(8.dp, 6.dp),
        TextStyle(look.ink, 14.sp),
    )
}

@Composable
private fun Button(text: String, look: Look, onClick: () -> Unit) {
    BasicText(
        text,
        Modifier.clip(RoundedCornerShape(6.dp)).background(look.panel).clickable(role = Role.Button, onClick = onClick).padding(12.dp, 6.dp),
        TextStyle(look.ink, 14.sp),
    )
}

@Composable
private fun Chart(entry: Entry, look: Look, vision: Vision, modifier: Modifier, onDark: () -> Unit, onVision: () -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(entry.name, Modifier.weight(1f), TextStyle(look.ink, 22.sp, FontWeight.Bold))
            Button(vision.label, look, onVision)
            Button(if (look.dark) "Light" else "Dark", look, onDark)
        }
        // Each chart starts in full, also after a zoom into the one before it.
        val plot = remember(entry) { entry.plot?.invoke() }
        val figure = remember(entry) { entry.figure?.invoke() }
        val space = remember(entry) { entry.plot3D?.invoke() }
        val theme = remember(vision, look.dark) { vision.theme(look.dark) }
        CompositionLocalProvider(LocalPlotTheme provides theme) {
            if (plot != null) Plot(plot, Modifier.fillMaxWidth().height(440.dp), remember(entry) { PlotState() }, dark = look.dark)
            if (figure != null) Figure(figure, Modifier.fillMaxWidth().height(440.dp), remember(entry) { FigureState() }, dark = look.dark, brush = if (figure.shareSelection) BrushMode.Select else BrushMode.Zoom)
            if (space != null) Plot3D(space, Modifier.fillMaxWidth().height(440.dp), dark = look.dark)
        }
        SelectionContainer {
            BasicText(
                sources[entry.id].orEmpty(),
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(look.panel).horizontalScroll(rememberScrollState()).padding(16.dp),
                TextStyle(look.ink, 13.sp, fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
            )
        }
    }
}
