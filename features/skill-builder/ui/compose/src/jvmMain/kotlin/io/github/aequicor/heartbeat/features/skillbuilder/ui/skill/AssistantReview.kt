package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChange
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantProposal
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val ReviewFieldHeight = 84
private const val MultilineReviewHeight = 204

@Composable
internal fun AssistantReview(
    proposal: AssistantProposal,
    edit: AssistantDraft.Review,
    state: SkillState,
    showSummary: Boolean,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val enabled = state.assistantAvailable
    val shape = workspaceShapes.rounded(Tokens.RequestPanelRadius)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        Column(Modifier.fillMaxWidth().clip(shape).border(Layout.Stroke, authoringInk.Outline, shape)) {
            Column(
                Modifier.fillMaxWidth().padding(Layout.ContentInset),
                verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                SkillText(if (edit.editing) "Правка предложения" else "Предложение агента", bold = true)
                if (showSummary) SkillMarkdown(proposal.summary)
                if (proposal.clearsHistory && state.executionCount > 0) {
                    SkillText("При подтверждении изменятся критерии и очистится отчёт. " +
                        "Будет удалено исполнений: ${state.executionCount}.", bold = true)
                }
                proposal.evidence?.takeIf { it.isNotBlank() }?.let { evidence ->
                    TrialEvidence(proposal.id, evidence)
                }
            }
            proposal.changes.forEach { change ->
                key(change.id) {
                    Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.Outline))
                    ReviewChange(change, edit, enabled)
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            if (edit.editing) {
                val modified = edit.values.isNotEmpty() || edit.excluded.isNotEmpty()
                val anyIncluded = proposal.changes.any { it.id !in edit.excluded }
                SkillButton("Отмена", edit::clear)
                SkillButton("Обновить diff", { onAction(edit.action(proposal.id)) },
                    enabled = enabled && modified && anyIncluded, primary = true)
            } else {
                SkillButton("Отклонить", { onAction(Assistant.Reject(proposal.id)) }, enabled = state.assistantReady)
                SkillButton("Править", { edit.editing = true }, enabled = enabled)
                SkillButton("Подтвердить", { onAction(Assistant.Approve(proposal.id)) },
                    enabled = enabled && proposal.changes.isNotEmpty(), primary = true)
            }
        }
    }
}

@Composable
private fun TrialEvidence(id: String, evidence: String) {
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        RuleDisclosure("Результаты пробного прогона", expanded) { expanded = !expanded }
        if (expanded) SelectionContainer { SkillMarkdown(evidence) }
    }
}

@Composable
private fun ReviewChange(item: AssistantChange, edit: AssistantDraft.Review, enabled: Boolean) {
    val authoringInk = Tokens.current
    val included = item.id !in edit.excluded
    val select = if (edit.editing) {
        Modifier.skillFocus().toggleable(included, enabled, Role.Checkbox) { edit.include(item.id, it) }
    } else Modifier
    Column(
        Modifier.fillMaxWidth().padding(vertical = Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        Row(
            Modifier.fillMaxWidth().then(select).heightIn(min = Tokens.ActionHeight)
                .padding(horizontal = Layout.ContentInset),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (edit.editing) IncludeMark(included)
            SkillText(item.title, Modifier.weight(1f), size = 13, bold = true,
                color = if (included) authoringInk.Ink else authoringInk.FieldMuted)
            if (item.action && item.title != "Действие") {
                SkillText("Действие", size = 12, color = authoringInk.FieldMuted)
            }
        }
        if (included) {
            if (edit.editing && item.editable) {
                ReviewField(item, edit, enabled)
            } else if (item.action && item.before.isEmpty()) {
                if (item.after.isNotEmpty()) {
                    SelectionContainer(Modifier.padding(horizontal = Layout.ContentInset)) {
                        SkillText(item.after, size = 13)
                    }
                }
            } else {
                ReviewDiff(item)
            }
            if (item.reason.isNotBlank()) {
                SkillText(item.reason, Modifier.padding(horizontal = Layout.ContentInset),
                    size = 12, color = authoringInk.FieldMuted)
            }
        }
    }
}

@Composable
private fun ReviewField(item: AssistantChange, edit: AssistantDraft.Review, enabled: Boolean) {
    val authoringInk = Tokens.current
    val structured = item.editor != item.after
    val multiline = structured || '\n' in item.editor
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        if (structured) SkillText("Можно уточнить в сообщении или изменить JSON", size = 12,
            color = authoringInk.FieldMuted)
        SkillField(
            edit.values[item.id] ?: item.editor, item.title, { edit.change(item, it) },
            height = if (multiline) MultilineReviewHeight else ReviewFieldHeight, enabled = enabled,
        )
    }
}

@Composable
private fun IncludeMark(included: Boolean) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val shape = workspaceShapes.rounded(Tokens.ChoiceRadius)
    Box(
        Modifier.size(Tokens.SelectionTarget).clip(shape)
            .background(if (included) authoringInk.Ink else authoringInk.Canvas)
            .border(Layout.Stroke, authoringInk.FieldOutline, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (included) HbIcon(HbIconGlyph.Check, tint = authoringInk.OnAction, size = Tokens.CriterionToggleKnob)
    }
}

@Composable
private fun ReviewDiff(item: AssistantChange) {
    val lines = remember(item) { Hypothesis.diff(item.before, item.after) }
    val blocks = remember(lines) { diffBlocks(lines) }
    Column(Modifier.fillMaxWidth()) {
        blocks.forEach { block ->
            var expanded by rememberSaveable(block.start) { mutableStateOf(false) }
            if (block.foldable) {
                Box(Modifier.padding(horizontal = Layout.ContentInset)) {
                    RuleDisclosure("Без изменений · ${block.count}", expanded) { expanded = !expanded }
                }
            }
            if (!block.foldable || expanded) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth()) {
                        for (index in block.start until block.endExclusive) {
                            val (sign, value) = lines[index]
                            ReviewLine(sign, value.removeSuffix("\n").removeSuffix("\r"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewLine(sign: Char, value: String) {
    val authoringInk = Tokens.current
    val colors = Colors.current
    val surface = when (sign) {
        '-' -> colors.DiffDeletedSurface
        '+' -> colors.DiffAddedSurface
        else -> authoringInk.Canvas
    }
    val color = when (sign) {
        '-' -> colors.DiffDeletedInk
        '+' -> colors.DiffAddedInk
        else -> authoringInk.MatrixInk
    }
    Row(
        Modifier.fillMaxWidth().background(surface)
            .padding(horizontal = Layout.ContentInset, vertical = Tokens.DiffInset),
    ) {
        SkillText(if (sign == '-') "−" else sign.toString(), Modifier.width(Tokens.DiffSign), bold = true, size = 13)
        AuroraText(
            value, Modifier.weight(1f),
            style = HbTypography.Body.copy(
                fontSize = Tokens.RequestBody, lineHeight = Tokens.CodeLineHeight, color = color,
                textDecoration = if (sign == '-') TextDecoration.LineThrough else TextDecoration.None,
            ),
        )
    }
}
