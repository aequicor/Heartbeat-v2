package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage.Format
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private fun field(type: String) = buildJsonObject { put("type", type) }

private fun nullable(type: String) = buildJsonObject {
    putJsonArray("type") {
        add(type)
        add("null")
    }
}

private fun array(item: JsonObject) = buildJsonObject {
    put("type", "array")
    put("items", item)
}

private fun record(vararg required: String, properties: JsonObject) = buildJsonObject {
    put("type", "object")
    put("properties", properties)
    put("additionalProperties", false)
    if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(it) } }
}

private val text = field("string")
private val integer = field("integer")
private val flag = field("boolean")
private val strings = array(text)

private val hypotheses = array(record(properties = buildJsonObject {
    put("name", text)
    put("description", text)
    put("prompt", text)
    putJsonObject("files") {
        put("type", "object")
        put("additionalProperties", nullable("string"))
    }
}))

private val criteria = array(record("title", "levels", properties = buildJsonObject {
    put("title", text)
    put("description", text)
    put("levels", strings)
    put("weight", field("number"))
    put("gate", nullable("integer"))
}))

private val checks = array(record("title", "path", "text", "count", properties = buildJsonObject {
    put("title", text)
    put("path", text)
    put("text", text)
    put("count", integer)
    put("counterexample", flag)
    put("fixture", text)
    put("click", text)
    put("uncovered", flag)
}))

private val rows = array(record("id", "level", "evidence", properties = buildJsonObject {
    put("id", integer)
    put("level", nullable("integer"))
    put("evidence", text)
    put("attempt", text)
    put("alternative", text)
    put("alternativeResult", text)
}))

private val edits = array(record("line", "replacement", properties = buildJsonObject {
    put("line", integer)
    put("replacement", text)
}))

private val files = array(record("source", "edits", properties = buildJsonObject {
    put("source", integer)
    put("edits", edits)
}))

private fun envelope(key: String, value: JsonObject) = record(key, properties = buildJsonObject { put(key, value) })

internal fun Format.submissionSchema(): String? = when (this) {
    Format.Text, Format.Command -> null
    Format.Exclusions -> envelope("paths", strings)
    Format.Hypotheses -> envelope("hypotheses", hypotheses)
    Format.Discussion -> record(properties = buildJsonObject {
        put("reply", text)
        put("hypotheses", hypotheses)
    })
    Format.Criteria -> record("criteria", properties = buildJsonObject {
        put("criteria", criteria)
        put("checks", checks)
        put("uncovered", strings)
    })
    Format.Assessment -> record(properties = buildJsonObject {
        put("rows", rows)
        put("reportMarkdown", text)
        put("checks", strings)
        put("regressions", strings)
        putJsonObject("compilation") {
            put("type", "string")
            putJsonArray("enum") {
                add("passed")
                add("failed")
                add("unknown")
            }
        }
        put("compilerError", text)
    })
    Format.Regressions -> envelope("regressions", strings)
    Format.Edits -> envelope("edits", edits)
    Format.Files -> envelope("files", files)
}?.toString()
