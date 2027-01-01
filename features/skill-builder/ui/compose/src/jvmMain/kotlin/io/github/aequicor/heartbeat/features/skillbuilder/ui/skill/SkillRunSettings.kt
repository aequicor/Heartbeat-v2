package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun RunSettings(input: Experiment, busy: Boolean = false, onEdit: (Experiment) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            verticalAlignment = Alignment.Bottom,
        ) {
            SkillCount("Гипотез за раз", input.limit, { onEdit(input.copy(limit = it)) }, Modifier.weight(1f))
            SkillCount(
                "Критериев от агента", input.criteriaLimit, { onEdit(input.copy(criteriaLimit = it)) },
                Modifier.weight(1f), maxCount = Experiment.MaxCriteria,
            )
            SkillCount("Повторов", input.repeats, { onEdit(input.copy(repeats = it)) }, Modifier.weight(1f))
        }
        ThroughSettings(input, onEdit)
        SharedPreparationSetting(input, onEdit)
        RunToggle(
            "Запустить эксперимент в worktree",
            "Отдельная папка с последним коммитом. Правки в основном проекте не прервут серию.",
            input.runInWorktree,
            enabled = !busy,
        ) { onEdit(input.copy(runInWorktree = it)) }
        BaselineSetting(input, onEdit)
        ConflictPolicySetting(input, onEdit)
    }
}

@Composable
private fun SharedPreparationSetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    RunToggle(
        "Общая подготовка серии",
        "Одно исследование проекта для всех исполнителей.",
        input.sharedPreparation,
    ) { onEdit(input.copy(sharedPreparation = it)) }
}

@Composable
private fun ThroughSettings(input: Experiment, onEdit: (Experiment) -> Unit) {
    val authoringInk = Tokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RunToggle(
            "Сквозные гипотезы",
            "После оценки агент дорабатывает и проверяет гипотезы. Первая серия не входит в лимит.",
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
                inset, size = 12, color = authoringInk.FieldMuted,
            )
        }
    }
}

@Composable
private fun RunToggle(
    label: String,
    hint: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        val box = workspaceShapes.rounded(Tokens.ChoiceRadius)
        Box(
            Modifier.size(Tokens.SelectionTarget).clip(box)
                .background(if (checked) authoringInk.Ink else authoringInk.Canvas)
                .border(Layout.Stroke, authoringInk.FieldOutline, box),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) HbIcon(HbIconGlyph.Check, tint = authoringInk.OnAction, size = Tokens.CriterionToggleKnob)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(label, size = 13, bold = checked,
                color = if (enabled) authoringInk.Ink else authoringInk.FieldMuted)
            SkillText(hint, size = 12, color = authoringInk.FieldMuted)
        }
    }
}

@Composable
private fun BaselineSetting(input: Experiment, onEdit: (Experiment) -> Unit) {
    val workspaceInk = Colors.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RunToggle(
            "Прогон исходного окружения",
            "Сравнить гипотезы с текущими настройками проекта.",
            !input.skipBaseline,
        ) { onEdit(input.copy(skipBaseline = !it)) }
        if (input.skipBaseline && input.selected.isEmpty()) {
            SkillText(
                "Выберите хотя бы одну гипотезу, иначе запускать нечего.",
                size = 12,
                color = workspaceInk.Warning,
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
    val authoringInk = Tokens.current
    val selected = PolicyOptions.first { it.policy == input.conflictPolicy }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        InputLabel(if (input.runInWorktree) "Если папка worktree изменится" else "Если папка проекта изменится")
        SkillChoice(selected.title, PolicyOptions.map { it.policy.name to it.title }, selected.policy.name) { name ->
            val policy = PolicyOptions.first { it.policy.name == name }.policy
            if (policy != input.conflictPolicy) onEdit(input.copy(conflictPolicy = policy))
        }
        SkillText(selected.detail, size = 12, color = authoringInk.FieldMuted)
    }
}
