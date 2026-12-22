/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.mark

import io.github.yuroyami.kiteplot.pipeline.HitTester
import io.github.yuroyami.kiteplot.pipeline.PlotHit
import io.github.yuroyami.kiteplot.scene.TriangleMesh

/** The triangles of every row in one mesh, each row in its own color, as in a filled contour. */
internal object MeshMark : Mark("filled contour") {
    override val inSharedTooltip get() = false
    override val hasRows get() = false

    override fun MarkFrame.draw(canvas: MarkCanvas) {
        if (isPolar) return
        val meshes = layer.meshes ?: return
        val vertices = FloatList()
        val colors = IntList()
        for (i in 0 until layer.n) {
            val m = meshes[i]
            for (k in m.indices step 2) {
                at(plot.x.edgeOf(m[k]), edge(m[k + 1]))
                vertices.add(buf[0], buf[1])
                colors.add(layer.colorOf(i).argb)
            }
        }
        if (colors.size > 0) canvas.add(TriangleMesh(vertices.toArray(), colors.toArray()))
    }

    override fun MarkFrame.hit(tester: HitTester, px: Float, py: Float, radius: Float): PlotHit? = null
}
