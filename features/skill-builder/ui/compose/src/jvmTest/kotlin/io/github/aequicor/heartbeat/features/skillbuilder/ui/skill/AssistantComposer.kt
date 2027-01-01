package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AssistantComposer(
    state: SkillState,
    dispatchers: SkillDispatchers,
    draft: AssistantDraft,
    editing: Boolean,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val id = state.current?.id ?: return
    val files = rememberAttachmentEditor(
        dispatchers, id,
        onAdd = { draft.files = draft.files + it },
        onUpdate = { file -> draft.files = draft.files.map { if (it.id == file.id) file else it } },
    )
    val active = state.assistant.running
    val canSend = state.assistantAvailable && !editing && !files.reading && files.target == null && draft.hasContent
    fun send() {
        if (!canSend || !draft.hasContent) return
        onAction(Assistant.Send(id, draft.text.trim(), draft.files))
        draft.clear()
    }
    val source = remember { MutableInteractionSource() }
    val focus by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Layout.PaneGap)
    val edge = if (focus) authoringInk.Ink else authoringInk.FieldOutline
    Column(
        Modifier.fillMaxWidth().padding(Layout.ContentInset).border(Layout.Stroke, edge, shape)
            .then(rememberAttachmentTransfer(files)).padding(Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        MessageFiles(draft, files, dispatchers)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            ComposerIcon("Прикрепить файл", HbIconGlyph.Plus, !files.reading, false, files::select)
            MessageInput(draft, source, ::send, Modifier.weight(1f))
            if (active) ComposerIcon("Остановить ответ", HbIconGlyph.Stop, true, true) { onAction(Assistant.Stop) }
            else ComposerIcon("Отправить сообщение", HbIconGlyph.ArrowUp, canSend, true, ::send)
        }
    }
    AttachmentDialog(files, dispatchers)
}

@Composable
private fun MessageFiles(draft: AssistantDraft, files: AttachmentInput.Editor, dispatchers: SkillDispatchers) {
    if (draft.files.isEmpty() && !files.reading && files.error.isEmpty()) return
    Column(Modifier.heightIn(max = Tokens.TaskHeight).verticalScroll(rememberScrollState())) {
        AttachmentStatus(files)
        FileAttachmentChips(
            draft.files, LocalSkillAttachmentFiles.current, dispatchers,
            onEdit = files::edit,
            onRemove = { item -> draft.files = draft.files - item },
        )
    }
}

@Composable
private fun MessageInput(
    draft: AssistantDraft,
    source: MutableInteractionSource,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val focus = remember { FocusRequester() }
    SideEffect(focus) { focus.requestFocus() }
    AuroraEditor(
        value = draft.text,
        onValueChange = { draft.text = it },
        interactionSource = source,
        maxLines = 6,
        textStyle = HbTypography.Body.copy(
            color = authoringInk.Ink, fontSize = Tokens.BodySize, lineHeight = Tokens.BodyLineHeight,
        ),
        modifier = modifier.focusRequester(focus).heightIn(min = Tokens.ComposerButtonHeight)
            .semantics { contentDescription = "Сообщение агенту" }
            .onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && !event.isShiftPressed) {
                    if (event.type == KeyEventType.KeyDown) onSend()
                    true
                } else false
            },
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (draft.text.isEmpty()) SkillText("Сообщение", color = authoringInk.FieldMuted)
                field()
            }
        },
    )
}

@Composable
private fun ComposerIcon(
    label: String,
    icon: HbIconGlyph,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val fill = when {
        !enabled && primary -> authoringInk.DisabledAction
        primary && hover -> authoringInk.ActionHover
        primary -> authoringInk.Ink
        enabled && hover -> authoringInk.SelectionSurface
        else -> authoringInk.ControlSurface
    }
    HbTooltip(label) {
        Box(
            Modifier.size(Tokens.HeaderActionWidth).clip(CircleShape).background(fill)
                .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.FieldMuted,
                    CircleShape) else Modifier)
                .semantics { contentDescription = label }
                .clickable(source, null, enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(icon, tint = if (primary) authoringInk.OnAction else authoringInk.Ink, size = Layout.Glyph)
        }
    }
}
