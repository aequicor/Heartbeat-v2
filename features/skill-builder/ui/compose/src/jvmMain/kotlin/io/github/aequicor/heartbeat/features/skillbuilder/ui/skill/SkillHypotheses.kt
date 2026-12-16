package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.newHypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface
import kotlin.uuid.Uuid

private const val HypothesisTitleSize = 16

@Composable
internal fun Hypotheses(
    state: SkillState,
    input: Experiment,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    var editor by remember { mutableStateOf<Hypothesis?>(null) }
    var deleting by remember { mutableStateOf<Hypothesis?>(null) }
    val automatic = state.automaticEdit?.takeIf { state.busy != null && state.step == Step.Hypotheses }
    if (state.busy != null && automatic == null) {
        SkillText("Агент готовит изменения…", Modifier.padding(Layout.ContentInset))
        return
    }
    if (automatic == null) {
        val dispatch by rememberUpdatedState(onAction)
        val paths = (input.hypotheses + input.drafts.values).flatMap { it.files.keys }.toSet()
        SideEffect(paths) { if (paths.isNotEmpty()) dispatch(SkillAction.IndexFiles) }
        HypothesesPage(state, input, onAction, { editor = it }, { deleting = it })
    }
    val deletingHypothesis = deleting.takeIf { automatic == null }
    if (deletingHypothesis != null) {
        HypothesisDeleteDialog(deletingHypothesis, { deleting = null }) {
            onAction(SkillAction.Edit(input.copy(
                hypotheses = input.hypotheses - deletingHypothesis,
                drafts = input.drafts - deletingHypothesis.id,
            )))
            deleting = null
        }
    }
    val editing = automatic?.parent ?: editor
    if (editing != null) {
        val original = automatic?.parent ?: input.drafts[editing.id] ?: editing
        val before = if (automatic == null) state.before else state.before + state.run?.results
            ?.lastOrNull { it.variant == automatic.parent }?.artifacts?.configurationBefore.orEmpty()
        HypothesisEditor(
            original, input, dispatchers, before, state.failure?.message,
            automatic = automatic,
            onClose = { editor = null },
            onDraftChange = { onAction(SkillAction.Draft(input.id, it)) },
        ) { value, refine ->
            if (refine) onAction(SkillAction.Generate(value))
            else {
                onAction(SkillAction.Commit(input.id, value))
                editor = null
            }
        }
    }
}

@Composable
private fun HypothesesPage(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: (Hypothesis) -> Unit,
) {
    var confirm by remember(input.id, state.run?.id) { mutableStateOf(false) }
    val through = input.hasThroughHypotheses
    val reason = if (through) startBlockReason(state, input) else null
    val criteria = { onAction(SkillAction.Navigate(Step.Criteria)) }
    fun proceed() {
        when {
            !through -> criteria()
            state.run != null -> confirm = true
            else -> onAction(SkillAction.Start)
        }
    }
    SkillPage(
        onBack = { onAction(SkillAction.Navigate(Step.Inputs)) },
        label = if (through) "Запустить цикл" else "К критериям  →",
        enabled = reason == null,
        onProceed = ::proceed,
    ) {
        HypothesisList(input, state.before, onAction, onEdit, onDelete)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillButton("＋  Новая гипотеза", { onEdit(input.newHypothesis()) })
            if (through) SkillButton("К критериям  →", criteria)
        }
        if (reason != null) SkillText(reason, size = 13, color = Colors.Warning)
        if (input.selected.isEmpty() && !input.skipBaseline) SkillText("Только исходное окружение")
    }
    if (confirm) ConfirmNewRun({ confirm = false }, onAction)
}

@Composable
private fun HypothesisList(
    input: Experiment,
    before: Map<String, String?>,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: (Hypothesis) -> Unit,
) {
    if (input.hypotheses.isEmpty() && input.drafts.isEmpty()) {
        SkillText("Гипотез пока нет. Можно проверить исходное окружение.")
    }
    input.hypotheses.forEachIndexed { index, h ->
        key(h.id) {
            HypothesisCard(h, input, before, index == 0,
                { onAction(SkillAction.Edit(input.withCardEdit(h, it))) }, onEdit, { onDelete(h) })
        }
    }
    input.drafts.values.forEach { draft ->
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Черновик · ${draft.name.ifBlank { "Новая гипотеза" }}", { onEdit(draft) },
                Modifier.weight(1f))
            SkillButton("Удалить черновик", { onAction(SkillAction.Draft(input.id, draft, discard = true)) })
        }
    }
}

private fun Experiment.withCardEdit(previous: Hypothesis, next: Hypothesis): Experiment {
    val draft = drafts[next.id]
    // Committing an older text draft must not revert a limit changed on the card.
    val updatedDrafts = if (draft != null && previous.throughRepeatLimit != next.throughRepeatLimit) {
        drafts + (next.id to draft.copy(throughRepeatLimit = next.throughRepeatLimit))
    } else drafts
    return copy(hypotheses = hypotheses.map { if (it.id == next.id) next else it }, drafts = updatedDrafts)
}

