/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.pipeline

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * The places where a long build can stop for a moment. On the web, a build shares its one thread with the page, so
 * [pause] gives the page a turn. With no [pause], the build runs to its end at once.
 */
internal class Steps(val pause: (suspend () -> Unit)?) {
    /** Runs [body] for each number below [n], with a chance to pause after each [CHUNK]. */
    suspend inline fun each(n: Int, body: (Int) -> Unit) {
        var i = 0
        while (i < n) {
            val end = minOf(n, i + CHUNK)
            while (i < end) body(i++)
            pause?.invoke()
        }
    }

    suspend inline fun next() {
        pause?.invoke()
    }

    companion object {
        /** So many rows take well under a millisecond. */
        const val CHUNK = 4096

        val None = Steps(null)

        /** Runs [block] to its end. It must not pause. */
        fun <T> now(block: suspend (Steps) -> T): T {
            var out: Result<T>? = null
            suspend { block(None) }.startCoroutine(Continuation(EmptyCoroutineContext) { out = it })
            return checkNotNull(out) { "a build with no pause stopped" }.getOrThrow()
        }
    }
}
