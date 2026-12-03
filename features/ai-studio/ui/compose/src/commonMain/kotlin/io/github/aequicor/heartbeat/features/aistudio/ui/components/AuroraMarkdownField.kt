package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.prompt_reference_link
import org.jetbrains.compose.resources.painterResource

@OptIn(ExperimentalFoundationApi::class)
@Suppress(
    "CyclomaticComplexMethod",
    "LongMethod",
    "ComplexCondition",
    "ComposableParametersOrdering",
    "NoNullableLambdaWithDefaultNull",
    "ObjectLiteralToLambda",
    "UnnecessaryLaunchedEffect",
)
@Composable
internal fun AuroraMarkdownField(
    state: TextFieldState,
    onSend: () -> Unit,
    touch: Boolean,
    canSend: Boolean,
    maxTextHeight: Dp,
    focused: Boolean,
    referenceDraftId: String,
    referenceProjectId: String?,
    references: PromptReferences?,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    onCancelEdit: (() -> Unit)? = null,
) {
    val style = auroraMessageStyle()
    val focusManager = LocalFocusManager.current
    val onActionLatest by rememberUpdatedState(onAction)
    val value = TextFieldValue(state.text.toString(), state.selection)
    var dismissed by remember(referenceDraftId, value.text) { mutableStateOf<PromptReferenceQuery?>(null) }
    val query = value.promptReferenceQuery()?.takeIf { focused && !readOnly && it != dismissed }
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
    val codeFont = auroraCodeFontFamily()
    val headingStyle = remember(style.fontSize, touch) {
        { level: Int ->
            val (size, _) = auroraHeadingSize(level, style.fontSize.value, touch)
            SpanStyle(fontSize = size.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    val decorations = remember(value.text, headingStyle, codeFont) {
        parseReplyMarkdown(value.text).markdownDecorations(value.text, headingStyle, codeFont)
    }
    val transformation = remember(value.text, decorations) {
        MarkdownOutputTransformation(decorations, value.text)
    }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val displayedText = transformation.displayText(value.selection.end)
    val displayLinks = transformation.displayLinks(value.selection.end)
    val linkIcon = painterResource(Res.drawable.prompt_reference_link)
    val caret = if (query == null) {
        null
    } else {
        textLayout
            ?.takeIf { layout -> layout.layoutInput.text.text == displayedText }
            ?.let { layout ->
                val offset = transformation.displayOffset(value.selection.end, value.selection.end)
                    .coerceIn(0, displayedText.length)
                layout.getCursorRect(offset)
            }
    }
    val scrollState = rememberScrollState()
    val richPaste = rememberRichPasteModifier(
        enabled = !readOnly,
        currentField = { TextFieldValue(state.text.toString(), state.selection) },
        onPaste = { pasted -> state.edit { replace(0, length, pasted.text); selection = pasted.selection } },
    )
    fun editLineBreak() {
        state.edit {
            val start = selection.min
            replace(start, selection.max, "\n")
            selection = TextRange(start + 1)
        }
    }
    fun select(reference: PromptReferences.Entry) {
        val selected = query ?: return
        val snapshotId = reference.snapshotId
        if (snapshotId == null) {
            val replaced = selected.replace(value, reference)
            state.edit {
                replace(0, length, replaced.text)
                selection = replaced.selection
            }
        } else {
            onAction(AiStudioAction.AttachCatalogFile(referenceDraftId, snapshotId))
            state.edit {
                replace(selected.start, selected.end, "")
                selection = TextRange(selected.start)
            }
        }
    }
    val decorator = object : TextFieldDecorator {
        @Composable
        override fun Decoration(innerTextField: @Composable () -> Unit) {
            Box(Modifier.fillMaxWidth()) {
                if (value.text.isEmpty()) {
                    BasicText(
                        if (touch) "Сообщение…" else "Сообщение",
                        style = style.copy(
                            color = if (touch) AuroraColors.MessageMuted else AuroraColors.ComposerPlaceholder,
                        ),
                    )
                }
                Box(
                    if (displayLinks.isEmpty()) {
                        Modifier
                    } else {
                        Modifier.promptLinkDecoration(
                            layoutProvider = { textLayout?.takeIf { it.layoutInput.text.text == displayedText } },
                            links = displayLinks,
                            icon = linkIcon,
                            scrollProvider = { scrollState.value.toFloat() },
                        )
                    },
                ) {
                    innerTextField()
                }
                if (query != null && caret != null && results != null) {
                    AuroraPromptReferencePopup(
                        caret.translate(0f, -scrollState.value.toFloat()), choices, highlighted,
                        { highlightedEntry = it }, ::select,
                        onDismiss = { dismissed = query },
                    )
                }
            }
        }
    }
    BasicTextField(
        state = state,
        modifier = modifier
            .then(richPaste)
            .heightIn(max = maxTextHeight)
            .padding(vertical = composerFieldVerticalPadding(touch))
            .semantics { contentDescription = "Сообщение" }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val plain = !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
                val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (enter && !event.isAltPressed && !event.isMetaPressed &&
                    (event.isCtrlPressed || event.isShiftPressed)
                ) {
                    if (!readOnly) editLineBreak()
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
                if (plain && value.selection.collapsed &&
                    ((event.key == Key.DirectionDown && value.selection.end == value.text.length) ||
                        (event.key == Key.DirectionUp && value.selection.end == 0))
                ) {
                    return@onPreviewKeyEvent true
                }
                if (plain && !readOnly && value.selection.collapsed) {
                    val caret = value.selection.end
                    val chip = when (event.key) {
                        Key.DirectionRight, Key.Delete -> transformation.linkStartingAt(caret)
                        Key.DirectionLeft, Key.Backspace -> transformation.linkEndingAt(caret)
                        else -> null
                    }
                    if (chip != null) {
                        state.edit {
                            when (event.key) {
                                Key.DirectionLeft -> selection = TextRange(chip.first)
                                Key.DirectionRight -> selection = TextRange(chip.last + 1)
                                else -> {
                                    replace(chip.first, chip.last + 1, "")
                                    selection = TextRange(chip.first)
                                }
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                }
                if (enter && plain) {
                    if (canSend && !readOnly) onSend()
                    return@onPreviewKeyEvent true
                }
                if (!touch && event.key == Key.Tab) {
                    focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                    return@onPreviewKeyEvent true
                }
                false
            },
        readOnly = readOnly,
        textStyle = style,
        cursorBrush = SolidColor(AuroraColors.Primary),
        outputTransformation = transformation,
        decorator = decorator,
        scrollState = scrollState,
        onTextLayout = { layout -> textLayout = layout() },
    )
}
