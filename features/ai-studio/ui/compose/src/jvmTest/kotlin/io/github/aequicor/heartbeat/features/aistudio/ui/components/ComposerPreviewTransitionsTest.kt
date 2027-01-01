package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import java.awt.datatransfer.DataFlavor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ru.aequicor.uikit.theme.Aurora

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerPreviewTransitionsTest {

    @Test
    fun onlyTheClosestInlineSyntaxIsVisible() {
        val source = "1) [**слово**](https://example.org) и **мир *курсив* текст**"
        val projection = MarkdownOutputTransformation(parseReplyMarkdown(source).markdownDecorations(source), source)
        fun at(word: String) = projection.displayText(TextRange(source.indexOf(word) + 1)).substringAfter(" ")
        assertEquals("**слово** и мир курсив текст", at("слово"))
        assertEquals("[слово](https://example.org) и мир курсив текст", at("https"))
        assertEquals("слово и мир *курсив* текст", at("курсив"))
        assertEquals("слово и **мир курсив текст**", at("текст"))
    }

    @Test
    fun aDragAndContinuedShiftSelectionKeepTheInitialLayout() {
        val source = "До **слова** и [подписи](https://example.org) дальше"
        withField(source) { field, state ->
            val layout = field.layout()
            val text = layout.layoutInput.text.text
            val from = layout.getCursorRect(0).center
            val to = layout.getCursorRect(text.indexOf("писи")).center
            field.performMouseInput { moveTo(from); press(); moveTo(to); release() }
            assertEquals(TextRange(0, source.indexOf("писи")), state.selection)
            assertEquals(text, field.layout().layoutInput.text.text)
            field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionRight); keyUp(Key.ShiftLeft) }
            assertEquals(text, field.layout().layoutInput.text.text)
            assertEquals(TextRange(0, source.indexOf("писи") + 1), state.selection)
        }
    }

    @Test
    fun copyingRetainsOnlyFullyEnclosedMarkdown() {
        val source = "До **слова** и [подписи](https://example.org) дальше"
        var copied = ""
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String
            }
        }
        withField(source, clipboard) { field, state ->
            fun verify(range: TextRange) {
                state.edit { selection = range }
                field.performSemanticsAction(SemanticsActions.CopyText) { assertTrue(it()) }
                waitUntil(timeoutMillis = 3000) { copied == source.substring(range.min, range.max) }
            }
            verify(TextRange(0, source.indexOf(" дальше")))
            val start = source.indexOf("подписи")
            verify(TextRange(start + 4, start + 1))
            verify(TextRange(0, source.length))
        }
    }

    @Test
    fun cursorAndSelectionDoNotIncludeListMargins() {
        val source = "И это приводит к следующему выводу:\n1) весь мир фантик\n2) прп"
        withCaretField(source) { field, state, caretColor ->
            val layout = field.layout()
            assertEquals(32f, layout.getLineLeft(1), 1f)
            assertEquals(44f, layout.getLineBaseline(2) - layout.getLineBaseline(1), 1f)
            for (word in listOf("это", "весь", "фантик", "прп")) {
                val normal = if (word == "это") 44 else 40
                val at = source.indexOf(word)
                state.edit { selection = TextRange(at) }
                assertEquals(normal, field.verticalInk(caretColor), word)
                state.edit { selection = TextRange(at, at + 3) }
                assertEquals(normal, field.verticalInk(Color.Magenta), word)
            }
        }
    }

    @Test
    fun emptyContinuationCaretIsPaintedAtTheItemColumnAtTheEndAndBetweenItems() {
        val item = "1) первый"
        for (suffix in listOf("", "\n2) второй")) {
            withCaretField(item + suffix) { field, state, caretColor ->
                state.edit { selection = TextRange(item.length) }
                val column = field.layout().getCursorRect("1) ".length).left
                field.performKeyInput { keyDown(Key.AltLeft); pressKey(Key.Enter); keyUp(Key.AltLeft) }
                val pixels = field.captureToImage().toPixelMap()
                val x = (0 until pixels.width).first { x ->
                    (0 until pixels.height).any { y -> pixels[x, y].toArgb() == caretColor.toArgb() }
                }
                assertEquals(column, x.toFloat(), 1f)
                assertEquals(40, field.verticalInk(caretColor))
            }
        }
    }

    @Test
    fun arrowMovementRestoresTheTargetColumnAcrossShortAndEmptyLines() {
        val long = "01234567890123456789"
        val source = "$long\nX\n\n$long"
        withField(source) { field, state ->
            state.edit { selection = TextRange(13) }
            repeat(3) { field.performKeyInput { pressKey(Key.DirectionDown) } }
            assertEquals(TextRange(source.lastIndexOf(long) + 13), state.selection)
            field.performKeyInput {
                keyDown(Key.ShiftLeft)
                repeat(3) { pressKey(Key.DirectionUp) }
                keyUp(Key.ShiftLeft)
            }
            assertEquals(TextRange(source.lastIndexOf(long) + 13, 13), state.selection)
        }
    }

    @Test
    fun movingVerticallyAcrossARevealedLinkKeepsTheIntendedColumn() {
        val long = "01234567890123456789"
        val source = "$long\n[01234567890123456789](https://example.org)\nX\n\n$long"
        withField(source) { field, state ->
            state.edit { selection = TextRange(13) }
            field.performKeyInput { pressKey(Key.DirectionDown) }
            assertEquals(TextRange(source.indexOf('[') + 14), state.selection)
            repeat(3) { field.performKeyInput { pressKey(Key.DirectionDown) } }
            assertEquals(TextRange(source.lastIndexOf(long) + 13), state.selection)
        }
    }

    @Test
    fun nestingDoesNotMakeTheCharactersOfTheParentUnreachable() {
        val source = "1) [**слово**](https://example.org) и конец"
        withField(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("лов")) }
            assertEquals("1) **слово** и конец", field.layout().layoutInput.text.text)
            repeat(7) { field.performKeyInput { pressKey(Key.DirectionRight) } }
            assertTrue("https://example.org" in field.layout().layoutInput.text.text)
            assertEquals(TextRange(source.indexOf('(')), state.selection)
        }
    }

    @Test
    fun wordSelectionAndDeletionCannotLeaveAHalfSelectedTable() {
        val table = "| Имя | Город |\n| --- | --- |\n| Катя | Томск |"
        val source = "До\n$table\nПосле"
        withField(source) { field, state ->
            waitUntil(timeoutMillis = 3_000) {
                onAllNodesWithText("Томск", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            field.performKeyInput { pressKey(Key.DirectionUp) }
            val start = source.indexOf('|')
            assertEquals(TextRange(start), state.selection)
            field.performKeyInput {
                keyDown(Key.MetaLeft)
                keyDown(Key.ShiftLeft)
                pressKey(Key.DirectionRight)
                keyUp(Key.ShiftLeft)
                keyUp(Key.MetaLeft)
            }
            assertEquals(TextRange(start, start + table.length), state.selection)
            field.performKeyInput { pressKey(Key.Delete) }
            assertEquals("До\n\nПосле", state.text.toString())
        }
    }

    @Test
    fun hidingThePreviousUrlKeepsTheClickedRowInPlace() {
        val link = "[ссылка](https://example.org/" + "url".repeat(36) + ")"
        val source = "Абзац\n".repeat(15) + link + "\nСледующая строка\n" + "Строка\n".repeat(4)
        withField(source) { field, state ->
            state.edit { selection = TextRange(source.indexOf("сылка")) }
            fun point(): androidx.compose.ui.geometry.Offset {
                val layout = field.layout()
                val offset = layout.layoutInput.text.text.indexOf("Следующая") + 3
                val bar = onNodeWithContentDescription("Прокрутка сообщения").fetchSemanticsNode()
                val progress = bar.config[SemanticsProperties.ProgressBarRangeInfo].current
                val scroll = progress * (layout.size.height - bar.boundsInRoot.height)
                val cursor = layout.getCursorRect(offset).center
                return cursor.copy(y = cursor.y - scroll)
            }
            onNodeWithContentDescription("Прокрутка сообщения").performSemanticsAction(SemanticsActions.SetProgress) {
                assertTrue(it(.8f))
            }
            val click = point()
            field.performMouseInput { click(click) }
            assertEquals(TextRange(source.indexOf("Следующая") + 3), state.selection)
            assertEquals(click.y, point().y, 1f)
        }
    }

    @Test
    fun copyingPartialLabelsInBothDirectionsAndReplacingBoldLetters() {
        val source = "До **мама** [подпись](https://example.org) после"
        var copied = ""
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String
            }
        }
        withField(source, clipboard) { field, state ->
            val start = source.indexOf("дпи")
            val second = source.indexOf("ма**")
            val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
            val ranges = listOf(TextRange(start, start + 3), TextRange(start + 3, start), TextRange(second, second + 2))
            for (range in ranges) {
                copied = ""
                state.edit { selection = range }
                field.performKeyInput { keyDown(modifier); pressKey(Key.C); keyUp(modifier) }
                waitUntil(timeoutMillis = 3_000) { copied == source.substring(range.min, range.max) }
                assertEquals(range, state.selection)
            }
            field.performTextInput("рт")
            assertEquals(source.replace("мама", "март"), state.text.toString())
            assertEquals(TextRange(second + 2), state.selection)
        }
    }

    @Test
    fun selectAllCopiesTheLongDraftIncludingCrlfAndMarkdown() {
        val source = "[сайт](https://example.org)\r\n" + "строка\r\n".repeat(100) +
            "| Имя | Код |\r\n| --- | --- |\r\n| А | Б |\r\n\r\n```kt\r\nx\r\n```"
        var copied = ""
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String
            }
        }
        withField(source, clipboard) { field, state ->
            val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
            field.performKeyInput { keyDown(modifier); pressKey(Key.A); pressKey(Key.C); keyUp(modifier) }
            waitUntil(timeoutMillis = 3_000) { copied.isNotEmpty() }
            assertEquals(source, copied)
            assertEquals(TextRange(0, source.length), state.selection)
        }
    }

    @Test
    fun editNestedLinkUrlAndLeaveItFormatted() {
        val source = "1) [**сборка**](https://example.org) и *тест*"
        withField(source) { field, state ->
            val layout = field.layout()
            val point = layout.getCursorRect(layout.layoutInput.text.text.indexOf("орка")).center
            field.performMouseInput { click(point) }
            val inside = field.layout().layoutInput.text.text
            assertTrue("**сборка**" in inside && "https" !in inside)
            repeat(6) { field.performKeyInput { pressKey(Key.DirectionRight) } }
            assertTrue("https" in field.layout().layoutInput.text.text)
            state.edit { selection = TextRange(source.indexOf(") и")) }
            field.performTextInput("/v2")
            state.edit { selection = TextRange(length) }
            assertEquals(source.replace(".org", ".org/v2"), state.text.toString())
            assertTrue("1) сборка и" in field.layout().layoutInput.text.text)
        }
    }

    @Test
    fun wordSelectionIncludesMarkdownUntilTheNextSpace() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            verifyCopy("1) один\n2) **два** три", "\n2) **два**") { field, state ->
                state.edit { selection = TextRange("1) один".length) }
                field.performKeyInput {
                    keyDown(modifier)
                    keyDown(Key.ShiftLeft)
                    pressKey(Key.DirectionRight)
                    keyUp(Key.ShiftLeft)
                    keyUp(modifier)
                }
            }
        }
    }

    @Test
    fun eitherDirectionCopiesTheCoveredLinkWithoutItsNeighbour() {
        val first = "До [слово](https://example.org)"
        verifyCopy("$first после", first) { _, state ->
            state.edit { selection = TextRange(0, first.length) }
        }
        val previous = "До **важно** [один](https://a.example)"
        verifyCopy("$previous [два](https://b.example)", previous) { _, state ->
            state.edit { selection = TextRange(previous.length, 0) }
        }
        val escaped = "\\*текст\\*\nДальше"
        verifyCopy(escaped, escaped) { _, state -> state.edit { selection = TextRange(0, length) } }
    }

    @Test
    fun copyingDraftWithExtendedMarkersKeepsEverySourceCharacter() {
        val source = "1. А\n   а) **один**\n      iv. четвёртый\n2. Б\n   - [x] готово"
        verifyCopy(source, source) { field, state ->
            val initial = field.layout().layoutInput.text.text
            assertTrue("iv." in initial && "а)" in initial && "☑" in initial)
            val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
            field.performKeyInput { keyDown(modifier); pressKey(Key.A); keyUp(modifier) }
            assertEquals(TextRange(0, source.length), state.selection)
        }
    }

    @Test
    fun inlineCodeSelectionRemainsPaintedAndCopiesTheSourceOrLetters() {
        val source = "До `text` после"
        verifyCopy(source, "ex") { field, state ->
            val start = source.indexOf("ex")
            state.edit { selection = TextRange(start) }
            assertTrue("`text`" in field.layout().layoutInput.text.text)
            field.performKeyInput {
                keyDown(Key.ShiftLeft)
                repeat(2) { pressKey(Key.DirectionRight) }
                keyUp(Key.ShiftLeft)
            }
            assertTrue("`text`" in field.layout().layoutInput.text.text)
            assertTrue(field.verticalInk(Color.Magenta) > 0)
        }
        verifyCopy(source, source) { field, state ->
            state.edit { selection = TextRange.Zero }
            val layout = field.layout()
            val first = layout.getCursorRect(0).center
            val last = layout.getCursorRect(layout.layoutInput.text.length).center
            field.performMouseInput { moveTo(first); press(); moveTo(last); release() }
            assertEquals("До text после", field.layout().layoutInput.text.text)
            assertTrue(field.verticalInk(Color.Magenta) > 0)
        }
    }

    @Test
    fun plainPasteRestoresTheCopiedMixedListIncludingContinuation() {
        val source = "1. А\n   а) **один**\n      продолжение\n      iv. четвёртый\n2. Б\n   - [x] готово"
        var copied: String? = null
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = copied?.let(::draftClipEntry)

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String
            }
        }
        withField(source, clipboard) { field, _ ->
            val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
            field.performKeyInput { keyDown(modifier); pressKey(Key.A); pressKey(Key.C); keyUp(modifier) }
            waitUntil(timeoutMillis = 3000) { copied != null }
            assertEquals(source, copied)
        }
        withField("", clipboard) { field, state ->
            field.performSemanticsAction(SemanticsActions.PasteText) { assertTrue(it()) }
            waitUntil(timeoutMillis = 3000) { state.text.isNotEmpty() }
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.length), state.selection)
        }
    }

    @Test
    fun wordSelectionCopiesRomanMarkerAndBothBoldDelimiters() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            verifyCopy("1. А\n   iv. **тест** далее", "\n   iv. **тест**") { field, state ->
                state.edit { selection = TextRange(4) }
                field.performKeyInput {
                    keyDown(modifier)
                    keyDown(Key.ShiftLeft)
                    pressKey(Key.DirectionRight)
                    keyUp(Key.ShiftLeft)
                    keyUp(modifier)
                }
                assertEquals(TextRange(4, state.text.indexOf(" далее")), state.selection)
            }
        }
    }

    private fun verifyCopy(
        source: String,
        expected: String,
        select: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) {
        var copied: String? = null
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = null

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String
            }
        }
        withField(source, clipboard) { field, state ->
            select(field, state)
            field.performSemanticsAction(SemanticsActions.CopyText) { assertTrue(it()) }
            waitUntil(timeoutMillis = 3_000) { copied != null }
            assertEquals(expected, copied)
        }
    }

    private fun SemanticsNodeInteraction.verticalInk(color: Color): Int {
        val pixels = captureToImage().toPixelMap()
        val rows = (0 until pixels.height).filter { y ->
            (0 until pixels.width).any { x -> pixels[x, y].toArgb() == color.toArgb() }
        }
        assertTrue(rows.isNotEmpty())
        return rows.last() - rows.first() + 1
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val result = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(result)) }
        return result.single()
    }

    private fun withField(
        source: String,
        clipboard: Clipboard? = null,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = renderField(source, clipboard, HbAppearance.System) { field, state, _ -> verify(field, state) }

    private fun withCaretField(
        source: String,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState, Color) -> Unit,
    ) {
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            renderField(source, null, appearance, verify)
        }
    }

    private fun renderField(
        source: String,
        clipboard: Clipboard?,
        appearance: HbAppearance,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState, Color) -> Unit,
    ) = runDesktopComposeUiTest(1000, 700) {
        val state = TextFieldState(source)
        var caretColor = Color.Unspecified
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f),
                LocalCursorBlinkEnabled provides false,
                LocalClipboard provides (clipboard ?: LocalClipboard.current),
            ) {
                HbTheme(appearance = appearance, fontFamily = HbAuroraFont()) {
                    caretColor = Aurora.colors.primary
                    CompositionLocalProvider(
                        LocalTextSelectionColors provides TextSelectionColors(Color.Magenta, Color.Magenta),
                    ) {
                        AuroraMarkdownField(
                            state, {}, touch = false, canSend = true, maxTextHeight = 300.dp, focused = true,
                            referenceDraftId = "draft", referenceProjectId = null, references = null, onAction = {},
                            modifier = Modifier.width(480.dp),
                        )
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state, caretColor)
    }
}
