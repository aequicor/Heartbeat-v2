package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.includes
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

private const val MaxGenerationSize = 10
private const val MaxRepeats = 10

internal class ExperimentInteractor {

    private fun allowedFile(path: String): Boolean =
        path == "AGENTS.md" || path.matches(Regex("skills/[a-zA-Z0-9_-]+/SKILL[.]md"))

    fun validate(input: Experiment): Result<Experiment> = runCatching {
        require(input.limit in 1..MaxGenerationSize && input.repeats in 1..MaxRepeats)
        require(input.hypotheses.map { it.id }.distinct().size == input.hypotheses.size)
        require(input.hypotheses.all { it.files.keys.all(::allowedFile) }) { "Недопустимый файл настроек" }
        val limits = (input.hypotheses + input.drafts.values).mapNotNull { it.throughRepeatLimit }
        require((limits + input.throughRepeatLimit).all { it in 1..Hypothesis.MaxThroughRepeatLimit }) {
            "Проверьте лимит сквозных повторов."
        }
        val criteria = input.rubric.criteria
        require(input.criteriaLimit in 1..Experiment.MaxCriteria)
        require(criteria.map { it.title.trim().lowercase() }.distinct().size == criteria.size)
        require(criteria.all { it.title.isNotBlank() })
        require(criteria.all { it.levels.size in Criterion.MinLevels..Criterion.MaxLevels })
        require(criteria.all { Criterion.isValidWeight(it.weight) })
        require(criteria.all { it.gate == null || it.gate in 2..it.levels.size })
        require(criteria.filter { it.generatedByAgent }.all { it.levels.none(String::isBlank) })
        input.copy(
            hypotheses = input.hypotheses.map { if (it.prompt.isBlank()) it.copy(prompt = input.prompt) else it },
        )
    }.rethrowCancellation()

    fun proposals(input: Experiment, response: String, refine: String?): Result<List<Hypothesis>> = runCatching {
        val variants = Json.decodeFromString<List<Hypothesis>>(response.jsonBody())
        val maximum = if (refine == null) input.limit else 1
        require(variants.size in 1..maximum)
        require(variants.all { it.name.isNotBlank() && it.prompt.isNotBlank() && it.files.keys.all(::allowedFile) })
        if (refine == null) {
            variants.map {
                it.copy(id = Uuid.random().toString(), selected = true, draft = null,
                    conversation = listOf(), attachments = mapOf(), images = mapOf(), fileAttachments = listOf(),
                    generatedByAgent = true,
                    throughRepeatLimit = input.defaultThroughRepeatLimit, version = 1, parentVersion = null)
            }
        } else {
            input.hypotheses.map {
                if (it.id == refine) refined(it, variants.single()) else it
            }
        }
    }.rethrowCancellation()

    private fun refined(previous: Hypothesis, proposal: Hypothesis): Hypothesis {
        val exchange = Hypothesis.Exchange(previous.draft.orEmpty(), proposal.description)
        val description = proposal.description.ifBlank { previous.description }
        return proposal.copy(
            name = proposal.name.ifBlank { previous.name },
            description = description,
            files = if (proposal.files.isEmpty()) previous.files else previous.files + proposal.files,
            id = previous.id,
            generatedByAgent = previous.generatedByAgent,
            throughRepeatLimit = previous.throughRepeatLimit,
            version = previous.version,
            parentVersion = previous.parentVersion,
            selected = previous.selected,
            draft = null,
            attachments = previous.attachments,
            images = previous.images,
            fileAttachments = previous.fileAttachments,
            conversation = previous.conversation + exchange,
        )
    }

    fun generation(input: Experiment, refine: String?): Result<PromptMessage> = runCatching {
        if (refine == null) {
            require(input.limit in 1..MaxGenerationSize) { "За раз можно создать от 1 до $MaxGenerationSize гипотез." }
            input.render(PromptStage.Hypotheses).also {
                check(it.body.isNotBlank()) { "Заполните промпт формирования гипотез." }
            }
        } else {
            val hypothesis = checkNotNull(input.hypotheses.firstOrNull { it.id == refine })
            input.render(PromptStage.Refinement, PromptContext(refinement = hypothesis)).also {
                check(it.body.isNotBlank()) { "Заполните промпт доработки гипотез." }
            }
        }
    }.rethrowCancellation()
}

/**
 * Agents sometimes wrap JSON in prose or a Markdown fence. Prefer a complete JSON value and only
 * fall back to the raw text when no candidate parses.
 */
internal fun String.jsonBody(): String {
    val text = trim()
    val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)?.groupValues?.get(1)
    return (listOfNotNull(fenced) + text + text.jsonCandidates())
        .map(String::trim)
        .firstOrNull { candidate -> runCatching { Json.parseToJsonElement(candidate) }.isSuccess }
        ?: text
}

@Suppress("CyclomaticComplexMethod") // Bracket depth, strings and escapes in one linear scan.
private fun String.jsonCandidates(): Sequence<String> = sequence {
    var start = indexOfFirst { it == '{' || it == '[' }
    while (start >= 0) {
        val open = this@jsonCandidates[start]
        val close = if (open == '{') '}' else ']'
        var depth = 0
        var inString = false
        var escaped = false
        var end = -1
        for (index in start until length) {
            val char = this@jsonCandidates[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
            } else {
                when (char) {
                    '"' -> inString = true
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) {
                            end = index
                            break
                        }
                    }
                }
            }
        }
        if (end >= 0) yield(substring(start, end + 1))
        start = (start + 1 until length).firstOrNull {
            this@jsonCandidates[it] == '{' || this@jsonCandidates[it] == '['
        } ?: -1
    }
}
