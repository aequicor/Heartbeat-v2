@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Activity
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDocument
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.SessionBootstrapState
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_attachment_error
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_creation_failed
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_project_unavailable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuroraLowerControls(
    state: AiStudioScreenState,
    draft: StateFlow<Draft>,
    list: LazyListState,
    showTail: Boolean,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    maxPanelHeight: Dp,
    maxReferenceHeight: Dp,
    modifier: Modifier = Modifier,
    inlineRequestStop: Boolean = true,
    onPanelHeight: (Int) -> Unit = {},
    onTail: () -> Unit = { list.requestScrollToItem(0) },
) {
    val chat = state.chat ?: return
    if (chat.mockSubagent) {
        AuroraReadOnlyComposer(touch, modifier)
        return
    }
    val chatId = chat.id
    val snapshot by draft.collectAsState()
    val references = snapshot.takeIf { it.chatId == chatId }?.references
    val text = snapshot.takeIf { it.chatId == chatId }?.text.orEmpty()
    var field by remember(chatId, draft) {
        mutableStateOf(TextFieldValue(text, TextRange(
            snapshot.selectionStart.coerceIn(0, text.length), snapshot.selectionEnd.coerceIn(0, text.length),
        )))
    }
    var appliedDraft by remember(chatId, draft) { mutableStateOf(snapshot) }
    if (snapshot != appliedDraft) {
        val editingChanged = snapshot.editingMessageId != appliedDraft.editingMessageId ||
            snapshot.replacesFailedMessage != appliedDraft.replacesFailedMessage
        appliedDraft = snapshot
        if (snapshot.chatId == chatId && snapshot.references?.hasQuotes != true &&
            (editingChanged || snapshot.text != field.text)
        ) {
            field = TextFieldValue(snapshot.text, TextRange(
                snapshot.selectionStart.coerceIn(0, snapshot.text.length),
                snapshot.selectionEnd.coerceIn(0, snapshot.text.length),
            ))
        }
    }
    val markdownState = remember(chatId, snapshot.editingMessageId) {
        TextFieldState(text).also { field ->
            field.edit {
                selection = TextRange(
                    snapshot.selectionStart.coerceIn(0, text.length),
                    snapshot.selectionEnd.coerceIn(0, text.length),
                )
            }
        }
    }
    val currentOnAction by rememberUpdatedState(onAction)
    var appliedMarkdown by remember(chatId, snapshot.editingMessageId) { mutableStateOf(snapshot) }
    SideEffect {
        if (snapshot == appliedMarkdown) return@SideEffect
        val editingChanged = snapshot.editingMessageId != appliedMarkdown.editingMessageId ||
            snapshot.replacesFailedMessage != appliedMarkdown.replacesFailedMessage
        appliedMarkdown = snapshot
        val sameDraft = snapshot.chatId == chatId && snapshot.references?.hasQuotes != true
        if (sameDraft && (editingChanged || snapshot.text != markdownState.text.toString())) {
            markdownState.edit {
                replace(0, length, snapshot.text)
                selection = TextRange(
                    snapshot.selectionStart.coerceIn(0, snapshot.text.length),
                    snapshot.selectionEnd.coerceIn(0, snapshot.text.length),
                )
            }
        }
    }
    LaunchedEffect(markdownState, chatId) {
        snapshotFlow { markdownState.text.toString() to markdownState.selection }
            .distinctUntilChanged()
            .collect { (valueText, selection) ->
                val current = draft.value
                if (current.chatId != chatId || current.references?.hasQuotes == true) return@collect
                if (valueText != current.text) currentOnAction(AiStudioAction.EditDraft(chatId, valueText))
                if (selection.start != current.selectionStart || selection.end != current.selectionEnd) {
                    currentOnAction(AiStudioAction.SelectDraftText(chatId, selection.start, selection.end))
                }
            }
    }
    LaunchedEffect(markdownState, chatId) {
        snapshotFlow { markdownState.text.toString() }
            .distinctUntilChanged()
            .collectLatest { valueText ->
                val current = draft.value
                if (current.chatId != chatId || current.references?.hasQuotes == true) return@collectLatest
                delay(160)
                currentOnAction(AiStudioAction.PreviewDraft(chatId, valueText))
            }
    }
    val draftPreview = snapshot.takeIf { it.chatId == chatId }
    val submitting = chatId in state.submittingDrafts
    val editing by rememberUpdatedState(state.request == null)
    val measuredPanel = Modifier.onSizeChanged { onPanelHeight(it.height) }
    val layout = if (touch) modifier.widthIn(max = AuroraLayout.Composer) else modifier
    if (state.pendingEditMessageId != null) {
        HbDialog(
            title = "Отменить текущие изменения?",
            onDismissRequest = { onAction(AiStudioAction.DismissEditSwitch) },
            actions = {
                HbButton("Остаться", { onAction(AiStudioAction.DismissEditSwitch) }, variant = HbButtonVariant.Ghost)
                HbButton("Отменить изменения", { onAction(AiStudioAction.ConfirmEditSwitch) })
            },
        ) {
            AuroraText("Несохранённые изменения текущего сообщения будут удалены.")
        }
    }
    Column(
        layout.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.ControlGap),
    ) {
        state.conflictedEditText?.let { text ->
            val clipboard = LocalClipboardManager.current
            Column {
                AuroraHeaderStorageError("Исходное сообщение изменилось или недоступно. Черновик редактирования сохранён.")
                Row {
                    HbButton("Скопировать текст", { clipboard.setText(AnnotatedString(text)) }, variant = HbButtonVariant.Ghost)
                    HbButton("Отменить редактирование", { onAction(AiStudioAction.DiscardConflictedEdit) }, variant = HbButtonVariant.Ghost)
                }
            }
        }
        AnimatedVisibility(
            visible = showTail,
            enter = if (HbTheme.motion == HbMotionPreference.Reduced) EnterTransition.None else fadeIn(tween(HbMotions.Default.smallStateChangeMs)),
            exit = if (HbTheme.motion == HbMotionPreference.Reduced) ExitTransition.None else fadeOut(tween(HbMotions.Default.smallStateChangeMs)),
        ) {
            AuroraTailControl(list, touch, onJump = onTail)
        }
        if (state.referenceUnavailable) {
            AuroraHeaderStorageError(if (snapshot.replacesFailedMessage) "Исходное сообщение недоступно" else "Исходная версия недоступна")
        }
        val request = state.request
        if (request != null) {
            AuroraRequestPanel(
                request, touch, onAction, measuredPanel.heightIn(max = maxPanelHeight), inlineStop = inlineRequestStop,
            )
        } else {
            AuroraComposer(
                currentField = { field },
                messageReferences = references,
                replacesFailedMessage = snapshot.replacesFailedMessage,
                editingMessageId = snapshot.editingMessageId.takeIf { snapshot.replacesFailedMessage },
                selectionStart = snapshot.selectionStart,
                selectionEnd = snapshot.selectionEnd,
                editingMessage = snapshot.editingMessageId?.let { id -> state.messages.firstOrNull { it.id == id } },
                onOpenEditingMessage = {
                    val id = snapshot.editingMessageId
                    if (id != null && snapshot.replacesFailedMessage) onAction(AiStudioAction.JumpToEditedMessage(chatId, id))
                    else {
                        val index = state.messages.indexOfFirst { it.id == id }
                        if (index >= 0) list.requestScrollToItem(index + if (state.live == null) 0 else 1)
                    }
                },
                maxReferenceHeight = maxReferenceHeight,
                markdownState = markdownState,
                preview = draftPreview?.preview,
                previewText = draftPreview?.previewText,
                submitting = submitting,
                onEdit = {
                    val current = draft.value
                    if (current.chatId == chatId) {
                        // Echo edits before the next IME event, even if its draft snapshot has not been collected yet.
                        if (editing || it.text != current.text) field = it
                        if (it.composition == null) {
                            if (it.text != current.text) onAction(AiStudioAction.EditDraft(chatId, it.text))
                            if (it.selection.start != current.selectionStart || it.selection.end != current.selectionEnd) {
                                onAction(AiStudioAction.SelectDraftText(chatId, it.selection.start, it.selection.end))
                            }
                        }
                    }
                },
                onRestoreCaret = { offset ->
                    val current = draft.value
                    if (current.chatId == chatId) {
                        field = TextFieldValue(current.text, TextRange(offset.coerceIn(0, current.text.length)))
                        onAction(AiStudioAction.SelectDraftText(chatId, field.selection.start, field.selection.end))
                    }
                },
                activity = state.activity,
                sendBlocked = state.isPromptBlockedBySecurityMode(chat) || chatId in state.pendingAttachments,
                files = state.attachments,
                touch = touch,
                attachmentDraftId = chatId.takeIf { state.allowsFileImport && !submitting },
                importingAttachment = chatId in state.importingAttachmentsFor,
                attachmentError = state.attachmentErrorFor == chatId,
                attachmentErrorMessage = state.attachmentErrorMessage,
                referenceDraftId = chatId,
                referenceProjectId = chat.projectId,
                references = state.promptReferences,
                attach = {
                    if (state.allowsFileImport) {
                        AuroraAttachmentPickerButton(
                            chatId, chatId in state.importingAttachmentsFor, touch, onAction,
                            enabled = !submitting && chatId !in state.pendingAttachments,
                        )
                    } else {
                        AuroraAttachMenu(state.fileChoices, state.attachments, touch, onAction)
                    }
                },
                maxTextHeight = (maxPanelHeight / 2).coerceAtLeast(AuroraLayout.DesktopTarget),
                onAction = onAction,
                modifier = measuredPanel,
            )
        }
    }
}

