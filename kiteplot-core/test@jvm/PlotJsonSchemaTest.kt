/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot

import io.github.yuroyami.kiteplot.json.PlotJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The published schema and the writer say the same. */
@OptIn(ExperimentalKitePlotApi::class)
class PlotJsonSchemaTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "docs/schema/plot-1.json") }.first { it.exists() }.let { Json.parseToJsonElement(it.readText()).jsonObject }

    /** Why [json] does not follow [schema], or null. It knows the words of JSON Schema that the file uses. */
    private fun problem(json: JsonElement, schema: JsonObject, at: String): String? {
        for ((word, rule) in schema) {
            val found: String? = when (word) {
                "\$ref" -> problem(json, root["\$defs"]!!.jsonObject[rule.jsonPrimitive.content.removePrefix("#/\$defs/")]!!.jsonObject, at)
                "type" -> "is not $rule".takeIf { (if (rule is JsonArray) rule else listOf(rule)).none { isA(json, it.jsonPrimitive.content) } }
                "const" -> "is not $rule".takeIf { json != rule }
                "enum" -> "is none of $rule".takeIf { json !in rule.jsonArray }
                "minimum" -> "is below $rule".takeIf { json.jsonPrimitive.double < rule.jsonPrimitive.double }
                "pattern" -> "does not match $rule".takeIf { !Regex(rule.jsonPrimitive.content).containsMatchIn(json.jsonPrimitive.content) }
                "minItems" -> "is too short".takeIf { json.jsonArray.size < rule.jsonPrimitive.int }
                "maxItems" -> "is too long".takeIf { json.jsonArray.size > rule.jsonPrimitive.int }
                "items" -> json.jsonArray.withIndex().firstNotNullOfOrNull { (i, e) -> problem(e, rule.jsonObject, "$at[$i]") }?.let { return it }
                "required" -> rule.jsonArray.firstOrNull { it.jsonPrimitive.content !in json.jsonObject }?.let { "has no $it" }
                "properties" -> rule.jsonObject.entries.firstNotNullOfOrNull { (k, s) -> json.jsonObject[k]?.let { problem(it, s.jsonObject, "$at.$k") } }?.let { return it }
                "additionalProperties" -> {
                    val more = json.jsonObject.filterKeys { it !in schema["properties"]?.jsonObject.orEmpty() }
                    if (rule is JsonObject) more.entries.firstNotNullOfOrNull { (k, v) -> problem(v, rule, "$at.$k") }?.let { return it } else "has ${more.keys}".takeIf { more.isNotEmpty() }
                }
                "anyOf" -> rule.jsonArray.map { problem(json, it.jsonObject, at) ?: return@map null }.takeIf { null !in it }?.let { "fits no case: $it" }
                "description", "title", "\$schema", "\$id", "\$defs" -> null
                else -> error("this check does not know '$word'")
            }
            if (found != null) return "$at $found"
        }
        return null
    }

    private fun isA(json: JsonElement, type: String) = when (type) {
        "object" -> json is JsonObject
        "array" -> json is JsonArray
        "string" -> json is JsonPrimitive && json.isString
        "boolean" -> json is JsonPrimitive && !json.isString && json.booleanOrNull != null
        "number" -> json is JsonPrimitive && !json.isString && json.doubleOrNull != null
        "integer" -> json is JsonPrimitive && !json.isString && json.doubleOrNull?.let { it % 1 == 0.0 } == true
        else -> json === JsonNull
    }

    @Test
    fun everyWrittenPlotFollowsTheSchema() {
        for ((name, plot) in PlotJsonExamples.all) {
            val json = PlotJson.write(plot, PlotJsonExamples.tables)
            assertEquals(null, problem(Json.parseToJsonElement(json), root, "$"), "$name:\n$json")
        }
        assertNotNull(problem(Json.parseToJsonElement("""{"kiteplot":1,"layers":[{"mark":"line","name":"a","colour":1}]}"""), root, "$"))
    }

    /** The examples use every setting of the schema, so a setting that only one side knows is found. */
    @Test
    fun theExamplesUseTheWholeSchema() {
        val used = HashSet<String>()
        fun walk(e: JsonElement) { when (e) { is JsonObject -> e.forEach { (k, v) -> used += k; walk(v) }; is JsonArray -> e.forEach(::walk); else -> {} } }
        for (plot in PlotJsonExamples.all.values) walk(Json.parseToJsonElement(PlotJson.write(plot, PlotJsonExamples.tables)))
        val known = HashSet<String>()
        fun names(e: JsonElement) { when (e) { is JsonObject -> { e["properties"]?.jsonObject?.keys?.let { known += it }; e.values.forEach(::names) }; is JsonArray -> e.forEach(::names); else -> {} } }
        names(root)
        val missing = known - used - setOf("\$schema")
        // PlotJsonTest has the locale. A key and the text of a tooltip are lambdas today, and the format has room for a column.
        assertEquals(setOf("locale", "key", "text"), missing, "settings that no example uses")
    }
}
