/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AlluvialTest {
    private class Person(val before: String, val after: String, val later: String, val weight: Double = 1.0)

    private val people = listOf(Person("Yes", "No", "No"), Person("Yes", "Yes", "No"), Person("No", "Yes", "Yes", 3.0), Person("Yes", "No", "No"))
    private val stages = listOf(Stage<Person>("Before") { it.before }, Stage("After") { it.after }, Stage("Later") { it.later })

    @Test
    fun groupsWithOneNameInTwoStagesAreTwoNodes() {
        val a = alluvial(people, stages) { it.weight }
        val nodes = a.layout.nodes.map { Triple(it.column, a.names.getValue(it), it.value) }.toSet()
        assertEquals(setOf(Triple(0, "Yes", 3.0), Triple(0, "No", 3.0), Triple(1, "No", 2.0), Triple(1, "Yes", 4.0), Triple(2, "No", 3.0), Triple(2, "Yes", 3.0)), nodes)
    }

    @Test
    fun aBandKeepsItsOrigin() {
        val a = alluvial(people, stages) { it.weight }
        // "Yes" after holds one person from "Yes" and three from "No".
        val out = a.layout.links.filter { it.from.column == 1 && a.names[it.from] == "Yes" }.associate { a.originOf.getValue(it.link) to it.link.value }
        assertEquals(mapOf("Yes" to 1.0, "No" to 3.0), out)
    }

    @Test
    fun rowsWithoutAWeightDoNotCount() {
        assertEquals(0, alluvial(people, stages) { Double.NaN }.layout.nodes.size)
        assertFailsWith<IllegalArgumentException> { alluvial(people, stages.take(1)) { 1.0 } }
    }
}
