package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.InstructionAgent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.completeTrial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.metadataJson
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionsOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReportInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

private const val PageSize = 12_000
private const val Missing = "Источник недоступен в текущем эксперименте. Уточните идентификатор или раздел."
private const val RecentContextSize = 32_000
private const val FieldSummarySize = 3_000
private const val SummaryResults = 20
private const val SummaryNote = 300
private val ExplicitJson = Json { encodeDefaults = true }
private val PrivateOption = Regex("(?i)credential|secret|token|password|api[-_]?key|authorization")

/** An explicit projection keeps private storage paths, raw event logs and rejected draft conversations out. */
internal class WizardContext(
    private val input: Experiment,
    run: ExecutionSnapshot?,
    trial: ExecutionSnapshot?,
    earlier: List<ExecutionSnapshot> = listOf(),
    private val setupGoal: String? = null,
    private val clarifications: List<String> = listOf(),
) {

    private val report = run?.takeIf { it.belongsToInput() }
    private val series = (listOfNotNull(report) + earlier.filter { it.belongsToInput() }).distinctBy { it.id }
    private val preview = trial?.takeIf { it.belongsToInput() }

    private fun ExecutionSnapshot.belongsToInput(): Boolean =
        inputs.id == input.id && inputs.project == input.project

    fun message(
        instruction: String,
        history: String,
        observations: String,
        engines: Map<String, String>,
        files: List<PromptAttachment>,
        transfers: List<Experiment>,
    ): String {
        val context = buildJsonObject {
            put("draft", fields(compact = true))
            put("profiles", profiles())
            put("availableEngines", Json.encodeToJsonElement(engines))
            put("transferChoices", transferChoices(transfers))
            put("criteria", criteria(compact = true))
            put("hypotheses", variants())
            put("report", report?.summary(compact = true) ?: JsonNull)
            put("seriesCount", series.size)
            if (report != null) put("currentSeriesNumber", series.size)
            put("executionCount", series.sumOf { it.results.size })
            put("recentSeries", JsonArray(series.take(SummaryResults).mapIndexed { index, snapshot ->
                buildJsonObject {
                    put("seriesNumber", series.size - index)
                    put("snapshot", snapshot.id)
                    put("configuredRepeats", snapshot.inputs.repeats)
                    put("executions", snapshot.results.size)
                    put("passed", snapshot.results.count { it.gate == Gate.Passed })
                }
            }))
            val previous = series.asSequence().mapIndexed { index, run -> run to series.size - index }
                .filter { (run, _) -> run.id != report?.id }
                .flatMap { (run, number) -> run.results.asSequence().map { it.overview(run, number) } }
                .take(SummaryResults)
            put("previousResults", JsonArray(previous.toList()))
            put("trial", preview?.summary(compact = true) ?: JsonNull)
            put("chatAttachments", files.references())
            put("activeHistory", history.redactSecrets().takeLast(RecentContextSize))
            put("observations", observations.redactSecrets().takeLast(RecentContextSize))
            if (setupGoal != null) {
                put("setupGoal", setupGoal)
                put("clarifications", Json.encodeToJsonElement(clarifications))
            }
            put("userRequest", instruction)
        }
        return "Current experiment and request (JSON)\n" + context.toString().redactSecrets()
    }

    /** Opaque IDs are always resolved locally. No filename, URI or query is accepted as a tool target. */
    fun read(target: String): String {
        val key = target.substringBefore('@')
        val source = when (key) {
            "fields" -> fields(compact = false)
            "profiles" -> profiles()
            "templates" -> ExplicitJson.encodeToJsonElement(input.prompts)
            "criteria" -> criteria(compact = false)
            "hypotheses" -> variants()
            "report" -> report?.summary(compact = false)
            "history" -> JsonArray(series.map { snapshot ->
                buildJsonObject {
                    put("snapshot", snapshot.id)
                    put("executions", snapshot.results.size)
                    put("versions", Json.encodeToJsonElement(snapshot.results.mapNotNull {
                        snapshot.variantFor(it)?.let { variant -> "${variant.id}:v${variant.version}" }
                    }.distinct()))
                }
            })
            "trial" -> preview?.summary(compact = false)
            else -> resolveId(key)
        }
        return source?.page(key, target.substringAfter('@', "0")) ?: Missing
    }

    private fun resolveId(key: String): JsonElement? =
        input.hypotheses.singleOrNull { it.id == key }?.details()
            ?: input.hypotheses.firstNotNullOfOrNull { card ->
                input.versionsOf(card.id).firstOrNull { "${it.id}:v${it.version}" == key }?.details()
            }
            ?: preview?.result(key)
            ?: series.firstOrNull { it.id == key }?.summary(compact = false)
            ?: series.firstNotNullOfOrNull { it.result(key) }

    private fun fields(compact: Boolean): JsonObject = buildJsonObject {
        with(input) {
            put("name", name)
            put("revision", revision)
            put("hasProject", project != ":unbound:")
            put("prompt", prompt.summaryText(compact))
            put("expected", expected.summaryText(compact))
            // An empty block leaves the prompt entirely.
            if (!instructions.isEmpty()) put("instructions", buildJsonObject {
                InstructionAgent.entries.forEach { agent ->
                    val text = instructions[agent]
                    if (text.isNotBlank()) put(agent.key, text.summaryText(compact))
                }
            })
            put("rules", rules.summaryText(compact))
            put("platform", platform)
            put("hypothesesPerGeneration", limit)
            put("criteriaLimit", criteriaLimit)
            put("repeats", repeats)
            put("breakpoints", Json.encodeToJsonElement(breakpoints))
            put("skipBaseline", skipBaseline)
            put("sharedPreparation", sharedPreparation)
            put("throughHypothesesEnabled", throughHypothesesEnabled)
            put("throughRepeatLimit", throughRepeatLimit)
            put("conflictPolicy", conflictPolicy.name)
            put("transferId", transferId)
            put("attachments", buildJsonObject {
                put("prompt", promptDetails.files.references())
                put("expected", expectedDetails.files.references())
                put("hypotheses", hypothesisDetails.files.references())
                put("criteria", criteriaDetails.files.references())
                put("preparation", preparationDetails.files.references())
                put("evaluation", evaluatorDetails.files.references())
            })
        }
    }

    private fun profiles(): JsonObject = buildJsonObject {
        put("assistant", input.assistantProfile.safeSettings())
        put("execution", input.executionProfile.safeSettings())
        put("assessment", input.assessmentProfile.safeSettings())
        put("generation", input.generationProfile.safeSettings())
        put("preparation", input.preparationProfile.safeSettings())
        put("criteria", input.criteriaProfile.safeSettings())
    }

    private fun transferChoices(transfers: List<Experiment>): JsonArray = JsonArray(
        transfers.filter {
            it.id != input.id && it.project == input.project && it.prompt.isNotBlank() &&
                it.prompt.trim() != input.prompt.trim() && it.rubric.criteria.isNotEmpty()
        }.map { other -> buildJsonObject {
            put("id", other.id)
            put("name", other.name)
        } },
    )

    private fun criteria(compact: Boolean): JsonElement {
        if (!compact) return ExplicitJson.encodeToJsonElement(input.rubric.criteria)
        return JsonArray(input.rubric.criteria.map { criterion ->
            buildJsonObject {
                put("id", criterion.id)
                put("title", criterion.title)
                put("weight", criterion.weight)
                put("gate", criterion.gate)
                put("requiredForAdmission", criterion.gate != null)
                put("maxLevel", criterion.levels.size)
            }
        })
    }

    private fun variants(): JsonArray = JsonArray(input.hypotheses.map { it.details(compact = true) })

    private fun Hypothesis.details(compact: Boolean = false): JsonObject = buildJsonObject {
        put("id", id)
        put("name", name)
        put("selected", selected)
        put("version", version)
        put("parentVersion", parentVersion)
        put("savedVersions", Json.encodeToJsonElement(input.versionsOf(id).map { it.version }))
        put("throughRepeatLimit", throughRepeatLimit)
        put("changesPrompt", prompt.isNotBlank() && prompt != input.prompt)
        put("hasOpenDraft", id in input.drafts)
        if (compact) {
            put("paths", Json.encodeToJsonElement(files.keys.toList()))
        } else {
            put("description", description)
            put("prompt", prompt)
            put("files", Json.encodeToJsonElement(files))
        }
    }

    private fun ExecutionSnapshot.summary(compact: Boolean): JsonObject = buildJsonObject {
        put("snapshot", id)
        put("matchesDraft", matchesReportInputs(input))
        put("complete", completeTrial())
        val selected = inputs.selected.map { it.id }.toSet()
        val skipped = input.selected.map { it.id }.filterNot { it in selected }.toSet()
        if (skipped.isNotEmpty()) {
            val filtered = input.copy(
                hypotheses = input.hypotheses.map { if (it.id in skipped) it.copy(selected = false) else it },
            )
            put("omittedSelections", Json.encodeToJsonElement(skipped))
            put("matchesExceptOmittedSelections", inputs.sameInputs(filtered))
        }
        put("restored", completed)
        put("planned", planned)
        put("resultCount", results.size)
        put("criteria", Json.encodeToJsonElement(criteria))
        if (!compact) {
            put("originalPrompt", inputs.prompt)
            put("expected", inputs.expected)
            put("rubric", ExplicitJson.encodeToJsonElement(rubric))
        }
        val rows = if (compact) results.takeLast(SummaryResults) else results
        put("results", JsonArray(rows.map { row -> row.overview(this@summary) }))
    }
}

