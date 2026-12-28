package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** One interrupted batch. No project scans or copies of attached documents are needed to resume. */
@Serializable
internal data class GenerationPreparation(
    val replace: Boolean,
    val directory: String?,
    val exclusions: List<String>,
    val inputs: String,
)

internal fun Experiment.preparationInputs(): String = buildJsonObject {
    put("project", project)
    put("task", prompt)
    put("expected", expected)
    put("promptDetails", Json.encodeToJsonElement(promptDetails))
    put("expectedDetails", Json.encodeToJsonElement(expectedDetails))
    put("details", Json.encodeToJsonElement(preparationDetails))
    put("profile", Json.encodeToJsonElement(preparation))
    put("template", prompts.preparation)
    put("instructions", instructions.preparation)
    // Render custom placeholders deterministically, without random deferred-file names.
    put("body", copy(hypotheses = listOf(), drafts = mapOf()).forPreparation()
        .render(PromptStage.Preparation, preview = true).body)
}.toString().fingerprint()
