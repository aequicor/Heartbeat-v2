package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal fun Hypothesis.promptDetails(refining: Boolean, originalPrompt: String? = null): String = buildJsonObject {
    put("name", name)
    put("prompt", prompt)
    put("description", description)
    put("files", Json.encodeToJsonElement(files))
    if (refining) {
        if (!originalPrompt.isNullOrBlank() && originalPrompt != prompt) put("originalPrompt", originalPrompt)
        put("conversation", Json.encodeToJsonElement(conversation))
        put("attachments", Json.encodeToJsonElement(attachments))
        put("fileAttachments", Json.encodeToJsonElement(fileAttachments.map { it.metadataJson() }))
    }
}.toString()

internal fun Experiment.hypothesisChatPrompt(draft: Hypothesis, instruction: String): PromptMessage {
    val systemOnly = copy(templates = prompts.copy(refinement = ""))
    val system = systemOnly.render(PromptStage.Refinement, PromptContext(refinement = draft))
    return system.copy(
        body = buildString {
            append(system.body.ifBlank { hypothesisFileList(system.attachedFiles.positionsById()) })
            append("\n\n<hypothesis>\n")
            append(draft.promptDetails(refining = true, originalPrompt = prompt))
            append("\n</hypothesis>\n\n<request>\n")
            append(instruction)
            append("\n</request>")
        },
        contract = hypothesesContract(limit = 1, discussion = true),
        format = PromptMessage.Format.Discussion,
        attachedFiles = (system.attachedFiles + draft.fileAttachments).distinctBy { it.id },
    )
}
