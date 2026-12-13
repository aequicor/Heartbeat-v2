package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment

@Composable
internal fun RunSettings(input: Experiment, onEdit: (Experiment) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
            SkillCount("Лимит гипотез", input.limit, { onEdit(input.copy(limit = it)) }, Modifier.weight(1f))
            SkillCount("Повторов", input.repeats, { onEdit(input.copy(repeats = it)) }, Modifier.weight(1f))
        }
        TransactionalSetting(input, onEdit)
    }
}

@Composable
internal fun TransactionalSetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    val enabled = input.project != ":unbound:"
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight)
                .toggleable(
                    value = input.transactional,
                    enabled = enabled,
                    role = Role.Checkbox,
                ) { checked ->
                    onEdit(input.copy(transactional = checked))
                }
                .padding(vertical = Layout.SmallGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val box = RoundedCornerShape(Tokens.ChoiceRadius)
            Box(
                Modifier.size(Tokens.SelectionTarget).clip(box)
                    .background(if (input.transactional) Tokens.Ink else Tokens.Canvas)
                    .border(Layout.Stroke, if (enabled) Tokens.FieldOutline else Tokens.DisabledAction, box),
                contentAlignment = Alignment.Center,
            ) {
                if (input.transactional) {
                    HbIcon(HbIconGlyph.Check, tint = Tokens.OnAction, size = Tokens.CriterionToggleKnob)
                }
            }
            SkillText(
                "Восстанавливать папку после прогона",
                size = 13,
                color = if (enabled) Tokens.Ink else Tokens.DisabledAction,
            )
        }
        if (input.transactional) {
            SkillText(
                "Все изменения в папке за время серии будут отменены. Не редактируйте проект до завершения.",
                size = 12,
                color = Colors.Warning,
            )
        } else if (!enabled) {
            SkillText("Доступно для эксперимента с выбранной папкой проекта.", size = 12, color = Tokens.FieldMuted)
        }
    }
}
