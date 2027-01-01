package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbOrientation
import io.github.aequicor.heartbeat.designsystem.components.HbSplitter
import io.github.aequicor.heartbeat.designsystem.components.HbSplitterLabels
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun AssistantTrigger(state: SkillState, onClick: () -> Unit) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val chat = state.assistant
    val status = when {
        chat.requests.isNotEmpty() -> "Требуется ответ"
        chat.running -> "Агент работает"
        chat.proposal != null -> "Есть предложение"
        state.assistantOpen -> "Открыт"
        else -> "Закрыт"
    }
    val fill = when {
        state.assistantOpen -> authoringInk.SelectionSurface
        hover -> authoringInk.ControlSurface
        else -> authoringInk.Canvas
    }
    HbTooltip(Stage.Assistant.label) {
        Box(
            Modifier.size(Tokens.HeaderActionWidth).clip(SkillUi.shape).background(fill)
                .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.Ink, SkillUi.shape) else Modifier)
                .semantics {
                    contentDescription = Stage.Assistant.label
                    stateDescription = status
                }
                .clickable(source, null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            WorkingRobot(active = chat.running, ink = authoringInk.Ink)
            if (!state.assistantOpen && (chat.proposal != null || chat.requests.isNotEmpty())) {
                Box(Modifier.align(Alignment.TopEnd).size(Tokens.StatusDot).background(authoringInk.Ink, CircleShape))
            }
        }
    }
}

@Composable
internal fun AssistantLayout(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    content: @Composable () -> Unit,
) {
    val authoringInk = Tokens.current
    val id = state.current?.id
    val draft = remember(id) { AssistantDraft() }
    val unsent = state.assistant.unsent
    SideEffect(id, unsent?.id) {
        if (unsent != null) draft.restore(unsent)
    }
    val edit = remember(id, state.assistant.proposal?.id) { AssistantDraft.Review() }
    val toggle = { onAction(Assistant.Toggle) }
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val visible = state.assistantOpen && id != null
        val preferred = Tokens.RequestPanelWidth * scale
        val limit = maxWidth - Tokens.QueueFooterBreakpoint * scale
        val docked = visible && limit >= preferred
        var panelWidth by remember(scale) { mutableStateOf(preferred) }
        val width = if (docked) panelWidth.coerceIn(Tokens.AgentWorkChatMinWidth, limit)
        else minOf(preferred, maxWidth)
        Box(Modifier.fillMaxSize().then(if (docked) Modifier.padding(end = width) else Modifier)) {
            content()
        }
        if (visible) {
            if (!docked && maxWidth > width) {
                Box(Modifier.width(maxWidth - width).fillMaxHeight().background(authoringInk.RequestsScrim).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    onClickLabel = "Закрыть чат",
                    onClick = toggle,
                ))
            }
            key(id) {
                // A click in a gap of the overlay must never trigger a wizard button behind the panel.
                val shield = if (docked) Modifier else Modifier.pointerInput(Unit) { detectTapGestures {} }
                Row(Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight()
                    .background(authoringInk.Canvas).then(shield)) {
                    if (docked) HbSplitter(
                        orientation = HbOrientation.Vertical,
                        onResize = { delta -> panelWidth = (width - width * (delta / width.value))
                            .coerceIn(Tokens.AgentWorkChatMinWidth, limit) },
                        onReset = { panelWidth = preferred },
                        labels = HbSplitterLabels("Расширить чат", "Сузить чат", "Сбросить ширину чата"),
                    ) else Spacer(Modifier.fillMaxHeight().width(Layout.Stroke).background(authoringInk.Outline))
                    Column(Modifier.weight(1f).fillMaxHeight().onPreviewKeyEvent { event ->
                        if (event.key != Key.Escape || event.type != KeyEventType.KeyDown) false
                        else {
                            if (edit.editing) edit.clear() else toggle()
                            true
                        }
                    }) {
                        AssistantHeader(state, toggle)
                        HostedAssistantChat(state, dispatchers, draft, edit, onAction, onRequests, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantHeader(state: SkillState, onClose: () -> Unit) {
    val authoringInk = Tokens.current
    val profile = state.current?.assistantProfile ?: return
    val choices = state.choices[Stage.Assistant]?.takeIf { it.profile.engine == profile.engine }
    val engine = (state.engines[profile.engine] ?: profile.engine).removePrefix("ChatGPT / ")
    val model = choices?.modelLabel(profile.model) ?: profile.model.modelLabel()
    val effort = choices?.efforts?.get(profile.effort) ?: profile.effort.ifBlank { "Авто" }.effortLabel()
    val caption = model.ifBlank { engine }.ifBlank { "Авто" }
    val label = listOf(engine, model, effort).filter { it.isNotBlank() }.joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showRole = !state.assistant.running && !state.settingsOpen
            SkillText(if (showRole) Stage.Assistant.label else "Чат", bold = true)
            HbTooltip(label, Modifier.weight(1f)) {
                AuroraText(
                    caption, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = HbTypography.Label.copy(
                        color = authoringInk.FieldMuted, fontSize = Tokens.DetailSize, textAlign = TextAlign.End,
                    ),
                )
            }
            SkillIcon(HbIconGlyph.Close, "Закрыть чат", onClose)
        }
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.Outline))
    }
}
