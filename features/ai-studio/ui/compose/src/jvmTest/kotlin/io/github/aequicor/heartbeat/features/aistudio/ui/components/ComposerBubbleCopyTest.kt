package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import java.awt.datatransfer.DataFlavor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerBubbleCopyTest {
    @Test
    fun copyingFromIntroThroughFourthItemKeepsMarkersWithoutTheEmptyFifth() {
        val intro = "Приветики)\nСамый лучший день, наступил вчера, делать было лень:"
        val selected = "$intro\n1) Пробыл до утра\n2) Но настанет день\n3) и вернётся вность\n4) вавыаы"
        copy("$selected\n5) ", intro, "вавыаы", selected)
    }

    @Test
    fun copyingAcrossNestedRowsPreservesTheirSourceIndent() {
        val list = "1. План\n   а) первый\n   б) второй\n2. Итог"
        copy(list, "План", "Итог", list)
    }

    @Test
    fun copyingPartOfTheBodyDoesNotAddANumber() {
        copy("1) АБВГДЕЖЗ", "АБВГДЕЖЗ", "АБВГДЕЖЗ", "АБВГ", half = true)
    }

    @Test
    fun visibleBulletsAndTaskFlagsPasteAsSourcePrefixes() {
        val source = "- [x] сделано\n- [ ] осталось"
        copy(source, "сделано", "осталось", source)
    }

    private fun copy(
        source: String, first: String, last: String, expected: String, half: Boolean = false,
    ) = runDesktopComposeUiTest(1100, 700) {
        val paste = mutableStateOf(false)
        val draft = TextFieldState()
        var copied: String? = null
        val clipboard = object : Clipboard {
            override suspend fun getClipEntry(): ClipEntry? = copied?.let(::draftClipEntry)

            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                copied = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as? String
            }
        }
        val user = User("sample", "12:45", source)
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                HbTheme {
                    if (paste.value) {
                        AuroraMarkdownField(
                            draft, {}, touch = false, canSend = true, maxTextHeight = 400.dp, focused = true,
                            referenceDraftId = "next", referenceProjectId = null, references = null,
                            onAction = {}, modifier = Modifier.width(700.dp),
                        )
                    } else AuroraUserBubble(user, false, {}, rememberSelectionState())
                }
            }
        }
        waitUntil(timeoutMillis = 3000) {
            onAllNodesWithText(last, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val start = onNodeWithText(first, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val end = onNodeWithText(last, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val target = if (half) {
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            onNodeWithText(last, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(results))
            }
            end.topLeft + results.single().getCursorRect(4).center
        } else end.centerRight
        onRoot().performMouseInput {
            moveTo(start.topLeft.copy(y = start.top + 6f))
            press()
            moveTo(target)
            release()
        }
        val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft
        onRoot().performKeyInput { keyDown(modifier); pressKey(Key.C); keyUp(modifier) }
        waitUntil(timeoutMillis = 3000) { copied != null }
        assertEquals(expected, copied)
        paste.value = true
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.performSemanticsAction(SemanticsActions.PasteText) { assertTrue(it()) }
        waitUntil(timeoutMillis = 3000) { draft.text.isNotEmpty() }
        assertEquals(expected, draft.text.toString())
        assertEquals(TextRange(expected.length), draft.selection)
    }
}
