package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun QueueButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: HbIconGlyph? = null,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focus by source.collectIsFocusedAsState()
    val hover by source.collectIsHoveredAsState()
    val shape = workspaceShapes.rounded(Tokens.QueueButtonRadius)
    val ink = if (primary) authoringInk.OnAction else authoringInk.QueueText
    val surface = when {
        primary -> if (hover) authoringInk.ActionHover else authoringInk.Action
        hover -> authoringInk.HeaderHover
        else -> authoringInk.Canvas
    }
    val edge = if (focus) authoringInk.HeaderGeneration else if (primary) surface else authoringInk.QueueEdge
    Row(
        modifier.skillFocus().heightIn(min = Tokens.HeaderControlHeight).clip(shape).background(surface)
            .border(if (focus) Layout.FrameStroke else Layout.Stroke, edge, shape)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Tokens.QueueReviewInset, vertical = Layout.Space),
        horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) HbIcon(icon, tint = ink, size = Tokens.QueuePrimaryIcon)
        else if (primary) QueuePlay()
        SkillText(text, size = 13, color = ink, bold = primary)
    }
}

@Composable
internal fun RepeatReview(
    state: SkillState,
    result: ExecutionResult,
    variant: Hypothesis?,
    changes: Map<String, String>,
    selected: Set<String>,
    onSelect: (Set<String>) -> Unit,
    onAction: (SkillAction) -> Unit,
    onDecision: (Decision) -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val waiting = state.waiting?.id == result.id
    val conflict = state.reviewConflict.takeIf { waiting }
    var expanded by remember(result.id) { mutableStateOf(false) }
    val config = variant?.files.orEmpty()
    val output = result.artifacts?.changedFiles.orEmpty()
    val caption = state.reviewFolderCaption(waiting)
    Column(
        Modifier.fillMaxWidth().background(authoringInk.QueueSurface)
            .padding(horizontal = Tokens.QueueCardPadding, vertical = Tokens.QueueReviewInset),
        verticalArrangement = Arrangement.spacedBy(Tokens.HeaderRowGap),
    ) {
        ReviewWorktree(state, waiting)
        if (conflict != null) {
            SkillText(conflict, color = workspaceInk.Error)
            QueueButton("Повторить перенос", { onDecision(Decision.Retry) }, icon = HbIconGlyph.Retry)
            return@Column
        }
        if (waiting && state.busy != null) {
            SkillText(state.busy.orEmpty(), size = 13)
            return@Column
        }
        if (!waiting && !state.canRestartRevision) {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
                SkillText("Можно продолжить", bold = true, color = authoringInk.QueueText)
                SkillText("Проект восстановлен. Оценщик получит сохранённый результат повтора № ${result.number}.",
                    size = 13, color = authoringInk.QueueSecondary)
            }
        }
        val files: @Composable () -> Unit = {
            FileDisclosure((config.keys + output).size, caption, expanded, waiting) { expanded = !expanded }
        }
        val actions: @Composable (Boolean) -> Unit = { small ->
            ReviewButtons(state, result, variant, waiting, small, onAction, onDecision)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val compact = maxWidth < Tokens.QueueControlsNarrow * scale
            if (maxWidth < Tokens.QueueStacked * scale) {
                Column(verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
                    files()
                    actions(compact)
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Tokens.QueueReviewInset)) {
                    Column(Modifier.weight(1f)) { files() }
                    actions(false)
                }
            }
        }
        if (expanded) {
            FileList("гипотезы", config.keys.toList()) { name -> configurationStatus(config, name, result) }
            FileList("исполнителя", output) { "Изменён" }
        }
        if (waiting && changes.isNotEmpty()) ReviewFiles(changes, selected, onSelect)
    }
}

private fun SkillState.reviewFolderCaption(waiting: Boolean): String? {
    if (!waiting || run?.worktree != null) return null
    return projects.firstOrNull { it.id == current?.project }?.let { "В папке ${it.name}" }
}

@Composable
private fun ReviewWorktree(state: SkillState, waiting: Boolean) {
    val tree = state.run?.worktree ?: return
    if (waiting) SelectionContainer { SkillText("Папка для проверки · ${tree.path}", size = 13) }
}

