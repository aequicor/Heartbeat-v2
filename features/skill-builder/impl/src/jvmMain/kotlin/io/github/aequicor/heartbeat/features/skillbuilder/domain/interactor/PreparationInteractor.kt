package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Authoring runs in the project; stage payloads travel through the experiment database, not files. */
internal class PreparationInteractor(
    private val agent: AgentDataSource,
    private val journal: GenerationJournal,
) {

    @Throwable(CancellationException::class)
    suspend fun ask(
        input: Experiment,
        path: String,
        phase: String,
        prompt: PromptMessage,
        guardWrites: Boolean = false,
    ): Result<String> = runCatching {
        if (!guardWrites || path.isBlank() || path == ":unbound:") {
            agent.ask(input, path, phase, prompt).text
        } else {
            val request = prompt.copy(
                contract = listOf(
                    prompt.contract,
                    "Work in the project directory. Return JSON in the response without creating files.",
                ).filter(String::isNotBlank).joinToString("\n\n"),
            )
            if (input.writeInProject) {
                var answer = ""
                journal(input, path) { snapshot -> answer = agent.ask(input, path, phase, request, snapshot).text }
                answer
            } else {
                agent.ask(input, path, phase, request).text
            }
        }
    }.rethrowCancellation()
}

/** Analysis can use Auto review only in a disposable workspace. */
internal suspend fun AgentDataSource.askReader(
    input: Experiment,
    saved: EngineProfile,
    directory: String,
    stage: PromptStage,
    phase: String,
    prompt: PromptMessage,
    workspace: WorkspaceDataSource?,
): String = askReaderReply(input, saved, directory, stage, phase, prompt, workspace).text

internal suspend fun AgentDataSource.askReaderReply(
    input: Experiment,
    saved: EngineProfile,
    directory: String,
    stage: PromptStage,
    phase: String,
    prompt: PromptMessage,
    workspace: WorkspaceDataSource?,
): AgentDataSource.Reply {
    val reader = input.withExecution(saved.copy(mode = "")).forStage(stage)
    val settings = discover(reader, directory)
    val selector = settings.selectors.securityMode
    val isolation = workspace?.takeIf { settings.autoReviewSelected(saved) }
    val mode = when {
        isolation != null -> saved.mode
        selector == null -> ""
        selector.current.isReadMode() && selector.currentConfirmed -> selector.current
        selector.choices.any { it.id.isReadMode() } -> selector.choices.first { it.id.isReadMode() }.id
        selector.choices.any { it.id == "default" } -> "default"
        workspace != null && selector.choices.any { it.id == saved.mode } -> saved.mode
        else -> error("Выберите доступный режим чтения в параметрах агента.")
    }
    val profile = settings.resolved(saved).copy(mode = mode)
    check(profile.options.keys.containsAll(saved.options.keys)) { "Проверьте параметры агента." }
    val request = reader.withExecution(profile).copy(writeInProject = false)
    if (isolation == null) return ask(request, directory, phase, prompt)
    return isolation.isolated(directory, copyProject = true, forDraft = true) { copy ->
        val reply = ask(request, copy, phase, prompt)
        if (stage == PromptStage.Execution) reply.copy(text = SharedPreparation.withoutCheckoutRoot(reply.text, copy))
        else reply
    }
}

// Codex ACP ties the reviewer to the mode. Other adapters also use "agent" with different semantics.
private fun AgentDataSource.Settings.autoReviewSelected(profile: EngineProfile): Boolean =
    profile.mode == "agent" && selectors.securityMode?.choices.orEmpty().any {
        it.id == profile.mode && it.name.equals("Auto review", ignoreCase = true)
    }
