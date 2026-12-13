package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface
import kotlin.uuid.Uuid

private const val HypothesisTitleSize = 16

@Composable
internal fun Hypotheses(
    input: Experiment,
    dispatchers: SkillDispatchers,
    before: Map<String, String?> = mapOf(),
    busy: Boolean = false,
    error: String? = null,
    onAction: (SkillAction) -> Unit,
) {
    val dispatch by rememberUpdatedState(onAction)
    val paths = (input.hypotheses + input.drafts.values).flatMap { it.files.keys }.toSet()
    SideEffect(paths) { if (paths.isNotEmpty()) dispatch(SkillAction.IndexFiles) }
    var editor by remember { mutableStateOf<Hypothesis?>(null) }
    var deleting by remember { mutableStateOf<Hypothesis?>(null) }
    if (busy) {
        SkillText("Агент готовит изменения…", Modifier.padding(Layout.ContentInset))
        return
    }
    fun save(h: Hypothesis) {
        val variants = input.hypotheses.map { if (it.id == h.id) h else it }
        onAction(SkillAction.Edit(input.copy(hypotheses = variants)))
    }
    SkillPage({ onAction(SkillAction.Navigate(Step.Inputs)) }, "К критериям  →", true,
        { onAction(SkillAction.Navigate(Step.Criteria)) }) {
        if (input.hypotheses.isEmpty() && input.drafts.isEmpty()) {
            SkillText("Гипотез пока нет. Можно проверить исходное окружение.")
        }
        input.hypotheses.forEachIndexed { index, h ->
            key(h.id) {
                HypothesisCard(h, input.prompt, before, index == 0, ::save,
                    { editor = it }, { deleting = h })
            }
        }
        input.drafts.values.forEach { draft ->
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillButton("Черновик · ${draft.name.ifBlank { "Новая гипотеза" }}", { editor = draft },
                    Modifier.weight(1f))
                SkillButton("Удалить черновик", { onAction(SkillAction.Draft(input.id, draft, discard = true)) })
            }
        }
        SkillButton("＋  Новая гипотеза", {
            editor = Hypothesis("", input.prompt)
        })
        if (input.selected.isEmpty()) SkillText("Только исходное окружение")
    }
    val deletingHypothesis = deleting
    if (deletingHypothesis != null) {
        HypothesisDeleteDialog(deletingHypothesis, { deleting = null }) {
            onAction(SkillAction.Edit(input.copy(
                hypotheses = input.hypotheses - deletingHypothesis,
                drafts = input.drafts - deletingHypothesis.id,
            )))
            deleting = null
        }
    }
    val editing = editor
    if (editing != null) {
        HypothesisEditor(input.drafts[editing.id] ?: editing, input, dispatchers, before, error, {
            editor = null
        }, {
            onAction(SkillAction.Draft(input.id, it))
        }) { value, refine ->
            if (refine) onAction(SkillAction.Generate(value))
            else {
                onAction(SkillAction.Commit(input.id, value))
                editor = null
            }
        }
    }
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
    prompt: String,
    before: Map<String, String?>,
    initiallyExpanded: Boolean,
    onSave: (Hypothesis) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
) {
    val changes = remember(h.prompt, h.files, prompt, before) { HypothesisChanges(h, prompt, before) }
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
            }
        }
        if (expanded && changes.count > 0) {
            DiffPreview {
                if (changes.prompt) PromptChanges(prompt, h.prompt)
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
        if (changes.prompt) HypothesisBadge("Промпт")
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
