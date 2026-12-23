# Changelog

## Unreleased

First version. Nothing is published yet.

- `kiteplot-core`: data tables, scales, ticks, labels, colors, stats, the plot grammar with about 40 marks and 18 recipes,
  figures and facets, live streams, math labels, and the scene that every renderer draws.
- `kiteplot-3d` draws surfaces, meshes, points and lines into the same scene, seen from any side.
- `describe { }` sets the text of a row for tooltips and screen readers, on every mark.
- `shape` draws a filled shape with holes for each row, and a pointer finds the shape it is inside.
- Screen readers and SVG labels include the marks made with `markOf`.
- `kiteplot-geo` draws maps with regions, symbols, routes and a graticule. It has nine map projections and a GeoJSON reader that never throws for a bad file.
- `kiteplot-finance` has the common indicators, Heikin-Ashi candles, and Renko, Kagi, point and figure, volume profile and depth charts.
- `kiteplot-hierarchy` draws trees as treemap, icicle, sunburst and circle packing charts. `cluster` and `dendrogram` show which rows are alike, and `clusteredHeatmap` puts them around a matrix.
- Shapes can show their label inside, with `showLabels`.
- Fix: `showInLegend = false` now also hides the categories, shapes and sizes of the layer.
- `kiteplot-network` draws links as Sankey, alluvial, chord, arc and force-directed graph charts.
- `kiteplot-sonify` turns a plot into sound: a high value is a high tone, and short cues mark the lowest and the highest value.
- `kiteplot-compose-sound` plays that sound: with the S key, with a screen reader action, and one tone for each mark that the arrow keys reach.
- `hideGrid()` turns off the grid lines of one axis.
- `waffle` shows shares of a whole as squares that people can count, and `pictogram` shows amounts as rows of icons.
- `vennDiagram` and `eulerDiagram` in `kiteplot-hierarchy` show what sets have in common.
- `ternary`, `parallel` and `smithChart` add coordinate systems. `bodePlot`, `nyquist` and `nichols` show a frequency response.
- A selection now shows: the marks outside of it fade to `Theme.unselectedAlpha`.
- `PlotLink` joins plots, so they share a zoom, a selection and a line at the pointer.
- The box of `BrushMode.Select` stays after the brush, with handles to move and resize it.
- `BrushMode.Lasso` selects marks inside a free outline.
- A long press on a legend entry shows only that series, and a mouse over it fades the others.
- `calendar` on a time axis leaves out the hours when a market is closed.
- `colorRange` sets the ends and the center of a color scale.
- `pairPlot` and `correlationMatrix` give a first look at a table of numbers.
- `kiteplot-render-raster` writes PNG files and `kiteplot-render-svg` writes SVG documents, both with no UI.
- `PlotAnimation` writes a moving plot as a GIF, APNG or WebP file.
- `kiteplot-dataframe` turns a Kotlin DataFrame into a table for a plot.
- `kiteplot-notebook` shows plots in Kotlin Notebook and Jupyter.
- An axis of whole days has no ticks for hours, and an axis of counts or whole numbers has no fractions.
- Points on a time axis have room at both ends.
- A live line draws a slope as a straight line.
- A pan and an animation between two plots take much less memory and time. The text of a mark is written when somebody reads it.
- `toPng` writes a plot or a figure as a PNG file in one call.
- `kiteplot-compose` draws a `Plot` or a `Figure` with zoom, pan, tooltips, selection, keyboard input and animation.
- `kiteplot-compose-3d` shows a `Plot3D` that people turn, zoom and move with fingers, a mouse or the keyboard.
- `kiteplot-test` compares scenes and images with stored ones.
- A function shows over the whole range from `from` to `to`, also when no other mark fills that range.
- The first and the last error bar have room for their caps.
- A bump chart has no ticks between two ranks.
- A colorbar has round labels, about five of them, in place of the lowest, middle and highest value.
- With `equalAspect`, the title of the y axis stays beside the panel.
- An SVG draws neighbors of one color in a filled contour or a 3D surface as one outline, so the file is much smaller.
- The gallery shows every chart with its code: as a page of the docs, as a desktop app and as a web page.
- The `Figure` composable takes the theme in `LocalPlotTheme`, so it follows `MaterialPlotTheme`.
- A plot can animate into a plot with other kinds of axes, such as from dates to numbers. Before, this stopped the app.
- A tooltip shows the name of a layer only when you gave it one. Before, a line without a name read "line 1: ...".
- A `Figure` shows a tooltip for the mark under the mouse or under a tap. `FigureFrame.nearest` finds the mark in your own code.
- The panels of a figure frame keep the order of the spec, also when an inset comes first. The summary covers insets too.
- One named layer has a legend when it stands next to a layer of another color, such as a mean over candles.
- The legend has no entry for a layer without a name. Before, a line with a color of its own showed as "line 2".
- A 3D plot keeps turning for a moment after a quick drag. A press stops it, and `animate = false` turns it off.
- A `Figure` has zoom, pan and a brush in each panel. The panels that share an axis zoom together. `FigureState` holds the zoom and the selection.
- `FigurePipeline` keeps what it read from the data, so a new size or a zoom does not read the data again.
- The names in `networkGraph` stay above their nodes, also when a node is large.
- The gallery also shows price charts, trees, networks, maps and 3D plots.
- A figure keeps the axis titles of small panels while there is room. Before, `pairPlot` did not name its variables at common sizes.
- After a deep zoom, the tooltip of a large mark stays at the pointer. Before, it moved to the edge of the window.
- `shareSelection` in a figure makes a selection cover the same rows in every panel. `pairPlot` uses it.
- A selected bar, box or cell stands for the data rows in it, in a figure and in plots with a `PlotLink`. Before, the number of a bar selected an unrelated row in the other plots. `PlotFrame.rowIds` gives the rows in your own code.
- The legend of a `Figure` hides, isolates and highlights a series in every panel, and the arrow keys move through the marks of all panels.
- `legend = FigureLegend.PerPanel` in a figure gives each panel its own legend and its own colors.