private fun configurationStatus(config: Map<String, String?>, name: String, result: ExecutionResult): String = when {
    config[name] == null -> "Удалён"
    result.artifacts?.configurationBefore?.get(name) == null -> "Создан"
    else -> "Изменён"
}

@Composable
private fun ReviewButtons(
    state: SkillState,
    result: ExecutionResult,
    variant: Hypothesis?,
    waiting: Boolean,
    small: Boolean,
    onAction: (SkillAction) -> Unit,
    onDecision: (Decision) -> Unit,
) {
    val wide = if (small) Modifier.fillMaxWidth() else Modifier
    val proceed: @Composable () -> Unit = {
        when {
            waiting -> QueueButton("Продолжить исполнение", { onDecision(Decision.Evaluate) }, wide, true)
            state.canRestartRevision -> QueueButton("Запустить исправленную версию", {
                onAction(Review(result.id, Decision.Restart))
            }, wide, true)
            else -> state.continuation?.let { action ->
                QueueButton(action.label, { onAction(action.action) }, wide, true)
            }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Tokens.NavigationActionGap),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (small) proceed()
        if (waiting && variant != null) {
            RevisionActions(state, variant.id, onAction, wide) { onDecision(Decision.Edit) }
        } else if (!waiting && !state.canRestartRevision) {
            QueueButton("Доработать гипотезу", {
                onAction(SkillAction.RefineResult(result.id, automatic = false))
            }, wide, icon = HbIconGlyph.Pencil)
        }
        if (!small) proceed()
    }
}

@Composable
private fun FileDisclosure(count: Int, caption: String?, expanded: Boolean, waiting: Boolean, onToggle: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focus by source.collectIsFocusedAsState()
    val hover by source.collectIsHoveredAsState()
    val shape = workspaceShapes.rounded(Tokens.QueueButtonRadius)
    Row(
        Modifier.skillFocus().clip(shape)
            .then(if (hover) Modifier.background(authoringInk.HeaderHover) else Modifier)
            .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.HeaderGeneration, shape) else Modifier)
            .semantics { stateDescription = if (expanded) "Файлы раскрыты" else "Файлы свёрнуты" }
            .clickable(source, null, role = Role.Button, onClick = onToggle)
            .padding(horizontal = Tokens.CompactGap, vertical = Tokens.QueuePillPadding),
        horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QueueFilesIcon()
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                SkillText(fileSummary(count, waiting), bold = true, size = 13, color = authoringInk.QueueText)
                HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else Tokens.QueueChevronClosed),
                    tint = authoringInk.QueueSecondary, size = Tokens.QueueClockSize)
            }
            if (caption != null) SkillText(caption, size = 12, color = authoringInk.QueueSecondary)
        }
    }
}

private const val Tenths = 10
private const val Hundreds = 100
private val Teens = 11..14
private val Few = 2..4

private fun fileCount(count: Int): String = when {
    count % Hundreds in Teens -> "$count файлов"
    count % Tenths == 1 -> "$count файл"
    count % Tenths in Few -> "$count файла"
    else -> "$count файлов"
}

private fun fileSummary(count: Int, waiting: Boolean): String = when {
    count == 0 -> "Без изменений файлов"
    !waiting -> if (count % Tenths == 1 && count % Hundreds !in Teens) "Изменения в $count файле"
        else "Изменения в $count файлах"
    count % Tenths == 1 && count % Hundreds !in Teens -> "Изменён ${fileCount(count)}"
    else -> "Изменено ${fileCount(count)}"
}

@Composable
private fun FileList(title: String, items: List<String>, status: (String) -> String) {
    val authoringInk = Tokens.current
    if (items.isEmpty()) return
    SkillText("${fileCount(items.size)} $title", size = 13, bold = true)
    Column(Modifier.fillMaxWidth().background(authoringInk.Canvas, SkillUi.shape).padding(horizontal =
        Layout.ContentInset)) {
        items.forEach { name ->
            Row(Modifier.fillMaxWidth().padding(vertical = Layout.Space),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically) {
                HbIcon(HbIconGlyph.Document, tint = authoringInk.QueueSecondary, size = Layout.Glyph)
                SkillText(name, Modifier.weight(1f), size = 12)
                SkillText(status(name), size = 12, color = authoringInk.QueueSecondary)
            }
        }
    }
}
