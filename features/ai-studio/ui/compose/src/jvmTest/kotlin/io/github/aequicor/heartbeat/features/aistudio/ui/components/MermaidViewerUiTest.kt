package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
internal class MermaidViewerUiTest {

    @Test
    fun attachmentOpensMermaidEditorAndKeepsTheLastPreviewOnSyntaxError() = runDesktopComposeUiTest(1440, 900) {
        val initial = "flowchart LR\nA[Start] --> B[Done]"
        val invalid = "flowchart LR\nA["
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    val previews = remember {
                        AuroraDiagramPreviews { format, source, _, _ ->
                            check(format == "mermaid")
                            if (source == invalid) throw MermaidSyntaxException(2)
                            RenderedDiagram(ImageBitmap(120, 80), Size(120f, 80f), byteArrayOf())
                        }
                    }
                    AuroraAttachmentPreviewWindow(
                        File("flow", "flow.mmd", "Mermaid", initial), previews,
                        onSaveEditedImage = null, copyError = false, sessionId = "chat",
                        onDiagramAction = {}, onClose = {},
                    )
                }
            }
        }

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Done").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Структура").assertIsDisplayed()
        val source = onNodeWithContentDescription("Исходник Mermaid")
        source.assertTextEquals(initial)
        source.performTextReplacement(invalid)
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("Строка 2 · Ошибка синтаксиса Mermaid").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Предыдущая версия схемы").assertIsDisplayed()
        onNodeWithContentDescription("Отменить").performClick()
        source.assertTextEquals(initial)
    }
}
