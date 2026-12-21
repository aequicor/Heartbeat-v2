package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource.Trial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.BuildRepair
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.BuildRepair.Status
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** The executor has already finished. Only the host can edit a disposable copy and launch a frozen check. */
internal class BuildRepairInteractor(
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val verification: VerificationInteractor,
) {

    @Throwable(CancellationException::class)
    suspend fun correct(
        snapshot: ExecutionSnapshot,
        trial: Trial,
        primary: ExecutionResult,
        sites: List<CompilerSite>,
    ): Result<ExecutionResult> = runCatching {
        val original = checkNotNull(primary.artifacts)
        val site = sites.first()
        val skipped = BuildRepair(original, site.path, site.diagnostic, Status.Unavailable,
            "Не удалось безопасно подготовить исправление.")
        check(primary.buildRepair == null && primary.assessmentReady)
        agent.verifyRelease(snapshot.id)
        check(trial.capture() == original) { "Исходное решение изменилось перед исправлением сборки." }
        workspace.isolated(trial.directory, copyProject = true) { copy ->
            val sources = trial.repairSources(copy, sites.sourcePaths(original))
                ?: return@isolated primary.copy(buildRepair = skipped)
            val resolved = sites.resolve(trial, original, sources)
            val edits = CompilerEdits.Batch(resolved, sources)
            val prompt = edits.request() ?: return@isolated primary.copy(buildRepair = skipped)
            val attempted = skipped.copy(
                path = resolved.first().path, paths = edits.originals.keys.toList(),
                diagnostic = resolved.joinToString(" · ") { it.diagnostic },
            )
            val answer = request(snapshot, primary.id, trial.directory, prompt)
                ?: return@isolated primary.copy(
                    buildRepair = skipped.copy(reason = "Сессия исправления сборки недоступна."),
                )
            val charged = primary.copy(charges = primary.charges + answer.charge)
            val rejected = attempted.copy(status = Status.Rejected, reason = "Нет допустимой локальной правки.")
            val next = edits.apply(answer.text)
                ?: return@isolated charged.copy(buildRepair = rejected)
            val candidate = trial.repairCopy(copy, edits.originals, next)
                ?: return@isolated charged.copy(buildRepair = rejected)
            if (candidate.incomplete || candidate.changedFiles.toSet() != original.changedFiles.toSet()) {
                return@isolated charged.copy(buildRepair = rejected)
            }
            check(trial.capture() == original) { "Рабочее окружение изменилось во время проверки." }
            val isolated = object : Trial by trial {

                override val directory: String = copy
            }
            val checked = verification.check(snapshot, isolated, candidate).getOrThrow()
            val nextChecks = checked.outcomes.map { it.copy(attempt = 2) }
            val build = nextChecks.singleOrNull { it.label == VerificationOutcome.Automatic }
            val confirmed = build?.target == site.target && nextChecks.all { it.passed == true }
            if (!confirmed) {
                return@isolated charged.copy(buildRepair = rejected.copy(
                    reason = "Повторная проверка не подтвердила исправление.", retest = nextChecks,
                ))
            }
            charged.copy(
                artifacts = candidate,
                outcomes = primary.outcomes + nextChecks,
                pendingImages = checked.images, pendingCaptions = checked.captions,
                buildRepair = attempted.copy(
                    status = Status.Accepted, reason = "Сборка и повторные проверки пройдены.",
                ),
            )
        }
    }.rethrowCancellation()

    private suspend fun request(
        snapshot: ExecutionSnapshot,
        id: String,
        root: String,
        prompt: PromptMessage,
    ): AgentDataSource.Reply? {
        val inputs = snapshot.inputs
        // Empty project context, same ACP engine/model/effort. No privileged mode, tools or task attachments requested.
        val profile = inputs.executionProfile.copy(mode = "", options = mapOf())
        val reviewer = Experiment(inputs.project, id = inputs.id).withExecution(profile)
        return workspace.isolated(root, copyProject = false) { empty ->
            val reply = runCatching {
                agent.ask(reviewer, empty, "Исправление сборки", prompt, snapshot.id, id, isolatedReview = true)
            }.rethrowCancellation()
            agent.verifyRelease(snapshot.id)
            reply.getOrNull()
        }
    }
}
