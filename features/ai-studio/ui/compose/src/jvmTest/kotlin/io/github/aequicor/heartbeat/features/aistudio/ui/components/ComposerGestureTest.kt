package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.PlatformRootForTest
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.tripleClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerGestureTest {

    @Test
    fun clickOnLastLetterKeepsFormattingWhileClickBeyondLeavesIt() {
        for (fragment in listOf("**слово**", "[слово]($Target)", "`слово`")) {
            for (inside in listOf(true, false)) {
                val source = "До $fragment\nДальше"
                withField(source) { field, state, _ ->
                    val glyph = field.layout().letter("слово", 4)
                    val point = glyph.center.copy(x = if (inside) glyph.right - 1f else glyph.right + 30f)
                    field.performMouseInput { click(point) }
                    val end = if (inside) source.indexOf("слово") + 5 else source.indexOf('\n')
                    assertEquals(TextRange(end), state.selection, "$source, inside=$inside")
                    field.performTextInput("!")
                    assertEquals(source.replaceRange(end, end, "!"), state.text.toString())
                }
            }
        }
    }

    @Test
    fun clickInTheSpaceAfterALinkTypesOutsideTheDestination() {
        for (source in listOf(Link, "До **слово** после", "1) [**слово**]($Target) после\n2) Конец")) {
            withField(source) { field, state, _ ->
                val glyph = field.layout().letter(" после", 0)
                val point = glyph.center.copy(x = glyph.left + glyph.width * .25f)
                field.performMouseInput { click(point) }
                field.performTextInput("!")
                assertEquals(source.replace(" после", "! после"), state.text.toString())
            }
        }
    }

    @Test
    fun clickInNestedLinkOpensOnlyWithModifier() = withField("1) [**слово**]($Target) после\n2) Конец") {
        field, state, opened ->
        val glyph = field.layout().letter("слово", 4)
        val point = glyph.center.copy(x = glyph.right - 1f)
        field.performKeyInput { keyDown(Key.MetaLeft) }
        field.performMouseInput { click(point) }
        field.performKeyInput { keyUp(Key.MetaLeft) }
        assertEquals(listOf(Target), opened)
        field.performMouseInput { advanceEventTime(1_000); click(point) }
        field.performTextInput("!")
        assertEquals("1) [**слово!**]($Target) после\n2) Конец", state.text.toString())
        assertEquals(listOf(Target), opened)
    }

    @Test
    fun clickAnInlineLinkForEditingOnly() = withField(Link) { field, state, opened ->
        val position = field.layout().letter("ссылка", 2).center
        field.performMouseInput { click(position) }
        assertTrue(state.selection.end in Link.indexOf("ссылка") + 2..Link.indexOf("ссылка") + 3)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun modifiedClickOpensAnApprovedUrlOnceWithoutChangingSelection() {
        for (key in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            withField(Link) { field, state, opened ->
                val position = field.layout().letter("ссылка", 2).center
                val initial = TextRange(2, 0)
                state.edit { selection = initial }
                field.performKeyInput { keyDown(key) }
                field.performMouseInput { click(position) }
                field.performKeyInput { keyUp(key) }
                assertEquals(listOf(Target), opened)
                assertEquals(initial, state.selection)
                assertEquals(Link, state.text.toString())
            }
        }
    }

    @OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
    @Test
    fun macControlClickUsesThePhysicalButtonInsteadOfOpeningTheContextMenu() = withField(Link) {
        field, _, opened ->
        val node = field.fetchSemanticsNode()
        val position = node.boundsInRoot.topLeft + field.layout().letter("ссылка", 2).center
        val root = node.root as PlatformRootForTest
        runOnIdle {
            root.sendPointerEvent(
                PointerEventType.Press, position, buttons = PointerButtons(isSecondaryPressed = true),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true), button = PointerButton.Primary,
            )
            root.sendPointerEvent(
                PointerEventType.Release, position, buttons = PointerButtons(),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true), button = PointerButton.Primary,
            )
        }
        assertEquals(listOf(Target), opened)
    }

    @Test
    fun modifiedDragDoesNotActivateALink() = withField(Link) { field, state, opened ->
        val layout = field.layout()
        val start = layout.letter("ссылка", 1).center
        val end = layout.letter("после", 3).center
        field.performKeyInput { keyDown(Key.MetaLeft) }
        field.performMouseInput { moveTo(start); press(); moveTo(end); release() }
        field.performKeyInput { keyUp(Key.MetaLeft) }
        assertTrue(opened.isEmpty())
        assertTrue(!state.selection.collapsed)
    }

    @Test
    fun linkWithDisallowedSchemeDoesNotOpen() = withField("До [ссылка](javascript:alert) после") {
        field, _, opened ->
        val point = field.layout().letter("ссылка", 1).center
        field.performKeyInput { keyDown(Key.MetaLeft) }
        field.performMouseInput { click(point) }
        field.performKeyInput { keyUp(Key.MetaLeft) }
        assertTrue(opened.isEmpty())
    }

    @Test
    fun touchLongPressOffersTheLinkButDoesNotOpenItImmediately() = withField(Link, touch = true) {
        field, _, opened ->
        val point = field.layout().letter("ссылка", 3).center
        field.performTouchInput { longClick(point) }
        assertTrue(opened.isEmpty())
        onNodeWithText("Открыть ссылку").performClick()
        assertEquals(listOf(Target), opened)
    }

    @Test
    fun doubleClickNearBeginningOfFormattedWordUsesTheOriginalGlyph() = withField("До **слово** после") {
        field, state, _ ->
        val point = field.layout().letter("слово", 0).center
        field.performMouseInput { doubleClick(point) }
        assertEquals("слово", state.text.substring(state.selection.min, state.selection.max))
    }

    @Test
    fun tripleClickSelectsOnlyOneLogicalLineIncludingMarkdown() {
        val line = "## Заголовок " + "с переносом ".repeat(8) + "**текст**"
        val source = "Сверху\n$line\nСнизу"
        withField(source) { field, state, _ ->
            val layout = field.layout()
            assertTrue(layout.lineCount > 3)
            val point = layout.letter("Заголовок", 3).center
            field.performMouseInput { tripleClick(point) }
            val start = source.indexOf("##")
            assertEquals(TextRange(start, start + line.length), state.selection)
        }
    }

    @Test
    fun tripleClickSelectsOneListItemWithItsOriginalSeparator() {
        val item = "2) пункт **два**"
        val source = "1) первый\n$item\n3) третий"
        withField(source) { field, state, _ ->
            val point = field.layout().letter("пункт", 2).center
            field.performMouseInput { tripleClick(point) }
            val start = source.indexOf(item)
            assertEquals(TextRange(start, start + item.length), state.selection)
        }
    }

    @Test
    fun replacingATripleClickedContinuationKeepsItsIndent() {
        val source = "1) первый\n   продолжение\n2) второй"
        withField(source) { field, state, _ ->
            val point = field.layout().letter("продолжение", 2).center
            field.performMouseInput { tripleClick(point) }
            assertEquals(TextRange(source.indexOf("продолжение"), source.lastIndexOf('\n')), state.selection)
            field.performTextInput("замена")
            assertEquals("1) первый\n   замена\n2) второй", state.text.toString())
        }
    }

    @Test
    fun checkboxClickTogglesOnlyOneMarkerAndSupportsUndo() = withField(Tasks) { field, state, _ ->
        val point = field.layout().letter("☐", 0).center
        field.performMouseInput { click(point) }
        assertEquals(Tasks.replaceFirst("[ ]", "[x]"), state.text.toString())
        val shortcut = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
        field.performKeyInput { keyDown(shortcut); pressKey(Key.Z); keyUp(shortcut) }
        assertEquals(Tasks, state.text.toString())
        field.performKeyInput {
            keyDown(shortcut)
            keyDown(Key.ShiftLeft)
            pressKey(Key.Z)
            keyUp(Key.ShiftLeft)
            keyUp(shortcut)
        }
        assertEquals(Tasks.replaceFirst("[ ]", "[x]"), state.text.toString())
    }

    @Test
    fun checkboxDragSelectsTextWithoutToggling() = withField(Tasks) { field, state, _ ->
        val layout = field.layout()
        val start = layout.letter("☐", 0).center
        val end = layout.letter("второй", 3).center
        field.performMouseInput { moveTo(start); press(); moveTo(end); release() }
        assertEquals(Tasks, state.text.toString())
        assertTrue(!state.selection.collapsed)
    }

    @Test
    fun backwardDragKeepsItsAnchorForTheNextShiftCommand() = withField("начало конец") { field, state, _ ->
        val layout = field.layout()
        val start = layout.getCursorRect(10).center
        val end = layout.getCursorRect(2).center
        field.performMouseInput { moveTo(start); press(); moveTo(end); release() }
        assertEquals(TextRange(10, 2), state.selection)
        field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.DirectionRight); keyUp(Key.ShiftLeft) }
        assertEquals(TextRange(10, 3), state.selection)
    }

    @Test
    fun aModifiedDragThroughANestedLinkNeverOpensIt() {
        for (modifier in listOf(Key.CtrlLeft, Key.MetaLeft)) {
            val source = "1) [**подпись**]($Target) дальше"
            withField(source) { field, state, opened ->
                val layout = field.layout()
                val from = layout.letter("подпись", 1).center
                val to = layout.letter("дальше", 3).center
                field.performKeyInput { keyDown(modifier) }
                field.performMouseInput { moveTo(from); press(); moveTo(to); release() }
                field.performKeyInput { keyUp(modifier) }
                assertTrue(opened.isEmpty())
                assertTrue(!state.selection.collapsed)
                assertEquals(source, state.text.toString())
            }
        }
    }

    @Test
    fun tripleClickOnSecondWrappedRowSelectsOneLogicalLine() {
        val line = "абзац ".repeat(30)
        val source = "До\n$line\nПосле"
        withField(source) { field, state, _ ->
            val layout = field.layout()
            assertTrue(layout.lineCount >= 5)
            val point = layout.getBoundingBox(layout.getLineStart(2) + 1).center
            field.performMouseInput { tripleClick(point) }
            assertEquals(TextRange(3, 3 + line.length), state.selection)
        }
    }

    private fun TextLayoutResult.letter(word: String, index: Int) = getBoundingBox(
        layoutInput.text.text.indexOf(word).also {
            assertTrue(it >= 0, "Missing $word in ${layoutInput.text}")
        } + index,
    )

    private fun withField(
        source: String,
        touch: Boolean = false,
        verify: ComposeUiTest.(SemanticsNodeInteraction, TextFieldState, List<String>) -> Unit,
    ) = runDesktopComposeUiTest(860, 480) {
        val state = TextFieldState(source, TextRange(source.length))
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        setContent {
            HbTheme {
                CompositionLocalProvider(LocalUriHandler provides browser) {
                    AuroraMarkdownField(
                        state, {}, touch = touch, canSend = true, maxTextHeight = 360.dp, focused = true,
                        referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                        modifier = Modifier.width(460.dp),
                    )
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state, opened)
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private companion object {
        const val Target = "https://example.org/path"
        const val Link = "До [ссылка]($Target) после"
        const val Tasks = "- [ ] первый\n- [x] второй\n\nПосле"
    }
}