@Composable
private fun HypothesisDeleteDialog(value: Hypothesis, onClose: () -> Unit, onDelete: () -> Unit) {
    SkillDialog("Удалить гипотезу «${value.name}»?", onClose) {
        SkillButton("Удалить", onDelete, primary = true)
        SkillButton("Отмена", onClose)
    }
}

@Composable
private fun HypothesisCard(
    h: Hypothesis,
    input: Experiment,
    before: Map<String, String?>,
    initiallyExpanded: Boolean,
    onSave: (Hypothesis) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
) {
    val prompt = input.prompt
    val changes = remember(h.prompt, h.files, before, prompt) { HypothesisChanges(h, before, prompt) }
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().border(Layout.Stroke, line, shape).clip(shape)) {
        Column(Modifier.padding(Layout.MessageGap), verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
            HypothesisHeading(h, changes.count, expanded, onSave, { onEdit(h) },
                { expanded = !expanded }, { menu = !menu })
            if (menu) HypothesisMenu(h, onEdit, onDelete) { menu = false }
            Column(
                Modifier.padding(start = SkillTokens.HypothesisTextIndent),
                verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
            ) {
                HypothesisDescription(h.description)
                HypothesisBadges(h, changes)
                ThroughHypothesisSetting(h, input.throughRepeatLimit, onSave)
            }
        }
        if (expanded && changes.count > 0) {
            DiffPreview {
                changes.prompt?.let { PromptChanges(prompt, it) }
                changes.files.forEach { (file, text) -> PromptChanges(before[file], text, file, file in before) }
            }
        }
    }
}

@Composable
private fun HypothesisHeading(
    h: Hypothesis,
    changeCount: Int,
    expanded: Boolean,
    onSave: (Hypothesis) -> Unit,
    onEdit: () -> Unit,
    onExpand: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
        Box(Modifier.size(SkillTokens.SelectionTarget)
            .clip(RoundedCornerShape(SkillTokens.ChoiceRadius)).border(Layout.Stroke, ink)
            .background(if (h.selected) ink else SkillTokens.Canvas)
            .semantics { contentDescription = "Включить в запуск: ${h.name}" }
            .toggleable(value = h.selected, role = Role.Checkbox) { onSave(h.copy(selected = it)) },
            Alignment.Center) {
            if (h.selected) HbIcon(HbIconGlyph.Check, tint = SkillTokens.OnAction, size = SkillTokens.HeaderIcon)
        }
        SkillText(h.name, Modifier.weight(1f), true, HypothesisTitleSize)
        SkillIcon(HbIconGlyph.Pencil, "Доработать гипотезу", onEdit)
        if (changeCount > 0) {
            SkillButton(if (expanded) "Скрыть изменения · $changeCount" else "Изменения · $changeCount", onExpand)
        }
        SkillIcon(HbIconGlyph.More, "Действия", onMenu)
    }
}

@Composable
private fun HypothesisMenu(
    h: Hypothesis,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillButton("Редактировать", { onEdit(h); onClose() })
        SkillButton("Клонировать", {
            onEdit(h.copy(id = Uuid.random().toString(), name = "${h.name} · Копия", generatedByAgent = false))
            onClose()
        })
        SkillButton("Удалить", { onDelete(); onClose() })
    }
}

@Composable
private fun HypothesisBadges(h: Hypothesis, changes: HypothesisChanges) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        HypothesisBadge(if (h.selected) "В очереди" else "Пропустить при запуске")
        if (changes.prompt != null) HypothesisBadge("Промпт")
        if (changes.files.isNotEmpty()) HypothesisBadge("Настройки · ${changes.files.size}")
        if (!h.draft.isNullOrBlank()) HypothesisBadge("Есть черновик доработки")
    }
}

@Composable
private fun HypothesisBadge(value: String) {
    SkillText(
        value,
        Modifier.background(surface, shape).padding(horizontal = Layout.Space, vertical = Layout.SmallGap),
        size = 12,
        color = Colors.Muted,
    )
}

@Composable
private fun HypothesisDescription(value: String) {
    if (value.isBlank()) return
    val formatted = remember(value) {
        buildAnnotatedString {
            value.lines().forEachIndexed { index, line ->
                if (index > 0) append("\n")
                val heading = line.startsWith("#")
                val text = if (heading) line.trimStart('#', ' ') else line.replace(Regex("^[-*] "), "• ")
                val tokens = Regex("([*][*][^*]+[*][*]|`[^`]+`)")
                var cursor = 0
                withStyle(SpanStyle(fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal)) {
                    tokens.findAll(text).forEach { match ->
                        append(text.substring(cursor, match.range.first))
                        val bold = match.value.startsWith("**")
                        withStyle(SpanStyle(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)) {
                            append(
                                if (bold) match.value.removeSurrounding("**")
                                else match.value.removeSurrounding("`"),
                            )
                        }
                        cursor = match.range.last + 1
                    }
                    append(text.substring(cursor))
                }
            }
        }
    }
    BasicText(formatted, style = HbTypography.Body.copy(color = ink, fontSize = SkillTokens.BodySize))
}