@Composable
internal fun AuroraReadOnlyComposer(touch: Boolean, modifier: Modifier = Modifier) {
    val surface = if (touch) {
        Modifier.background(AuroraColors.Pearl, RoundedCornerShape(AuroraLayout.ComposerRadius))
    } else Modifier.auroraComposerSurface()
    BasicTextField(
        value = "",
        onValueChange = {},
        enabled = false,
        modifier = modifier.fillMaxWidth().then(surface)
            .padding(horizontal = AuroraLayout.ContentInset, vertical = AuroraLayout.Space),
        decorationBox = { innerTextField ->
            Box {
                AuroraText("Сообщение · только чтение", color = AuroraColors.Muted)
                innerTextField()
            }
        },
    )
}

@Composable
internal fun AuroraTailControl(
    list: LazyListState, touch: Boolean, modifier: Modifier = Modifier,
    onJump: () -> Unit = { list.requestScrollToItem(0) },
) {
    AuroraControl(onJump,
        label = "К новым сообщениям", touch = touch, modifier = modifier) {
        HbIcon(HbIconGlyph.ChevronDown, tint = AuroraColors.Muted, size = AuroraLayout.Glyph)
    }
}

@Composable
internal fun AuroraBootstrapComposer(
    state: AiStudioScreenState,
    bootstrap: SessionBootstrapState,
    chat: Chat,
    touch: Boolean,
    maxTextHeight: Dp,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var field by remember(bootstrap.id, bootstrap.project) { mutableStateOf(TextFieldValue(bootstrap.text)) }
    val submitting = bootstrap.operation == SessionBootstrapState.Operation.CreatingSession
    val error = when (bootstrap.error) {
        SessionBootstrapState.Error.ProjectUnavailable -> Res.string.session_project_unavailable
        SessionBootstrapState.Error.StorageFailure -> if (bootstrap.pendingProject == null) {
            Res.string.session_creation_failed
        } else null
        else -> null
    }
    Column(
        modifier.widthIn(max = AuroraLayout.Composer).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
    ) {
        error?.let { AuroraHeaderStorageError(stringResource(it)) }
        AuroraComposer(
            { field }, {
                field = it
                onAction(AiStudioAction.EditDraft(bootstrap.id, it.text))
            }, Activity.Idle, bootstrap.attachments, touch, maxTextHeight,
            submitting = submitting,
            onAction = { action ->
                if (action == AiStudioAction.Send) {
                    onAction(AiStudioAction.SubmitSessionBootstrap(
                        bootstrap.project, field.text, chat.scenario, chat.access, chat.effort,
                    ))
                } else {
                    onAction(action)
                }
            },
            sendBlocked = bootstrap.id in state.pendingAttachments ||
                state.isChangingAgentSetting(bootstrap.id) ||
                bootstrap.operation != null || bootstrap.picker.confirmed == null || bootstrap.picker.step != null ||
                bootstrap.picker.securityModeBusy || bootstrap.picker.securityModeError != null || bootstrap.picker.securityMode?.requiresUserChoice == true,
            attachmentDraftId = bootstrap.id.takeIf { state.allowsFileImport && bootstrap.operation == null },
            importingAttachment = bootstrap.id in state.importingAttachmentsFor,
            attachmentError = state.attachmentErrorFor == bootstrap.id,
            attachmentErrorMessage = state.attachmentErrorMessage,
            referenceDraftId = bootstrap.id,
            referenceProjectId = (bootstrap.project as? SessionBootstrapState.Project.Existing)?.id,
            references = state.promptReferences,
            attach = {
                if (state.allowsFileImport) {
                    AuroraAttachmentPickerButton(
                        bootstrap.id, bootstrap.id in state.importingAttachmentsFor, touch, onAction,
                        enabled = bootstrap.operation == null && bootstrap.id !in state.pendingAttachments,
                    )
                }
            },
        )
    }
}