internal fun JsonElement.page(key: String, offset: String): String {
    val text = toString().redactSecrets()
    val start = offset.toIntOrNull()
    if (start == null || start !in text.indices) return Missing
    val end = start + minOf(PageSize, text.length - start)
    return buildJsonObject {
        put("source", key)
        put("content", text.substring(start, end))
        if (end < text.length) put("nextTarget", "$key@$end")
    }.toString()
}

private fun ExecutionResult.overview(snapshot: ExecutionSnapshot, seriesNumber: Int? = null) = buildJsonObject {
    if (seriesNumber != null) put("seriesNumber", seriesNumber)
    val variant = snapshot.variantFor(this@overview)
    put("id", id)
    put("snapshot", snapshot.id)
    put("responsePreview", response.redactSecrets().take(SummaryNote))
    put("hypothesisId", environment)
    put("name", variant?.name ?: environment)
    put("version", variant?.version)
    put("execution", number)
    put("quality", quality)
    put("levels", Json.encodeToJsonElement(levels))
    put("restored", restored)
    put("gate", gate?.name)
    put("verification", verification.name)
    put("regressions", regressions.size)
    put("filesAvailable", snapshot.applicableVariant(this@overview) != null)
    put("note", (displayFailure?.message ?: reportMarkdown).redactSecrets().take(SummaryNote))
}

