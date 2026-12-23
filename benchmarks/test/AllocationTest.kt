/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.benchmarks

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Compares the memory of each frame with `benchmarks/allocations.txt`. More than 5% above the stored number fails.
 * KITEPLOT_RECORD_ALLOCATIONS=1 writes the file again, after a change that is worth its memory.
 */
class AllocationTest {
    private val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "benchmarks") }.first { File(it, "module.yaml").exists() }.resolve("allocations.txt")

    @Test
    fun noFrameTakesMoreMemoryThanBefore() {
        val now = scenarios().associate { it.name to measure(it, rounds = 8).bytes }
        now.forEach { (name, bytes) -> println("$bytes bytes: $name") }
        if (System.getenv("KITEPLOT_RECORD_ALLOCATIONS") == "1") file.writeText(now.entries.joinToString("\n", postfix = "\n") { "${it.value} ${it.key}" })
        val before = file.readLines().associate { it.substringAfter(' ') to it.substringBefore(' ').toLong() }
        assertEquals(before.keys, now.keys)
        // One KB of room keeps a very small number from failing on noise.
        val grown = now.filter { (name, bytes) -> bytes > before.getValue(name) * 1.05 + 1024 }
        assertTrue(grown.isEmpty(), grown.entries.joinToString("\n") { "${it.key}: ${before[it.key]} bytes before, ${it.value} now" })
    }
}
