/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.interact

/**
 * What a person did to a figure: one [PlotView] for each panel. It is a plain value.
 * [io.github.yuroyami.kiteplot.pipeline.FigureFrame.reduce] gives the next value for an action, and keeps the panels
 * together that share an axis.
 */
public class FigureView private constructor(private val views: Map<Int, PlotView>) {
    public constructor() : this(emptyMap())

    /** The index of each panel whose view is not [PlotView.Initial]. */
    public val panels: Set<Int> get() = views.keys

    /** True when a panel shows a part of an axis. */
    public val isZoomed: Boolean get() = views.values.any { it.isZoomed }

    /** The view of the panel with the index [panel] in [io.github.yuroyami.kiteplot.FigureSpec.panels]. */
    public operator fun get(panel: Int): PlotView = views[panel] ?: PlotView.Initial

    /** This view with [view] for one [panel]. Panels that share an axis with it do not follow. */
    public fun with(panel: Int, view: PlotView): FigureView = FigureView(if (view == PlotView.Initial) views - panel else views + (panel to view))

    /** This view with every panel in full. Selections stay. */
    public fun unzoomed(): FigureView = views.keys.fold(this) { all, panel -> all.with(panel, all[panel].zoomedTo(null, null)) }

    override fun equals(other: Any?): Boolean = other is FigureView && other.views == views
    override fun hashCode(): Int = views.hashCode()
    override fun toString(): String = "FigureView($views)"

    public companion object {
        public val Initial: FigureView = FigureView()
    }
}
