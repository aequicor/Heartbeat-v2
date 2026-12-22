package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.DraftChat

private const val MessageWidth = 0.82f
private const val InputHint = "Что ещё изменить?"

@Composable
internal fun HypothesisChat(
    draft: Hypothesis,
    chat: DraftChat?,
    dispatchers: SkillDispatchers,
    onChange: (Hypothesis) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRequests: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = chat?.running == true
    val history = rememberLazyListState()
    val events = chat?.events.orEmpty()
    val conversation = draft.conversation
    val showChild = key(draft.id) {
        rememberSubagentViewer {
            val archive = conversation.asReversed().asSequence().flatMap { it.activity }
            (events.asSequence() + archive).mapNotNull { it.subagent }
        }
    }
    val status = draftChatStatus(chat)
    LaunchedEffect(conversation.size, events.size, status) {
        if (conversation.isNotEmpty() || status != null) {
            history.scrollToItem((history.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
    }
    Column(modifier.padding(Layout.ContentInset), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = history,
            verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
        ) {
            if (conversation.isEmpty() && !active && status == null) item {
                SkillText("Обсудите с агентом, что изменить в гипотезе.", size = 14, color = Tokens.FieldMuted)
            }
            itemsIndexed(conversation, key = { index, _ -> "exchange-$index-${conversation.size}" }) { _, exchange ->
                Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
                    UserMessage(exchange.instruction)
                    SubagentBlock(exchange.activity.mapNotNull { it.subagent })
                    exchange.activity.filter { it.subagent == null }.forEach { event ->
                        key(event.phase, event.id) { ProgressEvent(event, heading = false) {} }
                    }
                    if (exchange.response.isNotBlank()) {
                        SelectionContainer(Modifier.padding(top = Layout.MessageGap)) {
                            SkillMarkdown(exchange.response)
                        }
                    }
                }
            }
            if (active && draft.draft != null) item { UserMessage(chat.instruction) }
            if (active || chat?.error != null) {
                item { SubagentList(events.mapNotNull { it.subagent }, showChild) }
                items(events.filter { it.subagent == null }, key = { it.id }) { event ->
                    ProgressEvent(event, heading = false) {}
                }
            }
            if (status != null) item {
                ChatStatus(status, active, !chat?.requests.isNullOrEmpty(), onRequests)
            }
        }
        ChatComposer(draft, active, dispatchers, onChange, onSend, onStop)
    }
}

@Composable
private fun UserMessage(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        SelectionContainer(
            Modifier.fillMaxWidth(MessageWidth).background(Tokens.ControlSurface, RoundedCornerShape(Layout.PaneGap))
                .padding(Layout.ContentInset),
        ) { SkillMarkdown(text) }
    }
}

