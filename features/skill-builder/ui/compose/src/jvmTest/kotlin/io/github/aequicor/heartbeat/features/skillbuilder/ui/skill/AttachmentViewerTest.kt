package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class AttachmentViewerTest {

    @Test
    fun zoomKeepsPointerAnchoredAndDragStopsAtEdges() {
        val view = PictureViewport(400, 200)
        view.resize(IntSize(200, 200))
        view.zoom(2f, Offset(150f, 100f))
        assertEquals(Offset(-50f, 0f), view.offset)
        view.pan(Offset(200f, 100f))
        assertEquals(100f, view.offset.x)
        assertEquals(0f, kotlin.math.abs(view.offset.y))
        view.zoom(0f)
        assertEquals(Offset.Zero, view.offset)
        assertEquals(1f, view.scale)
    }

    @Test
    fun originalPixelsSurviveClipboardRoundTrip() {
        val folder = Files.createTempDirectory("viewer-copy-")
        try {
            val store = SkillAttachmentFiles(folder)
            val source = BufferedImage(37, 13, BufferedImage.TYPE_INT_ARGB)
            source.setRGB(36, 12, 0xff123456.toInt())
            val file = store.importClipboardImage(source, "test")
            val clipboard = Clipboard("test")
            copyPicture(assertNotNull(store.decodeImage(file)), clipboard)
            val result = clipboard.getData(DataFlavor.imageFlavor) as BufferedImage
            assertEquals(37, result.width)
            assertEquals(13, result.height)
            assertEquals(source.getRGB(36, 12), result.getRGB(36, 12))
            assertEquals(0, result.getRGB(0, 0))
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun thumbnailAndEditorPreviewOpenViewer() = runDesktopComposeUiTest(1000, 800) {
        val folder = Files.createTempDirectory("viewer-ui-")
        try {
            val store = SkillAttachmentFiles(folder)
            val file = store.importClipboardImage(BufferedImage(80, 60, BufferedImage.TYPE_INT_ARGB), "test")
            val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)
            setContent {
                HbTheme {
                    CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                        val editor = rememberAttachmentEditor(dispatchers, "test", onAdd = {}, onUpdate = {})
                        FileAttachmentChips(listOf(file), store, dispatchers, { editor.edit(it) }, {})
                        AttachmentDialog(editor, dispatchers)
                    }
                }
            }
            fun open(label: String, escape: Boolean = false) {
                waitUntil(timeoutMillis = 5000) {
                    onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithContentDescription(label).performClick()
                onNodeWithContentDescription("Увеличить").performClick()
                onNodeWithText("125%").performClick()
                onNodeWithText("100%").assertExists()
                val close = onNodeWithContentDescription("Закрыть просмотр")
                if (escape) close.performKeyInput { pressKey(Key.Escape) } else close.performClick()
                close.assertDoesNotExist()
            }
            open("Открыть изображение ${file.name}")
            onNodeWithContentDescription("Изменить вложение ${file.name}").performClick()
            open("Предпросмотр вложения ${file.name}", escape = true)
            onNodeWithText("Сохранить").assertExists()
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}
