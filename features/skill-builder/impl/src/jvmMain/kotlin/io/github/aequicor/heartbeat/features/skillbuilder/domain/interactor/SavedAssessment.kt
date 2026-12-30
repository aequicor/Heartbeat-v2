package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReplay

internal suspend fun WorkspaceDataSource.assessCopy(
    directory: String,
    review: suspend (String) -> AgentDataSource.Reply,
): AgentDataSource.Reply = isolated(directory, copyProject = true) { copy ->
    val before = fingerprint(copy)
    val reply = review(copy)
    check(fingerprint(copy) == before) { "Изменения проекта во время оценки. Результат не подтверждён." }
    reply
}

internal suspend fun <T> WorkspaceDataSource.withRestoredResult(
    snapshot: ExecutionSnapshot,
    row: ExecutionResult,
    path: String,
    folder: String,
    action: suspend (WorkspaceDataSource.Trial) -> T,
): T {
    val variant = snapshot.variantFor(row)
    check(variant != null || row.environment == "baseline") { "Версия гипотезы недоступна." }
    return withSavedTrial(folder, path, checkNotNull(row.artifacts), variant?.files.orEmpty(), action)
}

internal suspend fun AgentDataSource.verifyReplay(
    snapshot: ExecutionSnapshot,
    row: ExecutionResult,
    trial: WorkspaceDataSource.Trial,
) {
    verifyRelease(snapshot.id)
    val before = checkNotNull(row.artifacts)
    val after = trial.captureAfterAssessment(before)
    verifyEvidence(before, after)
}

internal fun verifyEvidence(before: ExecutionResult.Artifacts, after: ExecutionResult.Artifacts) {
    check(before.matchesReplay(after)) {
        val added = after.changedFiles - before.changedFiles.toSet()
        val removed = before.changedFiles - after.changedFiles.toSet()
        val paths = (added + removed).ifEmpty { before.changedFiles }
        val detail = paths.takeIf { it.isNotEmpty() }?.joinToString(prefix = " Файлы — ", limit = 8).orEmpty()
        "Изменения проекта во время оценки. Результат не подтверждён.$detail"
    }
}
