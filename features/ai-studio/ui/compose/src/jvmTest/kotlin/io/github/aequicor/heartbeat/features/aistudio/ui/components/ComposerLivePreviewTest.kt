package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import java.awt.datatransfer.DataFlavor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerLivePreviewTest {

    @Test
    fun inlineContentRetainsSourcePositionsInsideNestedFormattingAndLinks() {
        val source = "## **Тема**\r\n\r\n**раз *два* три** и [подпись](https://example.org) и `код`\r\nконец"
        val preview = MarkdownOutputTransformation(parseReplyMarkdown(source).markdownDecorations(source), source)
        val caret = TextRange(source.length)
        val display = preview.displayText(caret)
        assertEquals("Тема\r\n\r\nраз два три и подпись и код\r\nконец", display)
        for (word in listOf("Тема", "раз", "два", "три", "подпись", "код")) {
            for (index in 1 until word.length) {
                val original = source.indexOf(word) + index
                val displayed = display.indexOf(word) + index
                assertEquals(original, preview.sourceOffset(displayed, caret), word)
                assertEquals(displayed, preview.displayOffset(original, caret), word)
            }
        }
    }

    @Test
    fun clickInsideFormattedWordAndReplacePartialSelection() = withField(
        "До **формата** после\nДалее",
    ) { field, state ->
        val source = state.text.toString()
        val layout = field.layout()
        val click = layout.getCursorRect(layout.layoutInput.text.text.indexOf("мат")).center
        field.performMouseInput { click(click) }
        val start = source.indexOf("мат")
        assertEquals(TextRange(start), state.selection)
        assertEquals(source, field.layout().layoutInput.text.text)
        field.performKeyInput {
            keyDown(Key.ShiftLeft)
            repeat(3) { pressKey(Key.DirectionRight) }
            keyUp(Key.ShiftLeft)
        }
        assertEquals(TextRange(start, start + 3), state.selection)
        field.performTextInput("точк")
        assertEquals("До **форточка** после\nДалее", state.text.toString())
    }

    @Test
    fun arrowKeysAndDeletionStopAtTheVisibleSideOfHiddenMarkers() = withField("a **раз** b") { field, state ->
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(10), state.selection)
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(9), state.selection)
        field.performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(8), state.selection)
        state.edit { selection = TextRange(1) }
        field.performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(TextRange(2), state.selection)
        field.performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(TextRange(3), state.selection)
        state.edit { selection = TextRange(1) }
        field.performKeyInput { pressKey(Key.Delete) }
        assertEquals("a**раз** b", state.text.toString())
        state.edit { selection = TextRange(9) }
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals("a**раз**b", state.text.toString())
    }

    @Test
    fun dragAcrossTheInsideOfAHiddenLink() = withField(
        "До [широкой ссылки](https://example.org) после\nДалее",
    ) { field, state ->
        val layout = field.layout()
        val start = layout.layoutInput.text.text.indexOf("рок")
        val first = layout.getCursorRect(start).center
        val last = layout.getCursorRect(start + 7).center
        field.performMouseInput { moveTo(first); press(); moveTo(last); release() }
        assertEquals("рокой с", state.text.subSequence(state.selection.min, state.selection.max).toString())
        field.performTextInput("н")
        assertEquals("До [шинсылки](https://example.org) после\nДалее", state.text.toString())
    }

    @Test
    fun doubleClickSelectsTheFormattedWord() = withField("До **слова** после\nДалее") { field, state ->
        val layout = field.layout()
        val point = layout.getCursorRect(layout.layoutInput.text.text.indexOf("ова")).center
        field.performMouseInput { doubleClick(point) }
        assertEquals("слова", state.text.subSequence(state.selection.min, state.selection.max).toString())
    }

    @Test
    fun moveByWordAndAcrossLinesWithAndWithoutShift() = withField(
        "текст **первое второе** ещё\nтекст длинная строка",
    ) { field, state ->
        val source = state.text.toString()
        val second = source.indexOf("второе")
        state.edit { selection = TextRange(second + 3) }
        val wordKey = if (System.getProperty("os.name").startsWith("Mac")) Key.AltLeft else Key.CtrlLeft
        field.performKeyInput { keyDown(wordKey); pressKey(Key.DirectionLeft); keyUp(wordKey) }
        assertEquals(TextRange(second), state.selection)
        field.performKeyInput {
            keyDown(Key.ShiftLeft)
            keyDown(wordKey)
            pressKey(Key.DirectionLeft)
            keyUp(wordKey)
            keyUp(Key.ShiftLeft)
        }
        assertEquals(TextRange(second, source.indexOf("первое")), state.selection)
        state.edit { selection = TextRange(source.indexOf("длинная") + 4) }
        field.performKeyInput { pressKey(Key.DirectionUp) }
        val upper = state.selection
        assertTrue(upper.collapsed && upper.end in source.indexOf("первое") until second)
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionDown); keyUp(Key.ShiftLeft) }
        assertEquals(upper.end, state.selection.start)
        assertTrue(state.selection.end > source.indexOf('\n'))
        assertEquals(source, state.text.toString())
    }

    @Test
    fun focusRevealsOnlyTheActiveSpanAndPreservesItsStyle() = runDesktopComposeUiTest(900, 480) {
        val source = "**первый** и **второй**"
        val state = TextFieldState(source, TextRange(5))
        val editing = mutableStateOf(false)
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = editing.value,
                    referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        assertEquals("первый и второй", field.layout().layoutInput.text.text)
        runOnIdle { editing.value = true }
        val active = field.layout().layoutInput.text
        assertEquals("**первый** и второй", active.text)
        assertTrue(active.spanStyles.any { it.start == 2 && it.item.fontWeight == FontWeight.SemiBold })
        runOnIdle { editing.value = false }
        assertEquals("первый и второй", field.layout().layoutInput.text.text)
        assertEquals(TextRange(5), state.selection)
        assertEquals(source, state.text.toString())
    }

    @Test
    fun selectionRemainsVisibleOverInlineCode() = runDesktopComposeUiTest(640, 200) {
        val source = "**До** `left right` после"
        val state = TextFieldState(source, TextRange(source.length))
        val colors = TextSelectionColors(handleColor = Color.Magenta, backgroundColor = Color.Magenta)
        var codeBackground = Color.Unspecified
        setContent {
            HbTheme {
                codeBackground = currentMessageRichInk().codeBackground
                CompositionLocalProvider(LocalTextSelectionColors provides colors) {
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 180.dp, focused = true,
                        referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(620.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        fun codeSpaceColor(): Color {
            val layout = field.layout()
            val space = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(" right")).center
            return field.captureToImage().toPixelMap()[space.x.toInt(), space.y.toInt()]
        }
        assertEquals(codeBackground, codeSpaceColor())
        val start = source.indexOf("left")
        runOnIdle { state.edit { selection = TextRange(start, start + "left right".length) } }
        assertEquals(Color.Magenta, codeSpaceColor())
    }

    @Test
    fun previewMatchesMessageTextAndStyles() {
        val source = "**раз** *два* ~~три~~ [сайт](https://example.org) `код`"
        val document = parseReplyMarkdown(source)
        val bubble = runBlocking {
            document.prepareRichDocument(FontFamily.Monospace, userMarkdown = source)
        }.blocks.single().text
        withField("$source\nдалее") { field, _ ->
            val preview = field.layout().layoutInput.text
            assertEquals(bubble.text, preview.text.substringBefore('\n'))
            for (span in bubble.spanStyles) {
                val range = preview.spanStyles.single { it.start == span.start && it.end == span.end }
                assertEquals(span.item.fontWeight, range.item.fontWeight)
                assertEquals(span.item.fontStyle, range.item.fontStyle)
                if (span.item.textDecoration != null) assertEquals(span.item.textDecoration, range.item.textDecoration)
            }
        }
    }

    @Test
    fun adjacentMarkersAtEitherEndStayOutOfTheSelection() {
        val source = "a\n## **тема**\nдальше"
        val preview = MarkdownOutputTransformation(parseReplyMarkdown(source).markdownDecorations(source), source)
        val word = source.indexOf("тема")
        assertEquals(TextRange(1, 2), preview.visibleRange(TextRange(1, word), TextRange(0)))
        assertEquals(TextRange(2, 1), preview.visibleRange(TextRange(word, 1), TextRange(source.length)))
        assertEquals(TextRange(word, word + 4), preview.visibleRange(TextRange(2, word + 6), TextRange(0)))
    }

    @Test
    fun multilineFormattingPreservesBreaksAndImeComposition() {
        val source = "**две\r\nстроки** и *текст*"
        val decorations = parseReplyMarkdown(source).markdownDecorations(source)
        val preview = MarkdownOutputTransformation(decorations, source)
        val caret = TextRange(source.indexOf(" и ") + 1)
        assertEquals("две\r\nстроки и текст", preview.displayText(caret))
        val composing = MarkdownOutputTransformation(decorations, source, TextRange(2, 4))
        assertEquals("**две\r\nстроки** и текст", composing.displayText(caret))
    }

    @Test
    fun clickingCodePreservesTextColumnAndTargetsTheSameLetter() = withField(
        "Первая строка\n```Kotlin title=Test\nval answer = 42\n```\nПоследняя строка",
    ) { field, state ->
        val initial = field.fetchSemanticsNode().boundsInRoot.left
        val layout = field.layout()
        val point = layout.getCursorRect(layout.layoutInput.text.text.indexOf("swer")).center
        field.performMouseInput { click(point) }
        assertEquals(TextRange(state.text.indexOf("swer")), state.selection)
        assertEquals(initial, field.fetchSemanticsNode().boundsInRoot.left)
        assertEquals(state.text.toString(), field.layout().renderedLines())
    }

    @Test
    fun submittingThePreviewSendsTheOriginalMarkdownOnce() = runDesktopComposeUiTest(900, 680) {
        val source = "## План\n**тесты** и [ссылка](https://example.org)\n- один\n- два\n" +
            "```kt\nval n = 1\n```\nготово"
        val draft = MutableStateFlow(Draft("chat"))
        val chat = AiStudioScreenState(chat = Chat("chat", "Чат", "Проект"))
        val sent = mutableListOf<String>()
        var latest = ""
        setContent {
            HbTheme {
                AuroraLowerControls(
                    chat, draft, rememberLazyListState(), showTail = false, touch = false,
                    maxPanelHeight = 600.dp, maxReferenceHeight = 300.dp,
                    onAction = {
                        when (it) {
                            is AiStudioAction.EditDraft -> latest = it.text
                            AiStudioAction.Send -> sent += latest
                            else -> Unit
                        }
                    },
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.performTextInput(source)
        val rendered = field.layout().renderedLines()
        assertEquals("План\nтесты и ссылка\n• один\n• два\nkt\nval n = 1\n\nготово", rendered)
        field.performKeyInput { pressKey(Key.Enter) }
        runOnIdle { assertEquals(listOf(source), sent) }
    }

    @Test
    fun insertingAndEditingCodeDoesNotMoveSurroundingTextOrTheOtherGutter() = withField(
        "Сверху\nСнизу",
    ) { field, state ->
        val origin = field.fetchSemanticsNode().boundsInRoot.left
        val width = field.fetchSemanticsNode().boundsInRoot.width
        val fence = "```kt\nval answer = 42\n```\n"
        state.edit { replace("Сверху\n".length, "Сверху\n".length, fence) }
        fun checkColumns(): Float {
            val layout = field.layout()
            val text = layout.layoutInput.text.text
            assertEquals(origin, field.fetchSemanticsNode().boundsInRoot.left)
            assertEquals(width, field.fetchSemanticsNode().boundsInRoot.width)
            for (word in listOf("Сверху", "Снизу")) {
                assertEquals(0f, layout.getCursorRect(text.indexOf(word)).left)
            }
            return layout.getCursorRect(text.indexOf("val")).left
        }
        val column = checkColumns()
        assertTrue(column > 0f)
        state.edit { append("\n```\n" + "line\n".repeat(10) + "```\n") }
        assertEquals(column, checkColumns())
        val layout = field.layout()
        val text = layout.layoutInput.text.text
        assertTrue(layout.getCursorRect(text.indexOf("line")).left > column)
        state.edit { selection = TextRange(state.text.indexOf("42")) }
        assertEquals(column, checkColumns())
    }

    @Test
    fun verticalArrowsTraverseEveryLineOfAFenceInBothDirections() = withField(
        "Верхний абзац\n```kt\nval n = 42\n\nprintln(n)\n```\nНижний абзац",
    ) { field, state ->
        val source = state.text.toString()
        fun line() = source.take(state.selection.end).count { it == '\n' }
        for (expected in 5 downTo 0) {
            field.performKeyInput { pressKey(Key.DirectionUp) }
            assertEquals(expected, line(), "Up at ${state.selection}")
        }
        for (expected in 1..6) {
            field.performKeyInput { pressKey(Key.DirectionDown) }
            assertEquals(expected, line(), "Down at ${state.selection}")
        }
        assertEquals(source, state.text.toString())
    }

    @Test
    fun editingCodeWithMouseAndKeyboardPreservesTheSurroundingMarkdown() = withField(
        "До **слова**\n```kotlin\nval n = 42\nprintln(n)\n```\nКонец",
    ) { field, state ->
        val source = state.text.toString()
        val layout = field.layout()
        val number = layout.layoutInput.text.text.indexOf("42")
        field.performMouseInput { doubleClick(layout.getBoundingBox(number).center) }
        assertEquals("42", source.substring(state.selection.min, state.selection.max))
        field.performTextInput("13")
        val first = state.selection.end
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionDown); keyUp(Key.ShiftLeft) }
        assertEquals(first, state.selection.start)
        assertTrue(state.selection.end > source.indexOf("println"))
        field.performKeyInput { pressKey(Key.DirectionRight) }
        val updated = field.layout()
        val last = updated.layoutInput.text.text.indexOf("Конец")
        field.performMouseInput { click(updated.getCursorRect(last + 5).center) }
        field.performTextInput("!")
        assertEquals(source.replace("42", "13") + "!", state.text.toString())
    }

    @Test
    fun selectingToLineEndDoesNotLeaveTheClosingDelimiterBehind() = withField(
        "До **слова**\nЕщё",
    ) { field, state ->
        state.edit { selection = TextRange(0) }
        field.performKeyInput {
            keyDown(Key.ShiftLeft)
            if (System.getProperty("os.name").startsWith("Mac")) {
                keyDown(Key.CtrlLeft)
                pressKey(Key.E)
                keyUp(Key.CtrlLeft)
            } else pressKey(Key.MoveEnd)
            keyUp(Key.ShiftLeft)
        }
        field.performTextInput("Так")
        assertEquals("Так\nЕщё", state.text.toString())
    }

    @Test
    fun clickingPastTheEndOfAParagraphDoesNotTypeIntoTheNextFence() = withField(
        "## Ревью\nПроверить **ответ** и `main()`.\n```kt\nval n = 42\n```\nГотово",
    ) { field, state ->
        val source = state.text.toString()
        val layout = field.layout()
        val point = layout.getBoundingBox(layout.layoutInput.text.text.indexOf("ответ")).center
        field.performMouseInput { click(point.copy(x = 540f)) }
        val end = source.indexOf("\n```")
        assertEquals(TextRange(end), state.selection)
        field.performTextInput("!")
        assertEquals(source.replace("`.", "`.!"), state.text.toString())
    }

    @Test
    fun clickingTheLanguagePlacesTheCaretAtTheClickedLetter() = withField(
        "Пример\n```kotlin\nval n = 42\n```\nГотово",
    ) { field, state ->
        val layout = field.layout()
        val point = layout.getCursorRect(layout.getLineStart(1)).center
        field.performMouseInput { click(point.copy(x = 31f)) }
        val start = state.text.indexOf("kotlin")
        assertTrue(state.selection.end in start + 2..start + 4, "Caret ${state.selection} for kotlin at $start")
    }

    @Test
    fun firstCharacterOfANewCodeLineDoesNotMoveTheCaret() = withField(
        "Пример\n```kt",
    ) { field, state ->
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        val blank = field.layout()
        val before = blank.getCursorRect(blank.layoutInput.text.length)
        field.performTextInput("v")
        val written = field.layout()
        val after = written.getCursorRect(written.layoutInput.text.length)
        assertEquals("Пример\n```kt\nv", state.text.toString())
        // Compare the two insertion positions at EOF, independent of the new glyph's advance.
        assertEquals(before.left, written.getCursorRect(written.layoutInput.text.length - 1).left, 1f)
        assertEquals(before.top, after.top, 1f)
        assertEquals(before.height, after.height, 1f)
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
        val second = field.layout()
        assertEquals(before.left, second.getCursorRect(second.layoutInput.text.length).left, 1f)
        field.performKeyInput { pressKey(Key.Backspace) }
        assertEquals("Пример\n```kt\nv", state.text.toString())
    }

    @Test
    fun copyingASelectionAcrossAStyledParagraphKeepsSourceLineBreaks() = runDesktopComposeUiTest(620, 420) {
        val source = "## Заголовок\r\nТекст\r\n```kt\r\nval n = 12\r\n```\r\nПосле"
        val state = TextFieldState(source)
        var copied: String? = null
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as? String
            }
        }
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                HbTheme {
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 350.dp, focused = true,
                        referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
        field.performKeyInput { keyDown(modifier); pressKey(Key.A); keyUp(modifier) }
        assertEquals(TextRange(0, source.length), state.selection)
        field.performKeyInput { keyDown(modifier); pressKey(Key.C); keyUp(modifier) }
        runOnIdle { assertEquals(source, copied) }
    }

    private fun withField(
        source: String,
        verify: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(900, 480) {
        val state = TextFieldState(source, TextRange(source.length))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                    referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(620.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }
}
