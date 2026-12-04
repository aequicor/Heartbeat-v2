package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class MarkdownViewerUiTest {

    @Test
    fun typingEnablesSaveAndTheFocusedSplitterMovesLeft() = runDesktopComposeUiTest(960, 680) {
        setContent {
            HbTheme {
                val previews = remember { AuroraDiagramPreviews() }
                val text = "# Protocol\n\nStatus pending."
                var document by remember { mutableStateOf(MarkdownViewerState.Document(text, text)) }
                val file = remember { File("protocol", "protocol.md", "Markdown", text) }
                AuroraMarkdownViewer(
                    MarkdownViewerState("chat", listOf(MarkdownViewerState.Level("level", file, document = document))),
                    previews, touch = false,
                ) { action ->
                    document = when (action) {
                        is Action.SelectMode -> document.copy(mode = action.mode)
                        is Action.Edit -> document.copy(text = action.text)
                        else -> document
                    }
                }
            }
        }

        val save = onNodeWithContentDescription("Сохранить")
        save.assertIsNotEnabled()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Protocol", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Protocol", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithContentDescription("Исходный код").performClick()
        onNode(hasSetTextAction()).assertIsFocused().performTextReplacement("# Protocol\n\nStatus ready.")
        save.assertIsEnabled()

        onNodeWithContentDescription("Смешанный режим").performClick()
        val splitter = onNodeWithContentDescription("Ширина исходника и предпросмотра")
        onNode(hasSetTextAction()).assertIsFocused().performKeyInput { pressKey(Key.Tab) }
        splitter.assertIsFocused()
        onNode(hasSetTextAction()).assertTextEquals("# Protocol\n\nStatus ready.")
        val left = splitter.fetchSemanticsNode().boundsInRoot.left
        splitter.performKeyInput { pressKey(Key.DirectionLeft) }
        assertTrue(splitter.fetchSemanticsNode().boundsInRoot.left < left)
    }

    @Test
    fun closingLinkedMarkdownRestoresFocusAndSplitWidth() = runDesktopComposeUiTest(960, 680) {
        val parentText = "# Parent\n\nSee [linked notes](./child.md)."
        val childText = "# Child"
        val child = File("child", "child.md", "Markdown", childText)
        val parent = MarkdownViewerState.Level(
            "parent", File("parent", "parent.md", "Markdown", parentText),
            document = MarkdownViewerState.Document(
                parentText, parentText, mode = MarkdownViewerState.Mode.Split,
                links = mapOf("./child.md" to MarkdownViewerState.LinkedFile(child, previewAvailable = true)),
            ),
        )
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    val previews = remember { AuroraDiagramPreviews() }
                    var levels by remember { mutableStateOf(listOf(parent)) }
                    AuroraMarkdownViewer(MarkdownViewerState("chat", levels), previews, touch = false) { action ->
                        when (action) {
                            is Action.OpenLink -> levels = levels + MarkdownViewerState.Level(
                                "child", child, openedBy = action.opener,
                                document = MarkdownViewerState.Document(childText, childText),
                            )
                            is Action.CloseTop -> if (levels.size > 1) levels = levels.dropLast(1)
                            else -> Unit
                        }
                    }
                }
            }
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithContentDescription("linked notes").fetchSemanticsNodes().isNotEmpty()
        }
        val splitter = onNodeWithContentDescription("Ширина исходника и предпросмотра")
        val initialLeft = splitter.fetchSemanticsNode().boundsInRoot.left
        onNode(hasSetTextAction()).assertIsFocused().performKeyInput { pressKey(Key.Tab) }
        splitter.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
        val resizedLeft = splitter.fetchSemanticsNode().boundsInRoot.left
        assertTrue(resizedLeft < initialLeft)
        onNodeWithContentDescription("linked notes").performClick()
        onNodeWithText("child.md").assertIsDisplayed()
        onNodeWithContentDescription("Закрыть просмотр").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithContentDescription("linked notes").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("linked notes").assertIsFocused()
        assertEquals(resizedLeft, splitter.fetchSemanticsNode().boundsInRoot.left)
    }
}
