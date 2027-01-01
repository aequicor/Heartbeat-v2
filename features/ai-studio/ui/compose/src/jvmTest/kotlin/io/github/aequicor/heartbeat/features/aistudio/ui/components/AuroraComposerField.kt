@file:JvmName("LegacyAuroraComposerFieldKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.prompt_reference_link
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AuroraComposerField(
    field: TextFieldValue,
    onEdit: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    touch: Boolean,
    canSend: Boolean,
    maxTextHeight: Dp,
    focused: Boolean,
    referenceDraftId: String,
    referenceProjectId: String?,
    references: PromptReferences?,
    onAction: (AiStudioAction) -> Unit,
    onLineBreak: () -> Unit,
    onCancelEdit: (() -> Unit)? = null,
    showPlaceholder: Boolean = true,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    quoteDisplay: AuroraQuoteVisualTransformation? = null,
    quoteCaretPosition: Int? = null,
    onQuoteTextPress: (() -> Unit)? = null,
    onQuoteHorizontalMove: (Key) -> Boolean = { false },
    onQuoteVerticalMove: (TextLayoutResult, Int, Boolean) -> Boolean = { _, _, _ -> false },
    onQuoteCaret: suspend (Rect) -> Unit = {},
    onQuoteLayout: (TextLayoutResult) -> Unit = {},
) {
    val workspaceInk = AuroraColors.current
    val style = auroraMessageStyle()
    val focusManager = LocalFocusManager.current
    val onActionLatest by rememberUpdatedState(onAction)
    val onQuoteTextPressLatest by rememberUpdatedState(onQuoteTextPress)
    val enterPress = remember(referenceDraftId) { ComposerEnterPress() }
    var dismissed by remember(referenceDraftId, field.text) { mutableStateOf<PromptReferenceQuery?>(null) }
    val query = field.promptReferenceQuery()?.takeIf { focused && !readOnly && it != dismissed }
    val results = references?.takeIf {
        query != null && it.draftId == referenceDraftId && it.projectId == referenceProjectId && it.query == query.query
            && it.snippetsAndSkills == query.snippetsAndSkills
    }
    val choices = results?.entries.orEmpty()
    var highlightedEntry by remember(query) { mutableStateOf<PromptReferences.Entry?>(null) }
    val highlighted = highlightedEntry?.takeIf { it in choices } ?: choices.firstOrNull()
    val search = query?.let {
        AiStudioAction.SearchPromptReferences(referenceDraftId, referenceProjectId, it.query, it.snippetsAndSkills)
    }
    var requestedQuery by remember(referenceDraftId, referenceProjectId) {
        mutableStateOf<AiStudioAction.SearchPromptReferences?>(null)
    }
    LaunchedEffect(referenceDraftId, referenceProjectId, search) {
        if (requestedQuery != search) {
            requestedQuery = search
            onActionLatest(search ?: AiStudioAction.SearchPromptReferences(referenceDraftId, referenceProjectId, null))
        }
    }
    DisposableEffect(referenceDraftId, referenceProjectId) {
        onDispose {
            if (requestedQuery != null) {
                onActionLatest(AiStudioAction.SearchPromptReferences(referenceDraftId, referenceProjectId, null))
            }
        }
    }
    val chipStyle = promptLinkSpanStyle()
    val transformation = quoteDisplay?.links ?: remember(field.text, chipStyle) {
        PromptLinkTransformation(field.text, chipStyle)
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var viewportHeight by remember { mutableStateOf(0) }
    var lastScroll by remember(referenceDraftId) { mutableFloatStateOf(0f) }
    val displayedText = quoteDisplay?.rendered?.text ?: transformation.displayText
    fun currentTextLayout() = textLayout?.takeIf { it.layoutInput.text.text == displayedText }
    val caretOffset = quoteDisplay?.displayOffset(field.selection.end) ?: transformation.displayOffset(field.selection.end)
    val layout = currentTextLayout()
    val caret = layout?.getCursorRect(quoteCaretPosition ?: caretOffset)
    val scroll = if (caret == null) lastScroll else layout.scrollForCaret(caret, viewportHeight, lastScroll)
    SideEffect { if (scroll != lastScroll) lastScroll = scroll }
    LaunchedEffect(caret, focused) {
        if (caret != null && focused && quoteDisplay != null) onQuoteCaret(caret)
    }
    fun select(reference: PromptReferences.Entry) {
        val selected = query ?: return
        val snapshotId = reference.snapshotId
        if (snapshotId == null) {
            onEdit(selected.replace(field, reference))
        } else {
            onAction(AiStudioAction.AttachCatalogFile(referenceDraftId, snapshotId))
            onEdit(field.copy(
                text = field.text.removeRange(selected.start, selected.end),
                selection = TextRange(selected.start),
            ))
        }
    }
    val textPress = if (onQuoteTextPress != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                onQuoteTextPressLatest?.invoke()
            }
        }
    } else Modifier
    AuroraEditor(
        value = field,
        onValueChange = onEdit,
        readOnly = readOnly,
        modifier = modifier.then(
            if (quoteDisplay == null) Modifier.heightIn(max = if (touch) AuroraLayout.ComposerMaxText else maxTextHeight)
            else Modifier,
        )
            .then(textPress)
            .padding(vertical = composerFieldVerticalPadding(touch))
            .semantics { contentDescription = "Сообщение" }
            .onFocusChanged { if (!it.isFocused) enterPress.clear() }
            .onPreviewKeyEvent { event ->
                val repeatedEnter = enterPress.isRepeat(event)
                if (event.type != KeyEventType.KeyDown || field.composition != null) return@onPreviewKeyEvent false
                val plain = !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
                val enter = event.isComposerEnter
                if (plain && repeatedEnter) return@onPreviewKeyEvent true
                if (enter && !event.isAltPressed && !event.isMetaPressed &&
                    (event.isCtrlPressed || event.isShiftPressed)
                ) {
                    if (!readOnly) onLineBreak()
                    return@onPreviewKeyEvent true
                }
                if (query != null && plain) {
                    if (event.key == Key.Escape) {
                        dismissed = query
                        return@onPreviewKeyEvent true
                    }
                    if (choices.isNotEmpty()) {
                        val step = when (event.key) {
                            Key.DirectionUp -> -1
                            Key.DirectionDown -> 1
                            else -> 0
                        }
                        if (step != 0) {
                            val index = choices.indexOfFirst { it == highlighted }
                            highlightedEntry = choices[(index + step).mod(choices.size)]
                            return@onPreviewKeyEvent true
                        }
                        if (enter) {
                            select(highlighted ?: choices.first())
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                if (plain && event.key == Key.Escape && onCancelEdit != null) {
                    onCancelEdit()
                    return@onPreviewKeyEvent true
                }
                if (layout != null) {
                    field.composerWordEdit(event, quoteDisplay ?: transformation, layout, readOnly)?.let { next ->
                        onEdit(next)
                        return@onPreviewKeyEvent true
                    }
                }
                if (plain && quoteCaretPosition == null && field.selection.collapsed &&
                    ((event.key == Key.DirectionDown && field.selection.end == field.text.length) ||
                        (event.key == Key.DirectionUp && field.selection.end == 0))
                ) {
                    return@onPreviewKeyEvent true
                }
                if (quoteDisplay != null && layout != null &&
                    !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
                ) {
                    val step = when (event.key) {
                        Key.DirectionUp -> -1
                        Key.DirectionDown -> 1
                        else -> 0
                    }
                    if (step != 0 && onQuoteVerticalMove(layout, step, event.isShiftPressed)) {
                        return@onPreviewKeyEvent true
                    }
                }
                if (plain && !readOnly) {
                    if (onQuoteHorizontalMove(event.key)) return@onPreviewKeyEvent true
                    transformation.editAtBoundary(field, event.key)?.let {
                        onEdit(it)
                        return@onPreviewKeyEvent true
                    }
                }
                if (enter && plain) {
                    if (canSend && !readOnly) onSend()
                    return@onPreviewKeyEvent true
                }
                if (!touch && event.key == Key.Tab) {
                    // The multiline editor otherwise treats Tab as text input.
                    focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                    return@onPreviewKeyEvent true
                }
                false
            },
        textStyle = style,
        cursorBrush = SolidColor(if (quoteCaretPosition != null) Color.Transparent else workspaceInk.Primary),
        visualTransformation = quoteDisplay ?: transformation,
        onTextLayout = {
            textLayout = it
            if (quoteDisplay != null && it.layoutInput.text.text == displayedText) onQuoteLayout(it)
        },
        decorationBox = { content ->
            val linkRanges = quoteDisplay?.let { transformation.displayLinks.map(it::displayRange) } ?: transformation.displayLinks
            val decoration = if (linkRanges.isNotEmpty()) {
                Modifier.promptLinkDecoration(
                    layoutProvider = ::currentTextLayout,
                    links = linkRanges,
                    icon = painterResource(Res.drawable.prompt_reference_link),
                    scrollProvider = { latest -> latest.scrollForCaret(latest.getCursorRect(caretOffset), viewportHeight, lastScroll) },
                )
            } else Modifier
            Box(Modifier.onSizeChanged { viewportHeight = it.height }) {
                Box(decoration) {
                    if (field.text.isEmpty() && showPlaceholder) {
                        KitText(
                            if (touch) "Сообщение…" else "Сообщение",
                            style = style.copy(color =
                                if (touch) workspaceInk.MessageMuted else workspaceInk.ComposerPlaceholder),
                        )
                    }
                    content()
                }
                if (query != null && caret != null && results != null) {
                    AuroraPromptReferencePopup(
                        caret.translate(0f, -scroll), choices, highlighted, { highlightedEntry = it }, ::select,
                        onDismiss = { dismissed = query },
                    )
                }
            }
        },
    )
}

private fun TextLayoutResult.scrollForCaret(caret: Rect, viewportHeight: Int, previousScroll: Float): Float {
    if (viewportHeight == 0) return previousScroll
    val offset = when {
        caret.bottom > previousScroll + viewportHeight -> caret.bottom - viewportHeight
        caret.top < previousScroll -> caret.top
        else -> previousScroll
    }
    return offset.coerceIn(0f, (size.height - viewportHeight).coerceAtLeast(0).toFloat())
}
