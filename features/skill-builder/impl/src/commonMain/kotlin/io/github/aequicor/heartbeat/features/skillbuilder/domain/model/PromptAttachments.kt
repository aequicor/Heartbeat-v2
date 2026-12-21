package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment.Details
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object PromptAttachments {

    const val Prompt = "params.prompt_attachments"
    const val Expected = "params.expected_attachments"
    const val Stage = "attachments"
}

/** Resolve the same explicitly referenced sources for rendering and for the transport. */
internal fun Experiment.stageAttachments(stage: PromptStage): Map<String, Details> = buildMap {
    val promptReferenced = includes(stage, PromptAttachments.Prompt)
    if (promptReferenced) put(PromptAttachments.Prompt, promptDetails)
    if (includes(stage, PromptAttachments.Expected)) put(PromptAttachments.Expected, expectedDetails)
    if (includes(stage, PromptAttachments.Stage)) {
        val instruction = detailsFor(stage)
        // An old template's attachment token included the common pool. Do not duplicate it
        // if that template has since been updated to refer to the prompt's own field.
        val scoped = if (promptReferenced || attachments.isEmpty()) instruction else includeLegacy(instruction)
        put(PromptAttachments.Stage, scoped)
    }
}

private fun Experiment.includeLegacy(instruction: Details): Details {
    fun key(name: String) = if (name in instruction.attachments) "legacy/$name" else name
    val previous = attachments.mapKeys { key(it.key) }
    return Details(
        previous + instruction.attachments,
        deferred.map(::key).toSet() + instruction.deferred,
        instruction.files,
    )
}

// A slash is not allowed in attachment names. This ID is a map key, never the staged file's path.
internal fun attachmentKey(field: String, name: String): String =
    if (field == PromptAttachments.Stage) name else "$field/$name"

internal fun Map<String, Details>.transport(): Details {
    val values = mutableMapOf<String, String>()
    val files = mutableSetOf<String>()
    for ((field, details) in this) {
        require(details.attachments.keys.containsAll(details.deferred)) { "Вложение для передачи файлом отсутствует." }
        for ((name, text) in details.attachments) {
            val id = attachmentKey(field, name)
            require(id !in values) { "Имена вложений совпадают." }
            values[id] = text
            if (name in details.deferred) files.add(id)
        }
    }
    return Details(values, files)
}

/** Number files in the same order as the outgoing ACP blocks, even when names coincide. */
internal fun List<PromptAttachment>.positionsById(): Map<String, Int> =
    mapIndexed { index, file -> file.id to index + 1 }.toMap()

internal fun Experiment.hypothesisFileList(
    positions: Map<String, Int>,
    renderedFields: Set<String> = emptySet(),
): String = buildString {
    if (positions.isEmpty()) return@buildString
    fun group(field: String, tag: String, details: Details) {
        if (field in renderedFields || details.files.isEmpty()) return
        append("\n\n<$tag>\n")
        for (file in details.files.distinctBy { it.id }) {
            append(positions.getValue(file.id)).append(". ").append(quoted(file.name))
            if (file.deferred) append(" (deferred)")
            append('\n')
            file.description?.takeIf(String::isNotBlank)?.let {
                append("   description: ").append(quoted(it)).append('\n')
            }
        }
        append("</$tag>")
    }
    group(PromptAttachments.Stage, "hypothesis_attachments", hypothesisDetails)
    group(PromptAttachments.Prompt, "task_attachments", promptDetails)
    group(PromptAttachments.Expected, "expected_attachments", expectedDetails)
}

// User-supplied metadata must stay on one line and cannot close the surrounding section.
private fun quoted(value: String): String = Json.encodeToString(value).replace("<", "\\u003c")

internal fun PromptAttachment.metadataJson(position: Int? = null): JsonObject = buildJsonObject {
    if (position != null) put("position", position)
    put("name", name)
    mimeType?.takeIf(String::isNotBlank)?.let { put("mimeType", it) }
    put("sizeBytes", sizeBytes)
    description?.takeIf(String::isNotBlank)?.let { put("description", it) }
    if (deferred) put("deferred", true)
}
