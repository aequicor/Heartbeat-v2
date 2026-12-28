package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.key
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

internal fun ExecutionSnapshot.initialColumn(
    choice: Pair<String, Int?>?,
    leader: ExecutionVersion?,
    focused: ExecutionResult?,
): ExecutionVersion? {
    val first = inputs.selected.firstOrNull()?.id ?: "baseline"
    return versions.firstOrNull { it.key == choice }
        ?: leader
        ?: focused?.let(::versionOf)
        ?: versions.lastOrNull { it.environment == first }
        ?: versions.firstOrNull()
}

internal fun initialRepeat(column: ExecutionVersion?, focused: ExecutionResult?): Int {
    val selected = column?.results?.indexOfFirst { it.id == focused?.id } ?: -1
    val last = column?.takeIf { it.number != null }?.results?.size ?: 1
    return if (selected >= 0) selected + 1 else last.coerceAtLeast(1)
}

internal fun canApplySkillResult(
    state: SkillState,
    snapshot: ExecutionSnapshot?,
    result: ExecutionResult?,
    hypothesis: Hypothesis?,
): Boolean {
    if (snapshot == null || result == null || hypothesis?.files.isNullOrEmpty()) return false
    val current = state.run == snapshot && snapshot.inputs.sameInputs(state.current)
    val available = !state.blocked && state.busy == null
    return current && available && snapshot.applicableVariant(result) == hypothesis
}

internal fun ExecutionSnapshot.repeatColumns(): List<Pair<ExecutionVersion, Int>> =
    versions.flatMap { version -> (1..maxOf(version.planned, version.results.size)).map { version to it } }
