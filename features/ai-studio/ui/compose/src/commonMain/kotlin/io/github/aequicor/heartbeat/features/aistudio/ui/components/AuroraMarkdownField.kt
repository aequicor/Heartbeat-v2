package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.PromptReferences
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.prompt_reference_link
import org.jetbrains.compose.resources.painterResource

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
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
    val messageStyle = auroraMessageStyle()
    // Proportional leading keeps the line grid stable when code and its label use other fonts.
    val style = messageStyle.copy(
        lineHeightStyle = messageStyle.lineHeightStyle?.copy(alignment = LineHeightStyle.Alignment.Proportional),
    )
    val focusManager = LocalFocusManager.current
    val onActionLatest by rememberUpdatedState(onAction)
    val enterPress = remember(state) { ComposerEnterPress() }
    val value = TextFieldValue(state.text.toString(), state.selection, state.composition)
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
    val codeStyle = HbTypography.Code.copy(color = AuroraColors.MessageInk)
    val codeHeaderStyle = auroraTimestampStyle()
    val chipStyle = promptLinkSpanStyle()
    val ink = LocalAuroraRichInk.current
    val codeMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val codeGeometry = remember(style, codeHeaderStyle, codeMeasurer, density) {
        // BaselineShift is measured in ascents. Reserve the header on the existing line
        // so both the source marker and its painted label occupy the same vertical space.
        val ascent = codeMeasurer.measure("M", style.copy(lineHeight = TextUnit.Unspecified))
            .firstBaseline.coerceAtLeast(1f)
        val extra = with(density) {
            (AuroraLayout.FilePaneHeader + AuroraLayout.Space).toPx() - style.lineHeight.toPx()
        }
        ComposerCodeGeometry(
            header = SpanStyle(
                baselineShift = BaselineShift(-extra.coerceAtLeast(0f) / ascent),
            ),
            band = AuroraLayout.FilePaneHeader,
            labelStyle = codeHeaderStyle,
            measurer = codeMeasurer,
        )
    }
    val headingStyle = remember(style.fontSize, touch) {
        { level: Int ->
            val (size, _) = auroraHeadingSize(level, style.fontSize.value, touch)
            SpanStyle(fontSize = size.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    val markdown = remember(state, headingStyle, codeStyle, chipStyle, ink, codeGeometry) {
        ComposerMarkdownDecorations { document, source ->
            document.markdownDecorations(source, headingStyle, codeStyle, chipStyle, ink, codeGeometry)
        }
    }
    var pressedSelection by remember(state) { mutableStateOf<TextRange?>(null) }
    val previewInputs by remember(state) {
        derivedStateOf(structuralEqualityPolicy()) { state.text.toString() to state.composition }
    }
    val viewport = remember(state) { ComposerDraftViewport() }
    val window by remember(state, viewport) {
        derivedStateOf(structuralEqualityPolicy()) { viewport.window(state.text.toString(), state.selection) }
    }
    val preview by remember(markdown, state, viewport) {
        derivedStateOf {
            val (source, composition) = previewInputs
            ComposerDraftProjection(source, window, markdown.forWindow(source, window), composition) {
                pressedSelection
            }
        }
    }
    // Keep Compose's layout and selection state attached to the field across text edits.
    val transformation = remember(markdown, state, viewport) {
        OutputTransformation { with(preview) { applyToBuffer() } }
    }
    var readTextLayout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    val visiblePreview = preview
    val displayedText = visiblePreview.displayText(value.selection)
    val layoutMatchesPreview: () -> TextLayoutResult? = {
        readTextLayout?.invoke()?.takeIf { layout ->
            layout.layoutInput.text.text == displayedText
        }
    }
    val displayLinks = visiblePreview.displayLinks(value.selection)
    val displayCode = visiblePreview.displayCodeSurfaces(value.selection)
    val codeLines = visiblePreview.displayCodeLines(value.selection)
    val digitWidth = remember(codeStyle, codeMeasurer, density) {
        with(density) { codeMeasurer.measure("0", codeStyle).size.width.toDp() }
    }
    val numberStyle = remember(codeStyle) { codeStyle.copy(color = AuroraColors.MessageMuted) }
    val gutter = if (codeLines.isEmpty()) Dp.Hairline else {
        digitWidth * codeLines.maxOf { it.number }.toString().length + AuroraLayout.SmallGap
    }
    val codeInset = if (displayCode.isEmpty()) Dp.Hairline else AuroraLayout.ContentInset
    val linkIcon = painterResource(Res.drawable.prompt_reference_link)
    val caret = if (query == null) {
        null
    } else {
        layoutMatchesPreview()?.let { layout ->
            val offset = preview.displayOffset(value.selection.end, value.selection)
                .coerceIn(0, layout.layoutInput.text.length)
            layout.getCursorRect(offset)
        }
    }
    val scrollState = rememberScrollState()
    val scrollViewport = remember(state, viewport, markdown, scrollState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val delta = consumed.y + available.y
                val layout = readTextLayout?.invoke() ?: return Offset.Zero
                val shifted = delta != 0f && viewport.scroll(
                    state.text.toString(), state.selection, preview, layout, scrollState.value.toFloat(),
                    scrollState.viewportSize, towardEnd = delta < 0,
                )
                return Offset(0f, if (shifted) available.y else 0f)
            }
        }
    }
    val systemClipboard = LocalClipboard.current
    val draftClipboard = remember(state, viewport, systemClipboard) {
        ComposerDraftClipboard(systemClipboard, state) { window }
    }
    val inputTransformation = remember(state, viewport, draftClipboard) {
        InputTransformation {
            draftClipboard.beforeSelectionChanges(originalText, originalSelection, selection)
            if (changes.changeCount == 1 && originalSelection.collapsed && changes.getRange(0).collapsed) {
                val current = window
                val deleted = changes.getOriginalRange(0)
                if (originalSelection.end in current && (deleted.min < current.start || deleted.max > current.end)) {
                    revertAllChanges()
                }
            }
        }.then(keepComposerFences)
    }
    val richPaste = rememberRichPasteModifier(
        enabled = !readOnly,
        currentField = { TextFieldValue(state.text.toString(), state.selection, state.composition) },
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
                val codeDecoration = if (displayCode.isEmpty()) Modifier else {
                    Modifier.composerCodeSurfaces(
                        layoutMatchesPreview, displayCode, gutter, codeInset, codeGeometry,
                    ) { scrollState.value.toFloat() }.composerCodeGutter(
                        layoutMatchesPreview, displayCode, codeLines, codeMeasurer, numberStyle, gutter,
                        { scrollState.value.toFloat() }, AuroraColors.WorkDivider, AuroraColors.MessageMuted,
                    )
                }
                Box(
                    Modifier.fillMaxWidth().then(if (displayLinks.isEmpty()) codeDecoration else {
                        codeDecoration.promptLinkDecoration(
                            layoutProvider = layoutMatchesPreview,
                            links = displayLinks,
                            icon = linkIcon,
                            scrollProvider = { scrollState.value.toFloat() },
                        )
                    }),
                    propagateMinConstraints = true,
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
    // Request the layout from the draw phase, after the field has measured the new text.
    val onTextLayout: Density.(() -> TextLayoutResult?) -> Unit = remember(viewport, markdown, scrollState) {
        { readLayout ->
            readTextLayout = readLayout
            viewport.restoreAnchor(preview, readLayout, state.selection, scrollState)
        }
    }
    val fieldModifier = modifier
        .then(richPaste)
        .nestedScroll(scrollViewport)
        .retainMarkdownThroughMouseClick(state) { pressedSelection = it }
        .layout { measurable, constraints ->
            val field = measurable.measure(constraints)
            layout(field.width, field.height) {
                field.placeRelative(0, 0)
                viewport.finishPlacement(scrollState)
            }
        }
        .heightIn(max = maxTextHeight)
        .padding(start = gutter + codeInset, end = codeInset)
        .padding(vertical = composerFieldVerticalPadding(touch))
        .semantics { contentDescription = "Сообщение" }
        .onFocusChanged { if (!it.isFocused) enterPress.clear() }
        .onPreviewKeyEvent { event ->
            val repeatedEnter = enterPress.isRepeat(event)
            if (event.type != KeyEventType.KeyDown || state.composition != null) return@onPreviewKeyEvent false
            val plain = !event.isShiftPressed && !event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
            val enter = event.isComposerEnter
            if (plain && repeatedEnter) return@onPreviewKeyEvent true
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
            if (window.length < value.text.length) {
                if (state.navigateDraftDocument(event)) return@onPreviewKeyEvent true
                event.draftNavigationDirection()?.let { towardEnd ->
                    val activePreview = preview
                    if (value.selection.end !in activePreview.window.start..activePreview.window.end) {
                        viewport.returnToCaret(value.text, value.selection)
                    } else {
                        layoutMatchesPreview()?.let { layout ->
                            viewport.scroll(
                                value.text, value.selection, activePreview, layout, scrollState.value.toFloat(),
                                scrollState.viewportSize, towardEnd, navigation = true,
                            )
                        }
                    }
                }
            }
            if (plain && value.selection.collapsed &&
                ((event.key == Key.DirectionDown && value.selection.end == value.text.length) ||
                    (event.key == Key.DirectionUp && value.selection.end == 0))
            ) {
                return@onPreviewKeyEvent true
            }
            if (plain && !readOnly && value.selection.collapsed) {
                val caret = value.selection.end
                if (event.key == Key.DirectionLeft) {
                    value.text.caretLeftOfClosingFenceSuffix(caret)?.let { target ->
                        state.edit { selection = TextRange(target) }
                        return@onPreviewKeyEvent true
                    }
                }
                val chip = when (event.key) {
                    Key.DirectionRight, Key.Delete -> preview.linkStartingAt(caret)
                    Key.DirectionLeft, Key.Backspace -> preview.linkEndingAt(caret)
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
        }
    CompositionLocalProvider(LocalClipboard provides draftClipboard) {
        BasicTextField(
            state = state,
            modifier = fieldModifier,
            readOnly = readOnly,
            textStyle = style,
            cursorBrush = SolidColor(
                if (value.selection.end in window.start..window.end &&
                    viewport.showsCaret(value.selection)
                ) AuroraColors.Primary else Color.Unspecified,
            ),
            inputTransformation = inputTransformation,
            outputTransformation = transformation,
            decorator = decorator,
            scrollState = scrollState,
            onTextLayout = onTextLayout,
        )
    }
}

private fun KeyEvent.draftNavigationDirection(): Boolean? = when (key) {
    Key.DirectionLeft, Key.DirectionUp, Key.PageUp, Key.Backspace, Key.NumPadDirectionLeft, Key.NumPadDirectionUp,
    Key.NumPadPageUp -> false
    Key.DirectionRight, Key.DirectionDown, Key.PageDown, Key.Delete, Key.NumPadDirectionRight, Key.NumPadDirectionDown,
    Key.NumPadPageDown -> true
    else -> null
}

private fun TextFieldState.navigateDraftDocument(event: KeyEvent): Boolean {
    val target = when {
        event.isAltPressed -> null
        else -> event.documentEdge(text.length)
    } ?: return false
    edit { selection = if (event.isShiftPressed) TextRange(selection.start, target) else TextRange(target) }
    return true
}

private fun KeyEvent.documentEdge(length: Int): Int? = when (key) {
    Key.MoveHome, Key.NumPadMoveHome -> 0.takeIf { isMetaPressed || isCtrlPressed }
    Key.MoveEnd, Key.NumPadMoveEnd -> length.takeIf { isMetaPressed || isCtrlPressed }
    Key.DirectionUp, Key.NumPadDirectionUp -> 0.takeIf { isMetaPressed && !isCtrlPressed }
    Key.DirectionDown, Key.NumPadDirectionDown -> length.takeIf { isMetaPressed && !isCtrlPressed }
    else -> null
}

private fun Modifier.retainMarkdownThroughMouseClick(
    state: TextFieldState,
    update: (TextRange?) -> Unit,
): Modifier = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.type != PointerType.Mouse) return@awaitEachGesture
        // The text field locates a mouse press and release separately. Preserve their shared
        // layout so releasing on a revealed marker cannot move the caret to another character.
        update(state.selection)
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) break
            }
        } finally {
            update(null)
        }
    }
}
