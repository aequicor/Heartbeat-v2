package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CandidateArchive
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hypothesisChatPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun hypothesisChatRequest(instruction: String, context: String?): String {
    val extra = context?.trim().orEmpty()
    return if (extra.isEmpty() || extra == instruction.trim()) instruction else "$instruction\n\n$extra"
}

internal class HypothesisInteractor(
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val domain: ExperimentInteractor,
    journal: GenerationJournal,
) {

    private val preparation = PreparationInteractor(agent, journal)

    @Throwable(CancellationException::class)
    suspend fun discuss(
        input: Experiment,
        draft: Hypothesis,
        directory: String,
        instruction: String,
    ): Result<Hypothesis> = runCatching {
        val context = preparedInput(input.copy(hypotheses = listOf(draft), drafts = mapOf()), draft.id, directory)
        val prepared = context.hypotheses.first { it.id == draft.id }
        val prompt = context.hypothesisChatPrompt(prepared, hypothesisChatRequest(instruction, draft.draft))
        val request = prompt.copy(
            frames = draft.images.values.toList(),
            contract = prompt.contract + "\nВ обсуждении сохраняй исходную гипотезу целиком: не меняй prompt, " +
                "description и files, которых не касается последняя просьба, и сохраняй ранее добавленные файлы. " +
                "Для AGENTS.md верни полную итоговую добавку гипотезы, сохраняя её прежние правила, " +
                "если пользователь не просит их убрать. " +
                "description — полное описание итоговой гипотезы: сохрани прежние важные пункты и уточни их, " +
                "не заменяй описание пересказом последнего сообщения. " +
                "Если пользователь только задаёт вопрос или нужно уточнение, вместо массива " +
                "верни объект {\"reply\":\"ответ пользователю\"} без изменений гипотезы.",
        )
        val reply = agent.ask(context.forGeneration().forStage(PromptStage.Refinement), directory, DraftPhase, request)
        val text = reply.text.trim()
        val answer = discussionAnswer(text)
        val next = if (answer != null) draft else prepareResponse(context, directory, text, draft.id).single()
        val message = answer ?: next.description.ifBlank { "Подготовил изменения. Проверьте их перед сохранением." }
        next.copy(
            draft = null, images = draft.images,
            conversation = draft.conversation + Hypothesis.Exchange(instruction, message),
        )
    }.rethrowCancellation()

    private fun discussionAnswer(text: String): String? {
        if (text.isBlank()) return null
        if (text.none { it == '[' || it == '{' }) return text
        val parsed = runCatching { Json.parseToJsonElement(text.jsonBody()) }.rethrowCancellation().getOrNull()
        val message = (parsed as? JsonObject)?.get("reply") as? JsonPrimitive
        return message?.content?.takeIf { message.isString && it.isNotBlank() }
    }

    /** Reuse the active run's guard. A second generation journal would lock the same project. */
    @Throwable(CancellationException::class)
    suspend fun refineForRun(
        snapshot: ExecutionSnapshot,
        previous: Hypothesis,
        folder: String,
        onDraft: (Hypothesis, String) -> Unit,
        onPrompt: (String) -> Unit,
    ): Result<Hypothesis> = runCatching {
        val archive = CandidateArchive(snapshot, previous.id)
        val parent = archive.parent ?: previous
        val feedback = snapshot.reviewRequest(previous, parent)
        onDraft(parent, feedback)
        val request = feedback + "\n\n" + snapshot.refinementFeedback(parent) + "\n" + archive.feedback()
        val draft = parent.copy(draft = request)
        val input = snapshot.inputs.copy(hypotheses = listOf(draft))
        val trial = workspace.variant(folder, mapOf())
        val next = author(input, draft.id, trial.directory) { prompt ->
            onPrompt(prompt.text)
            val response = agent.ask(
                input.forGeneration().forStage(PromptStage.Refinement),
                trial.directory,
                "Доработка гипотезы",
                prompt,
                snapshot.id,
                snapshot.results.last { it.environment == draft.id }.id,
                trial::edited,
            )
            agent.verifyRelease(snapshot.id)
            workspace.recover(folder, trial.directory, snapshot.fingerprint, applied = false, intermediate = true)
            response.text
        }.single()
        // Keep a short exchange, never a recursive copy of the whole evaluation history.
        next.copy(
            conversation = parent.conversation + Hypothesis.Exchange(feedback, next.description),
            version = previous.version + 1,
            parentVersion = parent.version,
        )
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun generate(
        input: Experiment,
        refine: String?,
        directory: String?,
    ): Result<List<Hypothesis>> = runCatching {
        check(input.prompt.isNotBlank())
        val generator = input.forGeneration().forStage(PromptStage.Hypotheses)
        check(!generator.writeInProject || directory != null) { "Для записи выберите папку проекта." }
        val folder = directory ?: workspace.temporary()
        try {
            author(input, refine, directory) { prompt ->
                preparation.ask(
                    generator, folder, "Гипотезы", prompt, guardWrites = directory != null,
                ).getOrThrow()
            }
        } finally {
            if (directory == null) withContext(NonCancellable) { workspace.clean(folder) }
        }
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun checkSaved(
        input: Experiment,
        variants: List<Hypothesis>,
        directory: String,
    ): Result<Unit> = runCatching {
        val generated = variants.filter { it.generatedByAgent && it.files.isNotEmpty() }
        if (generated.isEmpty()) return@runCatching
        val project = checkedProject(directory, generated)
        val available = project.files.toSet()
        val harness = GeneratedHarness(input)
        generated.forEach { harness.checkSaved(it, project.before, available) }
    }.rethrowCancellation()

    /** Both editor paths submit the same draft and validate the same response. Only journal ownership differs. */
    private suspend fun author(
        input: Experiment,
        refine: String?,
        directory: String?,
        submit: suspend (PromptMessage) -> String,
    ): List<Hypothesis> {
        val prompt = authoringPrompt(input, refine, directory)
        val prepared = prepareResponse(input, directory, submit(prompt), refine)
        return if (refine == null) input.hypotheses + prepared else prepared
    }

    private suspend fun authoringPrompt(input: Experiment, refine: String?, directory: String?): PromptMessage =
        domain.generation(preparedInput(input, refine, directory), refine).getOrThrow()

    private suspend fun preparedInput(input: Experiment, refine: String?, directory: String?): Experiment {
        val draft = input.hypotheses.firstOrNull { it.id == refine }
        return if (directory != null && draft != null && "AGENTS.md" in draft.files) {
            val original = workspace.project(directory, index = false, reviewed = setOf("AGENTS.md")).before
            check("AGENTS.md" in original) { "Не удалось безопасно прочитать AGENTS.md." }
            val changes = GeneratedHarness(input).forRefinement(draft, original["AGENTS.md"].orEmpty())
            input.copy(hypotheses = listOf(changes))
        } else input
    }

    private suspend fun checkedProject(
        directory: String,
        proposals: List<Hypothesis>,
    ): WorkspaceDataSource.Project {
        val paths = proposals.flatMap { it.files.keys }.toSet()
        val project = workspace.project(directory, index = true, reviewed = paths)
        check(project.before.keys.containsAll(paths)) { "Не удалось безопасно прочитать настройки проекта." }
        return project
    }

    private suspend fun prepareResponse(
        input: Experiment,
        directory: String?,
        response: String,
        refine: String?,
    ): List<Hypothesis> {
        val proposals = domain.proposals(input, response, refine).getOrElse { cause ->
            throw IllegalStateException("Не удалось распознать гипотезу. Повторите запрос.", cause)
        }
        val generated = proposals.filter { refine == null || it.id == refine }
        generated.forEach { workspace.validate(it.files) }
        val project = directory?.let { checkedProject(it, generated) }
        val before = project?.before.orEmpty()
        val available = project?.files.orEmpty().toSet()
        val harness = GeneratedHarness(input)
        return proposals.map { proposal ->
            if (refine != null && proposal.id != refine) return@map proposal
            val prepared = harness.prepare(proposal, before, available)
            workspace.validate(prepared.files)
            val added = prepared.files.keys - proposal.files.keys
            if (directory != null && added.isNotEmpty()) {
                val checked = workspace.project(directory, index = false, reviewed = added).before
                check(added.all { it in checked && checked[it] == null }) {
                    "Не удалось безопасно добавить навык. Повторите генерацию."
                }
            }
            prepared
        }
    }
}
