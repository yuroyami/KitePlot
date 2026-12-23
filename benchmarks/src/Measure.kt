/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.benchmarks

import java.lang.management.ManagementFactory

/** What one frame of a scenario takes: the bytes of new objects, and the middle time of all frames. */
class Cost(val bytes: Long, val millis: Double)

private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

/**
 * Runs [scenario] until the JIT has compiled it, then measures [rounds] rounds. The bytes are those of the best
 * round, because a late compilation can add to a round and nothing can take away from it.
 */
fun measure(scenario: Scenario, rounds: Int = 5): Cost {
    var i = 0
    repeat(scenario.frames * 3) { scenario.frame(i++) }
    val id = Thread.currentThread().threadId()
    val times = ArrayList<Long>()
    val bytes = (0 until rounds).minOf {
        val before = threads.getThreadAllocatedBytes(id)
        repeat(scenario.frames) {
            val start = System.nanoTime()
            scenario.frame(i++)
            times += System.nanoTime() - start
        }
        (threads.getThreadAllocatedBytes(id) - before) / scenario.frames
    }
    return Cost(bytes, times.sorted()[times.size / 2] / 1e6)
}
