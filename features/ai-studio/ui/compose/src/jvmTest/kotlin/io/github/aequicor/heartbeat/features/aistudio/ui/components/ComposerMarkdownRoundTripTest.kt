package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerMarkdownRoundTripTest {
    @Test
    fun bold() = verify("**жирный**", "жирный")

    @Test
    fun italic() = verify("*курсив*", "курсив")

    @Test
    fun simple() = verify("сайт", "сайт")

    @Test
    fun linkedMiddle() = verify("До [сайт](https://example.org) после", "сайт", expected = "[сайт](https://example.org)")

    @Test
    fun link() = verify("[сайт](https://example.org/path?x=1)", "сайт")

    @Test
    fun inlineCode() = verify("`val x = 1`", "val x = 1")

    @Test
    fun codeBlock() = verify("```kotlin\nval a = 1\n\nprintln(a)\n```", "val a = 1\n\nprintln(a)")

    @Test
    fun oneLineCodeBlock() = verify("```kt\nval x = 1\n```", "val x = 1")

    @Test
    fun mixedMessage() {
        val source = "**Начало** и *курсив* [сайт](https://example.org) `код`\n" +
            "1) **первый**\n2) *второй*\n\n```kotlin\nval x = 1\nprintln(x)\n```\n\n~~Конец~~"
        verify(source, "Начало и курсив сайт код", "Конец")
    }

    @Test
    fun textEndingInAFence() = verify("До\n```kt\nx\ny\n```", "До", "x\ny")

    @Test
    fun partialBoldDoesNotIncludeUnselectedLetters() =
        verify("**привет**", "привет", expected = "**рив**", from = 1, to = 4)

    @Test
    fun partialLinkKeepsTheDestinationAndOnlyTheSelectedLabel() =
        verify("[пример](https://example.org)", "пример", expected = "[рим](https://example.org)", from = 1, to = 4)

    @Test
    fun partialItalicAndCodeKeepTheirDelimiters() {
        verify("_пример_", "пример", expected = "_рим_", from = 1, to = 4)
        verify("`пример`", "пример", expected = "`рим`", from = 1, to = 4)
    }

    @Test
    fun fullHeadingKeepsLevelAndEmphasis() = verify("## **Раздел**", "Раздел")

    @Test
    fun quotedParagraphKeepsItsPrefix() = verify("> Цитата", "Цитата")

    @Test
    fun nestedEmphasisInLink() = verify("[**сборка**](https://example.org)", "сборка")

    @Test
    fun selectionEndingInTheMiddleOfCodeClosesItsFence() =
        verify("До\n```kt\nabc\ndef\n```", "До", "abc\ndef", "До\n```kt\nabc\nd\n```", to = 5)

    @Test
    fun selectionBeginningInTheMiddleOfCodeOpensItsFence() =
        verify("```kt\nabc\ndef\n```\nПосле", "abc\ndef", "После", "```kt\nbc\ndef\n```\nПосле", from = 1)

    @Test
    fun selectingTheSecondOccurrenceDoesNotCopyTheFirstStyle() =
        verify("**раз** и *раз*", "раз и раз", expected = "*раз*", from = 6, to = 9)

    @Test
    fun inlineCodeWithInternalBacktick() = verify("``a`b``", "a`b")

    private fun verify(
        source: String,
        first: String,
        last: String = first,
        expected: String = source,
        from: Int = 0,
        to: Int = last.length,
    ) = runDesktopComposeUiTest(1050, 800) {
        val draft = TextFieldState()
        val paste = mutableStateOf(false)
        var copied: ClipEntry? = null
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = copied

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry
            }
        }
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri) }
        }
        val user = User("test", "12:45", source)
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard, LocalUriHandler provides browser) {
                HbTheme {
                    RoundTripContent(paste.value, draft, user)
                }
            }
        }
        waitUntil(timeoutMillis = 3000) {
            onAllNodesWithText(last, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        fun point(text: String, offset: Int): androidx.compose.ui.geometry.Offset {
            val node = onNodeWithText(text, substring = true, useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            val layout = layouts.single()
            return node.fetchSemanticsNode().boundsInRoot.topLeft +
                layout.getCursorRect(layout.layoutInput.text.text.indexOf(text) + offset).center
        }
        val start = point(first, from)
        val end = point(last, to)
        onRoot().performMouseInput {
            moveTo(start)
            press()
            moveTo((start + end) / 2f)
            moveTo(end)
            release()
        }
        waitForIdle()
        assertTrue(opened.isEmpty())
        val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
        onRoot().performKeyInput { keyDown(modifier); pressKey(Key.C); keyUp(modifier) }
        waitUntil(timeoutMillis = 3000) { copied != null }
        val data = assertNotNull(copied?.asAwtTransferable)
        val mime = data.transferDataFlavors.firstOrNull { it.isMimeTypeEqual("text/markdown") }
        val raw = mime?.let { data.getTransferData(it) }
        val shortcut = TextFieldValue().pasteFromClipboard(data, plain = false)?.text
        if (source.startsWith("[сайт]")) {
            onRoot().performMouseInput { advanceEventTime(700); click((start + end) / 2f) }
            waitForIdle()
            assertEquals(listOf("https://example.org/path?x=1"), opened)
        }
        paste.value = true
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.performSemanticsAction(SemanticsActions.PasteText) { assertTrue(it()) }
        waitUntil(timeoutMillis = 3000) { draft.text.isNotEmpty() }
        val details = "md=$raw shortcut=$shortcut menu=${draft.text}"
        assertEquals(expected, raw, details)
        assertEquals(expected, shortcut, details)
        assertEquals(expected, draft.text.toString(), details)
        assertEquals(TextRange(expected.length), draft.selection)
    }
}

@Composable
private fun RoundTripContent(paste: Boolean, draft: TextFieldState, user: User) {
    if (paste) {
        AuroraMarkdownField(
            draft, {}, touch = false, canSend = true, maxTextHeight = 500.dp, focused = true,
            referenceDraftId = "target", referenceProjectId = null, references = null,
            onAction = {}, modifier = Modifier.width(700.dp),
        )
    } else {
        val selection = rememberSelectionState()
        val ref = AuroraReferenceSelection(user.id, AuroraReferenceSelection.Kind.Message)
        val row = remember { AuroraReferenceRow(ref, selection) }
        CompositionLocalProvider(LocalAuroraReferenceRow provides row) {
            AuroraReferenceRegion(ref, user.text, selection) {
                AuroraUserBubble(user, false, {}, selection)
            }
        }
    }
}
