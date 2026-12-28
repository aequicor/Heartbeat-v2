package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

@Composable
internal fun VersionActions(
    input: Experiment,
    card: Hypothesis,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
) {
    val enabled = state.busy == null && !state.blocked && !state.assistant.running
    val versions = card.versionsIn(input)
    if (enabled) {
        SkillChoice("Версия ${card.version}", versions.map {
            val origin = it.parentVersion?.let { source -> " · из v$source" }.orEmpty()
            it.version.toString() to "v${it.version}$origin · ${it.name}"
        }, card.version.toString(), plain = true) { version ->
            onAction(SkillAction.SelectVersion(card.id, version.toInt()))
        }
    } else {
        SkillText("Версия ${card.version}", bold = true)
    }
}

@Composable
internal fun VersionTools(
    input: Experiment,
    card: Hypothesis,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
) {
    val enabled = state.busy == null && !state.blocked && !state.assistant.running
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
    ) {
        SkillButton("▶  Запустить", { onAction(SkillAction.RunVersion(card.id, card.version)) },
            enabled = enabled && input.project != ":unbound:" && input.prompt.isNotBlank())
        if (card.files.isNotEmpty()) {
            SkillButton("Применить", { onAction(SkillAction.PreviewVersion(card.id, card.version)) },
                enabled = enabled && input.project != ":unbound:")
        }
        input.drafts[card.id]?.let {
            val draft = it.asDraftIn(input)
            val origin = draft.parentVersion?.let { number -> " · из v$number" }.orEmpty()
            SkillText("Черновик v${draft.version}$origin", size = 13)
        }
    }
}

@Composable
internal fun SeriesChoice(
    history: List<ExecutionSnapshot>,
    snapshot: ExecutionSnapshot?,
    onSelect: (String) -> Unit,
) {
    if (history.size > 1 && snapshot != null) {
        val choices = history.mapIndexed { index, run ->
            val name = run.inputs.selected.singleOrNull()?.let { " · ${it.name} v${it.version}" }.orEmpty()
            run.id to "Серия ${history.size - index}$name · исполнений: ${run.results.size}"
        }
        val number = history.size - history.indexOfFirst { it.id == snapshot.id }
        DisableSelection {
            Box(Modifier.padding(bottom = Layout.PaneGap)) {
                SkillChoice("Серия $number из ${history.size}", choices, snapshot.id, onSelect = onSelect)
            }
        }
    }
}
