package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class CriteriaInteractor(
    agent: AgentDataSource,
    journal: GenerationJournal,
    private val tasks: TaskCheckDataSource,
) {

    private val preparation = PreparationInteractor(agent, journal)

    @Throwable(CancellationException::class)
    suspend fun generate(
        input: Experiment,
        directory: String,
        append: Boolean = false,
        checksOnly: Boolean = false,
    ): Result<CriteriaResponse.Plan> = runCatching {
        check(input.prompt.isNotBlank()) { "Укажите задачу." }
        check(!append || input.remainingCriteria > 0) { "Достигнут лимит критериев." }
        val context = PromptContext(
            existingCriteria = if (append || checksOnly) input.rubric.criteria.map {
                if (it.description.isBlank()) it.title else "${it.title} — ${it.description}"
            } else null,
        )
        val rendered = input.render(PromptStage.Criteria, context)
        val instruction = when {
            checksOnly -> "\nКритерии утверждены. Верни пустой массив criteria, составь только checks и uncovered."
            append -> "\nВерни в criteria только новые критерии, не более ${input.remainingCriteria}. " +
                "Не повторяй и не переформулируй уже имеющиеся критерии."
            else -> ""
        }
        val message = rendered.copy(contract = rendered.contract + instruction)
        check(message.body.isNotBlank()) { "Заполните промпт формирования критериев." }
        val author = input.forCriteria().forStage(PromptStage.Criteria).copy(
            hypotheses = listOf(),
            drafts = mapOf(),
            generation = null,
            executorRules = "",
        )
        val saved = if (checksOnly) input.taskChecks else emptyList()
        val index = tasks.fixtures(directory)
        val coverage = CheckCoverage(index.methods, saved, index.previews, input.prompt + "\n" + input.expected)
        val request = message.copy(contract = message.contract + coverage.context())
        val answer = preparation.ask(author, directory, "Критерии", request, guardWrites = true).getOrThrow()
        val plan = CriteriaResponse.plan(answer)
        coverage.review(plan, appendTo = if (append) input.taskChecks else emptyList()) { correction ->
            val revision = message.copy(contract = message.contract + "\n\n" + correction)
            preparation.ask(author, directory, "Критерии", revision, guardWrites = true).getOrThrow()
        }
    }.rethrowCancellation()
}

internal object CriteriaResponse {

    data class Plan(val criteria: List<Criterion>, val checks: List<TaskCheck>)

    fun parse(text: String): List<Criterion> = plan(text).criteria

    fun plan(text: String): Plan {
        val parsed = runCatching { Json.decodeFromString<Proposals>(text.jsonBody()) }
            .rethrowCancellation()
            .getOrElse { cause ->
                throw IllegalStateException("Не удалось прочитать критерии. Повторите запуск.", cause)
            }
        val criteria = parsed.criteria.map { proposal ->
            Criterion(
                title = proposal.title,
                description = proposal.description,
                levels = proposal.levels,
                weight = proposal.weight,
                gate = proposal.gate,
            )
        }
        return Plan(criteria, independent(parsed.checks) + gaps(parsed.uncovered))
    }

    /** A different label or assertion against the same rendered state is not a second scenario. */
    private fun TaskCheck.state() = Triple(path, fixture, if (fixture.isBlank()) text else click)

    fun needsPlanning(checks: List<TaskCheck>): Boolean =
        checks.isEmpty() || independent(checks).size != checks.size

    fun gaps(descriptions: List<String>): List<TaskCheck> = descriptions.map(String::trim)
        .filter { it.isNotEmpty() && it.length <= MaxText && it.none(Char::isISOControl) && !containsSecrets(it) }
        .distinctBy { it.lowercase() }.take(MaxGaps)
        .map { TaskCheck(title = it, path = "", text = "", count = 0, uncovered = true) }

    fun independent(checks: List<TaskCheck>): List<TaskCheck> {
        val states = checks.filter(::validObservation).distinctBy { it.state() }.distinctBy { it.label.lowercase() }
        if (states.size <= MaxChecks) return states
        val first = states.take(MaxChecks)
        if (first.any { it.counterexample } && first.any { !it.counterexample }) return first
        val other = states.firstOrNull { it.counterexample != first.first().counterexample } ?: return first
        return first.dropLast(1) + other
    }

    private fun validObservation(check: TaskCheck): Boolean {
        val path = check.path
        val validPath = path.length in 1..MaxPath && path.split('/').all {
            it.isNotBlank() && !it.startsWith('.') && it.none { c -> c == '\\' || c == ':' || c.isISOControl() }
        }
        val fields = listOf(check.title, check.text, check.click, check.fixture)
        val clean = (fields + path).none(::containsSecrets) && fields.all { field ->
            field.length <= MaxText && field.none(Char::isISOControl)
        }
        val validText = check.title.isNotBlank() && check.text.isNotBlank() && check.count in 0..MaxCount
        val selectable = if (check.fixture.isEmpty()) check.click.isEmpty()
        else check.fixture.isNotBlank() && (check.click.isEmpty() || check.click.isNotBlank())
        return !check.uncovered && validPath && clean && validText && selectable
    }

    private const val MaxChecks = 4
    private const val MaxGaps = 2
    private const val MaxCount = 100
    private const val MaxPath = 512
    private const val MaxText = 240
}

@Serializable
private data class Proposal(
    val title: String,
    val description: String = "",
    val levels: List<String> = listOf(),
    val weight: Double = 1.0,
    val gate: Int? = null,
)

@Serializable
private data class Proposals(
    val criteria: List<Proposal> = listOf(),
    val checks: List<TaskCheck> = listOf(),
    val uncovered: List<String> = listOf(),
)
