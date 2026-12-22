/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.test

import io.github.yuroyami.kiteplot.scene.Group
import io.github.yuroyami.kiteplot.scene.Scene
import io.github.yuroyami.kiteplot.scene.SceneItem
import io.github.yuroyami.kiteplot.scene.SemanticAnchor
import io.github.yuroyami.kiteplot.scene.TextRun

/**
 * Fails with an [AssertionError] unless the text dump of [scene] is [expected]. The message names the first line
 * that differs, with both versions of it. Store the expected dump in the test, so a review shows each change.
 */
public fun assertSceneDump(expected: String, scene: Scene) {
    assertSameLines("scene dump", expected, scene.dump())
}

internal fun assertSameLines(what: String, expected: String, actual: String) {
    if (actual == expected) return
    val a = actual.lines()
    val e = expected.lines()
    val line = (0 until maxOf(a.size, e.size)).first { a.getOrNull(it) != e.getOrNull(it) }
    throw AssertionError(
        "$what differs at line ${line + 1}:\n  expected: ${e.getOrNull(line) ?: "(end)"}\n  actual:   ${a.getOrNull(line) ?: "(end)"}",
    )
}

/** Reads a scene the way a test needs it: texts, layers and semantic anchors. */
public class SceneInspector(public val scene: Scene) {
    /** The items of the layer [id], or an empty list when there is none. */
    public fun layer(id: String): List<SceneItem> = scene.layers.firstOrNull { it.id == id }?.items ?: emptyList()

    /** The ids of all layers, in drawing order. */
    public val layerIds: List<String> get() = scene.layers.map { it.id }

    /** Every text in the scene, in drawing order. */
    public val texts: List<String> get() = all().filterIsInstance<TextRun>().map { it.text }

    /** Every semantic anchor in the scene. */
    public val anchors: List<SemanticAnchor> get() = scene.anchors()

    /** The anchors with [role], such as "point" or "bar". */
    public fun anchorsWithRole(role: String): List<SemanticAnchor> = anchors.filter { it.role == role }

    /** The anchor whose bounds hold the scene point ([x], [y]), the smallest one when several do. */
    public fun anchorAt(x: Float, y: Float): SemanticAnchor? = anchors
        .filter { x >= it.bounds.left && x <= it.bounds.right && y >= it.bounds.top && y <= it.bounds.bottom }
        .minByOrNull { it.bounds.width * it.bounds.height }

    /** How many items of type [T] the scene has, groups included. */
    public inline fun <reified T : SceneItem> count(): Int = all().count { it is T }

    /** All items, with the items of groups in place of the groups. */
    public fun all(): List<SceneItem> = buildList {
        fun walk(items: List<SceneItem>) {
            for (item in items) if (item is Group) walk(item.items) else add(item)
        }
        scene.layers.forEach { walk(it.items) }
    }
}