@Composable
private fun ChatComposer(
    draft: Hypothesis,
    active: Boolean,
    dispatchers: SkillDispatchers,
    onChange: (Hypothesis) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    var preview by remember { mutableStateOf<String?>(null) }
    var picture by remember { mutableStateOf<String?>(null) }
    val files = rememberAttachmentEditor(
        dispatchers, draft.id, allowDeferred = true,
        onAdd = { file -> onChange(draft.copy(fileAttachments = draft.fileAttachments + file)) },
        onUpdate = { file ->
            onChange(draft.copy(fileAttachments = draft.fileAttachments.map {
                if (it.id == file.id) file else it
            }))
        },
    )
    val store = LocalSkillAttachmentFiles.current
    val text = if (active) "" else draft.draft.orEmpty()
    val hasAttachments = draft.attachments.isNotEmpty() || draft.images.isNotEmpty() ||
        draft.fileAttachments.isNotEmpty()
    val canSend = !active && !files.reading && (text.isNotBlank() || hasAttachments)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val transfer = if (active) Modifier else rememberAttachmentTransfer(files)
    val outline = if (focused) Tokens.InputsFocus else Tokens.InputsBorder
    Column(
        Modifier.fillMaxWidth().border(Layout.Stroke, outline, RoundedCornerShape(Layout.PaneGap))
            .then(transfer).padding(Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (!active) {
            AttachmentStatus(files)
            AttachmentChips(draft.attachments, { preview = it }) { name ->
                onChange(draft.copy(attachments = draft.attachments - name))
            }
            AttachmentChips(draft.images, { picture = it }) { name ->
                onChange(draft.copy(images = draft.images - name))
            }
            FileAttachmentChips(
                draft.fileAttachments, store, dispatchers,
                onEdit = { files.edit(it) },
                onRemove = { file ->
                    onChange(draft.copy(fileAttachments = draft.fileAttachments.filterNot { it.id == file.id }))
                },
            )
        }
        ChatTextField(text, active, canSend, source, onText = { onChange(draft.copy(draft = it)) }, onSend)
        ChatActions(active, canSend, text.isNotBlank(), files, { preview = text }, onSend, onStop)
    }
    AttachmentDialog(files, dispatchers)
    val visiblePreview = preview
    if (visiblePreview != null) MarkdownPreview(visiblePreview) { preview = null }
    val visiblePicture = picture
    if (visiblePicture != null) SkillImageDialog(visiblePicture, dispatchers, "Вложение чата") { picture = null }
}

@Composable
private fun ChatTextField(
    text: String,
    active: Boolean,
    canSend: Boolean,
    source: MutableInteractionSource,
    onText: (String) -> Unit,
    onSend: () -> Unit,
) {
    BasicTextField(
        value = text,
        onValueChange = onText,
        enabled = !active, interactionSource = source, maxLines = 6,
        textStyle = HbTypography.Body.copy(color = Tokens.InputsInk, fontSize = Tokens.BodySize),
        modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.InputsCountHeight)
            .padding(Layout.SmallGap).skillFocus().semantics { contentDescription = InputHint }
            .onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && !event.isShiftPressed) {
                    if (canSend && event.type == KeyEventType.KeyDown) onSend()
                    true
                } else false
            },
        decorationBox = { field ->
            Box {
                if (text.isEmpty()) SkillText(if (active) "Ждём ответа…" else InputHint, color = Tokens.FieldMuted)
                field()
            }
        },
    )
}

@Composable
private fun ChatActions(
    active: Boolean,
    canSend: Boolean,
    hasText: Boolean,
    files: AttachmentInput.Editor,
    onPreview: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!active) {
            HbTooltip("Прикрепить файл или вставить из буфера обмена") {
                Box(
                    Modifier.size(Tokens.IconTarget).clip(CircleShape).skillFocus()
                        .semantics { contentDescription = "Прикрепить файл" }
                        .clickable(enabled = !files.reading, role = Role.Button, onClick = files::select),
                    contentAlignment = Alignment.Center,
                ) { AttachmentGlyph(Tokens.Ink) }
            }
            if (hasText) SkillIcon(HbIconGlyph.Eye, "Предпросмотр") { onPreview() }
        }
        Box(Modifier.weight(1f))
        val action = if (active) "Остановить ответ" else "Отправить сообщение"
        HbTooltip(action) {
            Box(
                Modifier.size(Tokens.HeaderActionWidth).clip(CircleShape)
                    .background(if (canSend || active) Tokens.Ink else Tokens.DisabledAction)
                    .skillFocus().semantics { contentDescription = action }
                    .clickable(
                        enabled = active || canSend, role = Role.Button, onClick = if (active) onStop else onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                HbIcon(if (active) HbIconGlyph.Stop else HbIconGlyph.ArrowUp,
                    tint = Tokens.OnAction, size = Layout.Glyph)
            }
        }
    }
}

@Composable
private fun ChatStatus(status: String, active: Boolean, hasRequests: Boolean, onRequests: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        if (active) WorkingRobot()
        SkillText(status, Modifier.weight(1f), size = 13,
            color = if (active) Tokens.HeaderMuted else Colors.Warning)
        if (hasRequests) SkillButton("Ответить", onRequests, primary = true)
    }
}

private fun draftChatStatus(chat: DraftChat?): String? = when {
    !chat?.requests.isNullOrEmpty() -> "Агент ждёт ответа"
    chat?.running == true -> "Агент работает…"
    else -> chat?.error
}
