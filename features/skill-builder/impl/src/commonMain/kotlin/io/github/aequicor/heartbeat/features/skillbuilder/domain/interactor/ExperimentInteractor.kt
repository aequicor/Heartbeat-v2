package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.includes
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val MaxGenerationSize = 10
private const val MaxRepeats = 10

// Read only proposal content. Identity, selection, history and repeat settings belong to the experiment.
@Serializable
private data class HypothesisProposal(
    val name: String = "",
    val prompt: String = "",
    val description: String = "",
    val files: Map<String, String?> = mapOf(),
)

private val ProposalJson = Json { ignoreUnknownKeys = true }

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
        val variants = try {
            ProposalJson.decodeFromString<List<HypothesisProposal>>(response.jsonBody())
        } catch (_: SerializationException) {
            // The decoder's exception can include the agent's raw output.
            throw IllegalArgumentException("Не удалось прочитать ответ агента. Ожидался JSON-массив гипотез.")
        }
        val maximum = if (refine == null) input.limit else 1
        require(variants.isNotEmpty()) { "Агент вернул пустой список гипотез." }
        require(variants.size <= maximum) {
            "Превышен лимит гипотез за одну генерацию. Получено ${variants.size}, максимум $maximum."
        }
        if (refine == null) {
            variants.mapIndexed { index, proposal ->
                val base = input.newHypothesis("Гипотеза ${input.hypotheses.size + index + 1}")
                proposal.applyTo(base, index + 1).copy(generatedByAgent = true)
            }
        } else {
            val proposal = variants.single()
            input.hypotheses.map { previous ->
                if (previous.id != refine) return@map previous
                val exchange = Hypothesis.Exchange(previous.draft.orEmpty(), proposal.description)
                proposal.applyTo(previous, 1).copy(draft = null, conversation = previous.conversation + exchange)
            }
        }
    }.rethrowCancellation()

    private fun HypothesisProposal.applyTo(base: Hypothesis, number: Int): Hypothesis {
        val updates = mutableMapOf<String, String?>()
        for ((raw, content) in files) {
            val path = raw.replace('\\', '/').removePrefix("./")
            require(allowedFile(path)) {
                val label = raw.redactSecrets().filterNot(Char::isISOControl).take(100)
                "Гипотеза №$number содержит недопустимый путь «$label». " +
                    "Можно изменить только AGENTS.md или skills/<имя>/SKILL.md."
            }
            require(path !in updates) { "В гипотезе №$number файл $path указан дважды." }
            updates[path] = content
        }
        val task = if (prompt.isBlank() && updates.isNotEmpty()) base.prompt else prompt
        require(task.isNotBlank()) { "В гипотезе №$number нет промпта и изменений инструкций." }
        return base.copy(
            name = name.ifBlank { base.name.ifBlank { "Гипотеза $number" } },
            prompt = task,
            description = description.ifBlank { base.description },
            files = base.files + updates,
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
    return (listOfNotNull(text, fenced).asSequence() + text.jsonCandidates())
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
