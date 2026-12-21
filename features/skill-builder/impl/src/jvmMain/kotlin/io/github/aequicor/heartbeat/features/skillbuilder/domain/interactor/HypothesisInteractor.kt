package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.HypothesisPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CandidateArchive
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forGeneration
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hypothesisChatPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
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
) {

    @Throwable(CancellationException::class)
    suspend fun discuss(
        input: Experiment,
        draft: Hypothesis,
        directory: String?,
        instruction: String,
    ): Result<Hypothesis> = runCatching {
        val context = preparedInput(input.copy(hypotheses = listOf(draft), drafts = mapOf()), draft.id, directory)
        val prepared = context.hypotheses.first { it.id == draft.id }
        val prompt = context.hypothesisChatPrompt(prepared, hypothesisChatRequest(instruction, draft.draft))
        val request = prompt.copy(frames = draft.images.values.toList())
        val text = askReader(context, directory, PromptStage.Refinement, DraftPhase, request).trim()
        val answer = discussionAnswer(text)
        val next = if (answer != null) draft else prepareResponse(context, directory, text, draft.id).single()
        val message = answer ?: next.description.ifBlank { "Подготовил изменения. Проверьте их перед сохранением." }
        next.copy(
            draft = null, images = draft.images, fileAttachments = draft.fileAttachments,
            conversation = draft.conversation + Hypothesis.Exchange(instruction, message),
        )
    }.rethrowCancellation()

    private fun discussionAnswer(text: String): String? {
        if (text.none { it == '[' || it == '{' }) return text.takeUnless(String::isBlank)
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
        val request = snapshot.refinementFeedback(parent) + "\n" + archive.feedback()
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
            fileAttachments = parent.fileAttachments,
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
        author(input, refine, directory) { prompt ->
            askReader(input, directory, PromptStage.Hypotheses, HypothesisPhase, prompt)
        }
    }.rethrowCancellation()

    /** Keep the normal engine and its terminal. Prefer read access without changing the saved profile. */
    private suspend fun askReader(
        input: Experiment,
        directory: String?,
        stage: PromptStage,
        phase: String,
        prompt: PromptMessage,
    ): String {
        val saved = input.generationProfile
        val reader = input.withExecution(saved.copy(mode = "")).forStage(stage)
        suspend fun submit(path: String): String {
            val settings = agent.discover(reader, path)
            val selector = settings.selectors.securityMode
            val mode = when {
                selector == null -> ""
                selector.current.isReadMode() && selector.currentConfirmed -> selector.current
                selector.choices.any { it.id == "default" } -> "default"
                directory != null && selector.choices.any { it.id == saved.mode } -> saved.mode
                else -> error("Выберите доступ в параметрах агента гипотез.")
            }
            val profile = settings.resolved(saved).copy(mode = mode)
            check(profile.options.keys.containsAll(saved.options.keys)) {
                "Проверьте параметры агента гипотез."
            }
            val author = reader.withExecution(profile).copy(writeInProject = false)
            return agent.ask(author, path, phase, prompt).text
        }
        return if (directory != null) submit(directory)
        else workspace.isolated(null, copyProject = false) { submit(it) }
    }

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
        val harness = GeneratedHarness(input, ::validateGeneratedSkill)
        generated.forEach { harness.checkSaved(it, project.before, available) }
    }.rethrowCancellation()

    /** Standalone proposals and in-run refinements share response validation. */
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
            val harness = GeneratedHarness(input, ::validateGeneratedSkill)
            val changes = harness.forRefinement(draft, original["AGENTS.md"].orEmpty())
            input.copy(hypotheses = listOf(changes))
        } else input
    }

    private suspend fun checkedProject(
        directory: String,
        proposals: List<Hypothesis>,
    ): WorkspaceDataSource.Project {
        val paths = proposals.flatMapTo(mutableSetOf()) { it.files.keys }
        val project = workspace.project(directory, index = paths.isNotEmpty(), reviewed = paths)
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
        val harness = GeneratedHarness(input, ::validateGeneratedSkill)
        return proposals.map { proposal ->
            if (refine != null && proposal.id != refine) return@map proposal
            val prepared = harness.prepare(proposal, before, available)
            workspace.validate(prepared.files)
            prepared
        }
    }
}