@Composable
private fun AuroraComposer(
    currentField: () -> TextFieldValue,
    onEdit: (TextFieldValue) -> Unit,
    activity: Activity,
    files: List<File>,
    touch: Boolean,
    maxTextHeight: Dp,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    sendBlocked: Boolean = false,
    submitting: Boolean = false,
    attachmentDraftId: String?,
    importingAttachment: Boolean = false,
    attachmentError: Boolean = false,
    attachmentErrorMessage: String? = null,
    referenceDraftId: String,
    referenceProjectId: String?,
    references: PromptReferences?,
    messageReferences: AuroraDraftReferences? = null,
    editingMessage: AiStudioScreenState.Message? = null,
    replacesFailedMessage: Boolean = false,
    editingMessageId: String? = null,
    selectionStart: Int = 0,
    selectionEnd: Int = 0,
    onOpenEditingMessage: () -> Unit = {},
    maxReferenceHeight: Dp = maxTextHeight,
    markdownState: TextFieldState? = null,
    preview: ReplyDocument? = null,
    previewText: String? = null,
    onRestoreCaret: (Int) -> Unit = {},
    attach: @Composable () -> Unit,
) {
    val field = markdownState?.let { TextFieldValue(it.text.toString(), it.selection) } ?: currentField()
    val working = activity != Activity.Idle
    val stopping = activity == Activity.Stopping
    val invalidImageName = files.any { it.hasInvalidImageExtension() }
    val sendEnabled = !submitting && !sendBlocked && !importingAttachment && !invalidImageName &&
        (field.text.isNotBlank() || messageReferences?.hasQuotes == true || files.isNotEmpty())
    val visibleField = if (submitting) TextFieldValue() else field
    val onSend = { onAction(AiStudioAction.Send) }
    val interaction = LocalAuroraReferenceInteraction.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(replacesFailedMessage, editingMessageId, submitting) {
        if (replacesFailedMessage && !submitting && messageReferences?.hasQuotes != true) requester.requestFocus()
    }
    val quoteReferences = messageReferences?.takeIf { it.hasQuotes && !submitting }
    val partCount = quoteReferences?.nodes?.size ?: 1
    val request = interaction?.requestedFocus(partCount)
    SideEffect { interaction?.editorParts = partCount }
    LaunchedEffect(referenceDraftId) {
        if (partCount == 1) interaction?.position = AuroraReferenceInteraction.Cursor(0, field.selection.end)
    }
    LaunchedEffect(request, partCount) {
        if (request != null && partCount == 1) {
            onRestoreCaret(request.offset)
            requester.requestFocus()
            interaction.position = request
            interaction.focusHandled()
        }
    }
    val attachmentInput = rememberAttachmentInput(attachmentDraftId, importingAttachment, onAction)
    var editedAttachmentId by remember(referenceDraftId) { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    fun editText(value: TextFieldValue) {
        interaction?.position = AuroraReferenceInteraction.Cursor(0, value.selection.end)
        onEdit(value)
    }
    val richPaste = rememberRichPasteModifier(
        enabled = !submitting,
        currentField = currentField,
        onPaste = { editText(it) },
    )
    val surface = if (touch) {
        Modifier.background(AuroraColors.Pearl, RoundedCornerShape(AuroraLayout.ComposerRadius))
            .padding(horizontal = AuroraLayout.ControlGap, vertical = AuroraLayout.SmallGap)
    } else {
        Modifier.auroraComposerSurface()
            .padding(AuroraLayout.ControlGap)
    }

    Column(
        modifier.fillMaxWidth().then(attachmentInput.dropModifier).then(surface)
            .then(if (messageReferences != null) Modifier.heightIn(max = maxReferenceHeight) else Modifier),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
    ) {
        if (!submitting && (editingMessage != null || replacesFailedMessage)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (replacesFailedMessage) {
                    AuroraControl(
                        onOpenEditingMessage, label = "Перейти к исходному сообщению", touch = touch,
                        background = Color.Transparent, hoverBackground = AuroraColors.ComposerSend.copy(alpha = 0.11f),
                        minimumTarget = 24.dp, horizontalPadding = 8.dp,
                    ) {
                        HbIcon(HbIconGlyph.Pencil, tint = AuroraColors.ComposerSend, size = 16.dp)
                        AuroraText("Редактирование сообщения", Modifier.padding(start = 7.dp), small = true, color = AuroraColors.Primary)
                    }
                    Box(Modifier.weight(1f))
                } else Column(Modifier.weight(1f).clickable(onClickLabel = "Перейти к редактируемому сообщению", onClick = onOpenEditingMessage)) {
                    AuroraText(
                        "Новое сообщение на основе",
                        small = true, color = AuroraColors.Primary,
                    )
                    AuroraText((editingMessage as? AiStudioScreenState.User)?.text?.ifBlank { "Вложение" } ?: "Сообщение", small = true, color = AuroraColors.Muted, lines = 1)
                }
                AuroraControl(
                    { onAction(AiStudioAction.CancelMessageEdit) },
                    label = if (replacesFailedMessage) "Отменить редактирование" else "Закрыть указатель сообщения",
                    touch = touch, background = Color.Transparent,
                    hoverBackground = AuroraColors.ComposerSend.copy(alpha = 0.11f), minimumTarget = 24.dp,
                ) {
                    HbIcon(HbIconGlyph.Close, tint = AuroraColors.Muted, size = 14.dp)
                }
            }
        }
        if (!submitting && files.isNotEmpty()) {
            AuroraDraftAttachments(files, touch, { editedAttachmentId = it.id }, onAction, editableCatalog = replacesFailedMessage)
        }
        if (attachmentError) AuroraHeaderStorageError(
            attachmentErrorMessage ?: stringResource(Res.string.chat_attachment_error),
        )
        AuroraComposerActivity(activity)
        if (!submitting) messageReferences?.reply?.let { reference ->
            AuroraReplyReference(
                reference, onOpen = { interaction?.jump(reference) },
                onRemove = { onAction(AiStudioAction.MessageReference.DeleteReply(referenceDraftId)) },
            )
        }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = if (touch) AuroraLayout.ComposerMinRow else AuroraLayout.DesktopTarget),
            verticalAlignment = if (touch) Alignment.CenterVertically else Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(if (touch) AuroraLayout.SmallGap else AuroraLayout.Space),
        ) {
            attach()
            if (quoteReferences != null) {
                AuroraReferenceEditor(
                    quoteReferences, referenceDraftId, referenceProjectId, touch, maxReferenceHeight,
                    sendEnabled && !working, onSend, onAction, references,
                    modifier = Modifier.weight(1f), fieldModifier = attachmentInput.pasteModifier,
                    editingMessageId = editingMessageId, selectionStart = selectionStart, selectionEnd = selectionEnd,
                )
            } else if (markdownState != null) {
                AuroraMarkdownField(
                    state = markdownState,
                    preview = preview,
                    previewText = previewText,
                    onSend = {
                        onAction(AiStudioAction.EditDraft(referenceDraftId, markdownState.text.toString()))
                        onAction(AiStudioAction.Send)
                    },
                    touch = touch,
                    canSend = sendEnabled && !working,
                    maxTextHeight = maxTextHeight,
                    focused = focused,
                    readOnly = submitting,
                    onCancelEdit = if (replacesFailedMessage) {
                        { onAction(AiStudioAction.CancelMessageEdit) }
                    } else {
                        null
                    },
                    referenceDraftId = referenceDraftId,
                    referenceProjectId = referenceProjectId,
                    references = references,
                    onAction = onAction,
                    modifier = Modifier.weight(1f).focusRequester(requester)
                        .onFocusChanged {
                            focused = it.isFocused
                            if (focused) {
                                interaction?.position = AuroraReferenceInteraction.Cursor(0, field.selection.end)
                            }
                        }
                        .then(attachmentInput.pasteModifier),
                )
            } else AuroraComposerField(
                visibleField,
                ::editText,
                onSend, touch, sendEnabled && !working, maxTextHeight,
                modifier = Modifier.weight(1f).focusRequester(requester)
                    .onFocusChanged {
                        focused = it.isFocused
                        if (focused) interaction?.position = AuroraReferenceInteraction.Cursor(0, field.selection.end)
                    }
                    .then(attachmentInput.pasteModifier)
                    .then(richPaste),
                readOnly = submitting,
                focused = focused,
                referenceDraftId = referenceDraftId,
                referenceProjectId = referenceProjectId,
                references = references,
                onAction = onAction,
                onCancelEdit = if (replacesFailedMessage) ({ onAction(AiStudioAction.CancelMessageEdit) }) else null,
                onLineBreak = { editText(currentField().withLineBreak()) },
            )
            AuroraSendControl(working, if (working) !stopping else sendEnabled, touch, editing = replacesFailedMessage) {
                if (working) onAction(AiStudioAction.CancelTurn) else onSend()
            }
        }
    }
    if (!submitting) files.firstOrNull { it.id == editedAttachmentId }?.let { file ->
        key(referenceDraftId, file.id) {
            AuroraDraftAttachmentEditor(
                file, onDismiss = { editedAttachmentId = null },
                onSave = { name, description, deferred, edit, thumbnail ->
                    onAction(AiStudioAction.UpdateDraftAttachment(referenceDraftId, file.id, name, description, deferred, edit, thumbnail))
                    editedAttachmentId = null
                },
            )
        }
    }
}

@Composable
private fun AuroraComposerActivity(activity: Activity) {
    if (activity != Activity.Stopping) return
    AuroraText(
        "Останавливаем…",
        Modifier.padding(start = AuroraLayout.ContentInset, top = AuroraLayout.SmallGap)
            .semantics { liveRegion = LiveRegionMode.Polite },
        small = true, color = AuroraColors.Muted,
    )
}
