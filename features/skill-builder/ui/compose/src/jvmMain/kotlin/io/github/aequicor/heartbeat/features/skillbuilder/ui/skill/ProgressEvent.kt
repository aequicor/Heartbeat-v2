package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity

private const val CaptionSize = 12
private const val ActionSize = 13
private const val ExpandedAngle = 180f
private const val SummaryLines = 2
private const val ReasoningPreviewChars = 240
private const val ReasoningPreviewLines = 3

@Composable
internal fun ProgressEvent(event: Activity, heading: Boolean, onRead: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
        if (heading && event.phase.isNotBlank() && event.phase != event.title) {
            SkillText(event.phase, Modifier.padding(top = Layout.SmallGap), bold = true, size = ActionSize)
        }
        when (event.kind) {
            "message" -> AgentMessage(event)
            "reasoning" -> AgentReasoning(event)
            "prompt" -> TaskPreview(event.title, event.detail, onRead)
            else -> AgentOperation(event, onRead)
        }
    }
}

@Composable
private fun AgentMessage(event: Activity) {
    AgentHeading(event, event.role())
    SelectionContainer { SkillMarkdown(event.title) }
}

@Composable
private fun AgentReasoning(event: Activity) {
    val long = event.title.length > ReasoningPreviewChars ||
        event.title.lineSequence().count() > ReasoningPreviewLines
    var expanded by rememberSaveable(event.id) { mutableStateOf(false) }
    AgentHeading(event, "${event.role()} · Размышления")
    if (!long || expanded) {
        SelectionContainer { SkillMarkdown(event.title) }
    } else {
        BasicText(
            event.title,
            maxLines = ReasoningPreviewLines,
            overflow = TextOverflow.Ellipsis,
            style = HbTypography.Body.copy(color = Tokens.MatrixInk),
        )
    }
    if (long) {
        RuleDisclosure(if (expanded) "Свернуть" else "Показать полностью", expanded) { expanded = !expanded }
    }
}

private fun Activity.role(): String = when (phase) {
    "Оценка" -> "Оценщик"
    "Критерии" -> "Составитель критериев"
    "Исполнение" -> "Исполнитель"
    "Обсуждение гипотезы" -> "Агент гипотез"
    else -> "Агент"
}

@Composable
private fun AgentHeading(event: Activity, label: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkillText(label, Modifier.weight(1f), size = CaptionSize, color = Tokens.FieldMuted)
        EventStatus(event)
    }
}

@Composable
private fun AgentOperation(event: Activity, onRead: () -> Unit) {
    val hasDetails = event.detail.isNotBlank() || event.files.isNotEmpty()
    var expanded by rememberSaveable(event.id) { mutableStateOf(false) }
    val control = if (hasDetails) {
        Modifier.clip(SkillUi.shape).semantics {
            stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто"
        }.clickable(role = Role.Button) {
            expanded = !expanded
            if (expanded) onRead()
        }
    } else Modifier
    Column(
        Modifier.fillMaxWidth().then(control),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.RequestControlSize),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = if (event.status == "failed") Colors.Error else Tokens.QueueStatusInk
            HbIcon(event.glyph(), tint = tint, size = Tokens.HeaderIcon)
            SkillText(event.title, Modifier.weight(1f), size = ActionSize, color = tint)
            EventStatus(event)
            if (hasDetails) {
                HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) ExpandedAngle else 0f),
                    tint = tint, size = Layout.MessageMenuChevron)
            }
        }
        if (hasDetails && !expanded) OperationPreview(event)
    }
    if (hasDetails && expanded) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                event.files.forEach { SkillCode(it) }
                if (event.detail.isNotBlank()) SkillCode(event.detail)
            }
        }
    }
}

@Composable
private fun OperationPreview(event: Activity) {
    val file = event.files.firstOrNull().orEmpty()
    val summary = when {
        event.detail.startsWith("$ ") -> event.detail.substringBefore('\n')
        file.isNotEmpty() -> if (event.files.size == 1) file else "$file · ещё ${event.files.size - 1}"
        else -> event.detail.substringBefore('\n')
    }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        if (summary.isNotBlank() && !event.title.contains(summary.removePrefix("$ "))) {
            BasicText(
                summary, Modifier.padding(start = Layout.MessageMenuBadge)
                    .background(Tokens.ControlSurface, SkillUi.shape)
                    .padding(horizontal = Layout.Space, vertical = Layout.SmallGap),
                style = HbTypography.Code.copy(
                    color = Tokens.MatrixInk, fontSize = Tokens.CodeSize, lineHeight = Tokens.CodeLineHeight,
                ), maxLines = SummaryLines, overflow = TextOverflow.Ellipsis,
            )
        }
        if (event.status == "failed" && event.detail.isNotBlank()) {
            val reason = event.detail.lineSequence().lastOrNull(String::isNotBlank)
            if (reason != null && reason != summary) {
                BasicText(reason, Modifier.padding(start = Layout.MessageMenuBadge),
                    style = HbTypography.Label.copy(color = Colors.Error, fontSize = Tokens.DetailSize),
                    maxLines = SummaryLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun EventStatus(event: Activity) {
    val label = when (event.status) {
        "pending" -> "Ожидание"
        "running" -> "В работе"
        "failed" -> "Ошибка"
        "cancelled" -> "Отменено"
        else -> null
    }
    if (label != null && !event.title.startsWith(label)) {
        SkillText(label, size = CaptionSize, color = if (event.status == "failed") Colors.Error else Tokens.FieldMuted)
    }
    if (event.status == "done" && event.kind == "tool") {
        HbIcon(HbIconGlyph.Check, tint = Colors.DiffAddedInk, size = Layout.MessageMenuChevron)
    }
    if (event.time.isNotBlank()) {
        SkillText(event.time, size = CaptionSize, color = Tokens.FieldMuted)
    }
}

private fun Activity.glyph(): HbIconGlyph = when {
    status == "failed" -> HbIconGlyph.ShieldAlert
    status == "cancelled" -> HbIconGlyph.Stop
    kind == "request" -> HbIconGlyph.Message
    detail.startsWith("$ ") -> HbIconGlyph.Terminal
    files.isNotEmpty() -> HbIconGlyph.Document
    kind == "tool" -> HbIconGlyph.Terminal
    status == "done" -> HbIconGlyph.Check
    else -> HbIconGlyph.Thinking
}
