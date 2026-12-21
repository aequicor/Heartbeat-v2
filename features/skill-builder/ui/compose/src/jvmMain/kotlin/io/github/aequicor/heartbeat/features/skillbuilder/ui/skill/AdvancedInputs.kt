package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

@Composable
internal fun AdvancedInputs(
    editing: Experiment,
    dispatchers: SkillDispatchers,
    wide: Boolean,
    busy: Boolean,
    canAppend: Boolean,
    experiments: List<Experiment>,
    promptLibrary: Map<PromptStage, Map<String, String>>,
    onEdit: (Experiment) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    InputColumns(wide, {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            RunSettings(editing, onEdit)
            TransferSetting(editing, experiments, onEdit)
            SkillButton(
                "Параметры агентов", { onAction(SkillAction.OpenSettings) }, enabled = !busy,
            )
            if (editing.hypotheses.isNotEmpty()) {
                SkillButton(
                    "Дополнить гипотезы", { onAction(SkillAction.Generate()) }, enabled = canAppend,
                )
            }
        }
    }) {
        PromptEditors(editing, dispatchers, onEdit, promptLibrary) { stage, name, text ->
            onAction(SkillAction.SavePromptTemplate(stage, name, text))
        }
    }
}

internal fun Experiment.hypothesesAction(): SkillAction = when {
    hypotheses.isEmpty() -> SkillAction.Generate()
    inputsChangedSinceGeneration -> SkillAction.Regenerate
    else -> SkillAction.Navigate(SkillState.Step.Hypotheses)
}
