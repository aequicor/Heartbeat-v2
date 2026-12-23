package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment

@Composable
internal fun RunSettings(input: Experiment, onEdit: (Experiment) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            verticalAlignment = Alignment.Bottom,
        ) {
            SkillCount("Гипотез за раз", input.limit, { onEdit(input.copy(limit = it)) }, Modifier.weight(1f))
            SkillCount(
                "Лимит критериев", input.criteriaLimit, { onEdit(input.copy(criteriaLimit = it)) },
                Modifier.weight(1f), maxCount = Experiment.MaxCriteria,
            )
        }
        RepeatCount("Повторов", input.repeats, { onEdit(input.copy(repeats = it)) })
        ThroughSettings(input, onEdit)
        SharedPreparationSetting(input, onEdit)
        BaselineSetting(input, onEdit)
        ConflictPolicySetting(input, onEdit)
    }
}

@Composable
private fun SharedPreparationSetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    RunToggle(
        "Общая подготовка серии",
        "Исследование проекта выполняется один раз перед серией, его заметки получают все исполнители.",
        input.sharedPreparation,
    ) { onEdit(input.copy(sharedPreparation = it)) }
}

@Composable
private fun ThroughSettings(input: Experiment, onEdit: (Experiment) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RunToggle(
            "Сквозные гипотезы",
            "После оценки агент дорабатывает гипотезы и проверяет их снова. Первая серия в лимит не входит.",
            input.throughHypothesesEnabled,
        ) { onEdit(input.copy(throughHypothesesEnabled = it)) }
        val inset = Modifier.padding(start = Tokens.SelectionTarget + Layout.Space)
        if (input.throughHypothesesEnabled) {
            RepeatCount(
                ThroughLabels.Limit, input.throughRepeatLimit, { onEdit(input.copy(throughRepeatLimit = it)) }, inset,
            )
        }
        if (input.hypotheses.any { it.throughRepeatLimit != input.defaultThroughRepeatLimit }) {
            SkillText(
                "Изменение общей настройки заменит индивидуальные лимиты на карточках.",
                inset, size = 12, color = Tokens.FieldMuted,
            )
        }
    }
}

@Composable
private fun RunToggle(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        val box = RoundedCornerShape(Tokens.ChoiceRadius)
        Box(
            Modifier.size(Tokens.SelectionTarget).clip(box)
                .background(if (checked) Tokens.Ink else Tokens.Canvas)
                .border(Layout.Stroke, Tokens.FieldOutline, box),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) HbIcon(HbIconGlyph.Check, tint = Tokens.OnAction, size = Tokens.CriterionToggleKnob)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(label, size = 13, bold = checked)
            SkillText(hint, size = 12, color = Tokens.FieldMuted)
        }
    }
}

@Composable
private fun BaselineSetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RunToggle(
            "Без прогона исполнения в исходном окружении",
            "Запускать только выбранные гипотезы, без baseline.",
            input.skipBaseline,
        ) { onEdit(input.copy(skipBaseline = it)) }
        if (input.skipBaseline && input.selected.isEmpty()) {
            SkillText(
                "Выберите хотя бы одну гипотезу, иначе запускать нечего.",
                size = 12,
                color = Colors.Warning,
            )
        }
    }
}

private data class PolicyOption(val policy: ConflictPolicy, val title: String, val detail: String)

private val PolicyOptions = listOf(
    PolicyOption(
        ConflictPolicy.Stop,
        "Остановить и показать выбор",
        "Работа приостановится. Вы решите, откатить изменения или сохранить их.",
    ),
    PolicyOption(
        ConflictPolicy.ContinueAndRestore,
        "Продолжить, затем восстановить папку",
        "Оценка продолжится, после серии папка вернётся к исходному состоянию.",
    ),
    PolicyOption(
        ConflictPolicy.ContinueAndKeep,
        "Продолжить и сохранить изменения",
        "Оценка продолжится, изменения останутся и станут новым исходным состоянием.",
    ),
)

@Composable
private fun ConflictPolicySetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        SkillText("Если папка проекта изменится", size = 13, bold = true)
        PolicyOptions.forEach { option ->
            val selected = input.conflictPolicy == option.policy
            Row(
                Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight)
                    .selectable(selected = selected, role = Role.RadioButton) {
                        if (!selected) onEdit(input.copy(conflictPolicy = option.policy))
                    }
                    .padding(vertical = Layout.SmallGap),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            ) {
                Box(
                    Modifier.size(Tokens.SelectionTarget).clip(CircleShape)
                        .border(Layout.Stroke, if (selected) Tokens.Ink else Tokens.FieldOutline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(Modifier.size(Tokens.RoleMark).clip(CircleShape).background(Tokens.Ink))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                    SkillText(option.title, size = 13, bold = selected)
                    SkillText(option.detail, size = 12, color = Tokens.FieldMuted)
                }
            }
        }
    }
}
