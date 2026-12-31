package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

private const val FullQuality = 100.0

/** Application allows only the exact edits produced by this series, unlike resuming a queue. */
internal fun ExecutionSnapshot.matchesReportInputs(current: Experiment?): Boolean =
    inputs.sameInputs(current) || current?.resumeSnapshotId == id && refinedInputs.sameInputs(current)

/** Only the editable cards may diverge. Queue order, selection and all other settings stay pinned. */
internal fun ExecutionSnapshot.canResumeWith(current: Experiment?): Boolean = when {
    current == null -> false
    inputs.sameInputs(current) -> true
    current.resumeSnapshotId != id || current.revision <= inputs.revision -> false
    current.hypotheses.map { it.id } != inputs.hypotheses.map { it.id } -> false
    current.selected.map { it.id } != inputs.forEditing().selected.map { it.id } -> false
    else -> inputs.sameInputs(current.copy(revision = inputs.revision, hypotheses = inputs.hypotheses))
}

internal fun ExecutionSnapshot.isCompleteMatch(result: ExecutionResult): Boolean =
    rubric.criteria.isNotEmpty() && result.restored && result.failure == null &&
        result.verification == ExecutionResult.Verification.Assessed && result.gate == Gate.Passed &&
        result.scores.size == rubric.criteria.size && result.scores.all { it == 1.0 } &&
        result.evidence.size == rubric.criteria.size && result.evidence.none(String::isBlank) &&
        verifiedChecks(result) && result.regressions.isEmpty() && result.quality == FullQuality
