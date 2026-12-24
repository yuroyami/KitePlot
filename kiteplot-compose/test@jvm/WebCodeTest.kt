/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.compose

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The toolchain runs no tests for Kotlin/JS, so this one reads the code. */
class WebCodeTest {
    private val files = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "project.yaml").exists() }.listFiles()!!
        .flatMap { module -> listOf("src@js", "src@web").flatMap { File(module, it).walk().filter { f -> f.extension == "kt" } } }

    @Test
    fun noCallFollowsANewObjectDirectly() {
        val wrong = files.flatMap { f -> Regex("""new [\w.]+\([^()]*\)\.\w+\(""").findAll(f.readText()).map { "${f.name}: ${it.value}" } }
        assertEquals(emptyList(), wrong, "Kotlin/JS writes new X().y() as new (X().y)()")
    }

    @Test
    fun javaScriptCodeDeclaresNoNameOfItsKotlinFunction() {
        val code = Regex("""fun \w+\(([^)]*)\)[^=\n]*= js\(\s*"{3}(.*?)"{3}""", RegexOption.DOT_MATCHES_ALL)
        val found = files.flatMap { f -> code.findAll(f.readText()).map { f to it } }
        assertTrue(found.size >= 5, "found ${found.size}")
        for ((file, match) in found) {
            val outer = match.groupValues[1].split(',').map { it.substringBefore(':').trim() }.toSet()
            val inner = Regex("""function\(([^)]*)\)|var (\w+)""").findAll(match.groupValues[2])
                .flatMap { it.groupValues[1].split(',') + it.groupValues[2] }.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            assertEquals(emptySet(), outer intersect inner, "Kotlin/JS renames these on the outside only, in ${file.name}")
        }
    }
}
