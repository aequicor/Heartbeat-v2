package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Check the JSON types without constructing or applying a draft, resolving ids or opening any files. */
internal fun JsonObject.checkChangeTypes() {
    listOf("name", "prompt", "expected", "rules", "platform").forEach { textField(it) }
    if (get("transferId") != JsonNull) textField("transferId")
    choice<ConflictPolicy>("conflictPolicy")
    listOf("limit", "hypothesesPerGeneration", "repeats", "criteriaLimit", "throughRepeatLimit")
        .forEach { integerField(it) }
    listOf("skipBaseline", "sharedPreparation", "throughHypothesesEnabled").forEach { booleanField(it) }
    listOf("templates", "instructions").forEach { child(it)?.values?.forEach { value -> value.wizardString() } }
    val files = child("attachments")
    files?.keys?.forEach { files.strings(it) }
    child("breakpoints")?.breakpointEdits()
    child("profiles")?.values?.forEach { item ->
        val profile = item.wizardObject()
        listOf("engine", "model", "effort", "mode", "subagentEffort").forEach { profile.textField(it) }
        profile.child("options")?.values?.forEach { it.wizardString() }
    }
    arrayField("hypotheses")?.forEach { it.wizardObject().checkHypothesisTypes() }
    arrayField("criteria")?.forEach { it.wizardObject().checkCriterionTypes() }
}

private fun JsonObject.checkHypothesisTypes() {
    listOf("id", "name", "prompt", "description").forEach { textField(it) }
    integerField("version")
    booleanField("selected")
    booleanField("remove")
    nullableInt("throughRepeatLimit", null)
    strings("dropFiles")
    child("files")?.values?.forEach { if (it != JsonNull) it.wizardString() }
}

private fun JsonObject.checkCriterionTypes() {
    listOf("id", "title", "description").forEach { textField(it) }
    booleanField("remove")
    strings("levels")
    nullableInt("gate", null)
    weightField()
}
