package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ApplyInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.SharedPreparationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExecutionInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.completeTrial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.freezeTransfer
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hasRunPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.nextVersion
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Execute the ordinary master's queue on a private series. Never replace the visible run until commit. */
@Suppress("LongParameterList")
internal class AssistantTrials(
    private val dao: ExperimentDataSource,
    private val workspace: WorkspaceDataSource,
    private val agent: AgentDataSource,
    private val runner: ExecutionInteractor,
    private val hypotheses: HypothesisInteractor,
    private val status: (String) -> Unit,
    private val defaultDispatcher: CoroutineDispatcher,
) {

    suspend fun run(input: Experiment, path: String): ExecutionSnapshot {
        require(input.prompt.isNotBlank()) { "Задайте исходный промпт." }
        require(input.executionVariants.isNotEmpty()) { "Нет вариантов для проверки." }
        require(input.rubric.criteria.isNotEmpty()) { "Подготовьте критерии перед запуском." }
        require(input.hasRunPrompt(PromptStage.Evaluation)) { "Заполните инструкцию оценщика." }
        val tree = if (input.runInWorktree) withContext(NonCancellable) { workspace.openWorktree(path) } else null
        return try {
            execute(input, tree?.path ?: path, tree)
        } finally {
            if (tree != null) withContext(NonCancellable) {
                if (dao.guardFor(path) == null && !workspace.removeWorktree(tree)) {
                    status("Сохранена папка worktree · ${tree.path}")
                }
            }
        }
    }

    private suspend fun execute(
        input: Experiment,
        path: String,
        tree: ExecutionSnapshot.Worktree?,
    ): ExecutionSnapshot {
        hypotheses.checkSaved(input.selected, path).getOrThrow()
        input.selected.forEach { workspace.validate(it.files) }
        val initial = ExecutionSnapshot(
            input.forSnapshot(), workspace.executionFingerprint(path), rubric = input.rubric,
            usesVariantPrompt = true, worktree = tree,
            preparation = withContext(defaultDispatcher) {
                SharedPreparationInteractor(agent, workspace).prepare(input, path).getOrThrow()
            },
            independentTask = if (input.transferId == null) null else input.freezeTransfer(dao.list()),
        )
        status("Подготовка пробной серии")
        guarded(initial, path, null) { folder ->
            workspace.prepare(
                folder, path, initial.fingerprint,
                transactional = input.conflictPolicy != ConflictPolicy.Stop, keep = false,
            )
            var snapshot = initial
            while (true) {
                currentCoroutineContext().ensureActive()
                val cursor = snapshot.nextCheckpoint() ?: break
                repeat(snapshot, cursor, folder, path, input)
                snapshot = checkNotNull(dao.trial(initial.id)) { "Пробная серия недоступна." }
            }
            check(snapshot.completeTrial()) {
                val incomplete = snapshot.results.firstOrNull {
                    it.verification == ExecutionResult.Verification.Unavailable
                }
                val reason = incomplete?.checks?.lastOrNull() ?: "Серия не завершена."
                "$reason Основной отчёт сохранён."
            }
        }
        return checkNotNull(dao.trial(initial.id))
    }

    private suspend fun repeat(
        snapshot: ExecutionSnapshot,
        cursor: RunCheckpoint,
        folder: String,
        path: String,
        input: Experiment,
    ) {
        val variant = if (cursor.refine) {
            status("Доработка сквозной гипотезы")
            val generated = hypotheses.refineForRun(snapshot, checkNotNull(cursor.variant), folder, { _, _ -> }, {})
                .getOrThrow()
            val next = generated.copy(version = maxOf(generated.version, input.nextVersion(generated.id)))
            dao.start(snapshot.id, ExecutionResult(Uuid.random().toString(), next.id, cursor.number, variant = next))
            next
        } else cursor.variant
        if (variant != null) {
            workspace.validate(variant.files)
            hypotheses.checkSaved(listOf(variant), path).getOrThrow()
        }
        val active = if (cursor.refine) checkNotNull(dao.trial(snapshot.id)) else snapshot
        status("Проверка · ${variant?.name ?: "Исходное окружение"} · повтор ${cursor.number}")
        val trial = workspace.variant(folder, variant?.files.orEmpty(), status)
        val result = runner.execute(active, trial, variant, cursor.number).getOrThrow()
        status("Восстановление рабочей папки")
        agent.verifyRelease(snapshot.id)
        workspace.recover(folder, path, snapshot.fingerprint, applied = false)
        dao.verified(result.id)
    }

    suspend fun publish(input: Experiment, path: String, trial: ExecutionSnapshot, applyId: String?) {
        check(trial.completeTrial() && (trial.worktree?.project == path ||
            trial.fingerprint == workspace.executionFingerprint(path, trial.fingerprint))) {
            "Условия проверки изменились. Повторите проверку."
        }
        if (trial.independentTask != null) {
            check(input.freezeTransfer(dao.list()) == trial.independentTask) { "Задача переноса изменилась." }
        }
        val value = input.copy(revision = input.revision + 1)
        if (applyId == null) {
            dao.publishTrial(value, trial)
            return
        }
        val result = trial.results.single { it.id == applyId }
        val application = ApplyInteractor(workspace)
        val variant = application.preview(trial.inputs, trial, result).getOrThrow()
        hypotheses.checkSaved(listOf(variant), path).getOrThrow()
        guarded(trial, path, variant.id) { folder ->
            application.confirm(folder, path, trial, result).getOrThrow()
            currentCoroutineContext().ensureActive()
            // The DB receipt decides whether recovery keeps or undoes the journalled files.
            withContext(NonCancellable) { dao.publishTrial(value, trial, result) }
        }
    }

    private suspend fun guarded(
        snapshot: ExecutionSnapshot,
        path: String,
        applying: String?,
        block: suspend (String) -> Unit,
    ) {
        val folder = workspace.temporary(path)
        var retained = false
        try {
            val kind = if (applying == null) "run" else "apply"
            workspace.exclusive(folder, path, snapshot.fingerprint, kind) {
                withContext(NonCancellable) {
                    if (applying == null) dao.beginTrial(snapshot, snapshot.worktree?.project ?: path, folder)
                    else dao.acquireTrialApplication(path, snapshot, applying, folder)
                    retained = true
                }
                try {
                    block(folder)
                } finally {
                    withContext(NonCancellable) {
                        if (applying == null) agent.verifyRelease(snapshot.id)
                        val applied = applying != null && applying in checkNotNull(dao.snapshot(snapshot.id)).applied
                        workspace.recover(folder, path, snapshot.fingerprint, applied = applied)
                        dao.release(snapshot.id)
                        retained = false
                    }
                }
            }
        } finally {
            if (!retained) withContext(NonCancellable) { workspace.clean(folder) }
        }
    }
}
