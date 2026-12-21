package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbCheckbox
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

@Composable
internal fun PreparationDialog(state: SkillState, onAction: (SkillAction) -> Unit) {
    val pending = state.preparation ?: return
    val busy = state.busy != null
    val close = { if (!busy) onAction(SkillAction.CancelPreparation) }
    SkillDialog("Подготовка эксперимента", close) {
        SkillText(
            "Агент подготовки предложил исключить из снимка и отчёта следующие пути. " +
                "Отметьте те, которые нужно применить.",
            size = 13,
        )
        pending.candidates.forEach { path ->
            HbCheckbox(
                label = path,
                checked = path in pending.selected,
                onCheckedChange = { onAction(SkillAction.TogglePreparationPath(path)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End),
        ) {
            SkillButton("Отмена", close, enabled = !busy)
            SkillButton(
                when (pending.next) {
                    SkillState.Preparation.Next.Execute -> "Запустить эксперимент"
                    SkillState.Preparation.Next.Assistant -> "Продолжить"
                    else -> "Сформировать гипотезы"
                },
                { onAction(SkillAction.ConfirmPreparation) },
                primary = true,
                enabled = !busy,
            )
        }
    }
}