private fun ExecutionSnapshot.result(resultId: String): JsonObject? {
    val row = results.singleOrNull { it.id == resultId } ?: return null
    return buildJsonObject {
        put("snapshot", id)
        put("result", row.overview(this@result))
        put("weightedPoints", weightedPoints(row))
        val observations = jsonChecks(row.response).mapValues { it.value.observation }
        if (observations.isNotEmpty()) put("mechanicalChecks", Json.encodeToJsonElement(observations))
        put("response", row.response)
        put("expected", inputs.expected)
        put("report", row.reportMarkdown)
        put("criteria", Json.encodeToJsonElement(criteria))
        put("requiredLevels", Json.encodeToJsonElement(rubric.criteria.map { it.gate }))
        put("levels", Json.encodeToJsonElement(row.levels))
        put("scores", Json.encodeToJsonElement(row.scores))
        put("evidence", Json.encodeToJsonElement(row.evidence))
        put("checks", Json.encodeToJsonElement(row.checks))
        put("outcomes", Json.encodeToJsonElement(row.finalOutcomes))
        put("regressions", Json.encodeToJsonElement(row.regressions))
        put("executionPrompt", executionPrompt(row).body)
        put("configurationBefore", Json.encodeToJsonElement(row.artifacts?.configurationBefore))
        put("files", Json.encodeToJsonElement(variantFor(row)?.files))
        put("implementationDiff", row.artifacts?.compactDiff ?: row.artifacts?.implementationDiff)
    }
}

/** Use the saved rubric even when the draft has changed. An unknown score is not zero. */
private fun ExecutionSnapshot.weightedPoints(row: ExecutionResult): JsonObject = buildJsonObject {
    val criteria = rubric.criteria
    if (criteria.isEmpty() || row.scores.size != criteria.size) return@buildJsonObject
    val points = RubricScoring.weightedPoints(rubric, row.scores)
    put("byCriterion", Json.encodeToJsonElement(points))
    put("weights", Json.encodeToJsonElement(criteria.map { it.weight }))
    put("maxLevels", Json.encodeToJsonElement(criteria.map { it.levels.size }))
    val groups = criteria.indices.groupBy { if (criteria[it].gate == null) "optional" else "required" }
    for ((name, indices) in groups) {
        val earned = indices.mapNotNull { points[it] }
        put(name, buildJsonObject {
            put("earned", earned.sum().takeIf { earned.size == indices.size })
            put("possible", indices.sumOf { criteria[it].weight })
        })
    }
}

internal fun isPrivateOption(id: String): Boolean = PrivateOption.containsMatchIn(id)

private fun EngineProfile.safeSettings(): JsonElement =
    ExplicitJson.encodeToJsonElement(copy(options = options.filterKeys { !isPrivateOption(it) }))

private fun List<PromptAttachment>.references(): JsonArray = JsonArray(map { attachment ->
    buildJsonObject {
        put("id", attachment.id)
        for ((name, value) in attachment.metadataJson()) put(name, value)
    }
})

private fun String.summaryText(compact: Boolean): String =
    if (compact && length > FieldSummarySize) redactSecrets().take(FieldSummarySize) + "… [Read fields]" else this
