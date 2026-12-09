package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageAttachment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
internal class AuroraDraftAttachmentEditorTest {

    @Test
    fun replacesTheThumbnailWithTheLoadedOriginal() = runDesktopComposeUiTest(1000, 900) {
        setContent {
            CompositionLocalProvider(LocalDraftAttachmentImageLoader provides suspendingLoader()) {
                HbTheme {
                    Box(Modifier.size(620.dp, 560.dp)) {
                        AuroraDraftAttachmentEditor(draftFile, onDismiss = {}, onSave = { _, _, _, _, _ -> })
                    }
                }
            }
        }
        awaitOriginal()
        onNodeWithText("Загружаем оригинал…").assertDoesNotExist()
    }

    @Test
    fun loadsTheOriginalForTheAddDialogThroughTheWindowOverlayHost() = runDesktopComposeUiTest(1000, 900) {
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    Column {
                        CompositionLocalProvider(LocalDraftAttachmentImageLoader provides suspendingLoader()) {
                            Box(Modifier.size(620.dp, 560.dp)) {
                                AuroraAttachmentDialog("d-1", draftFile, onAction = {})
                            }
                        }
                    }
                }
            }
        }
        awaitOriginal()
        onNodeWithText("Загружаем оригинал…").assertDoesNotExist()
    }

    @Test
    fun loadsTheOriginalThroughTheWindowOverlayHost() = runDesktopComposeUiTest(1000, 900) {
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    Column {
                        CompositionLocalProvider(LocalDraftAttachmentImageLoader provides suspendingLoader()) {
                            Box(Modifier.size(620.dp, 560.dp)) {
                                AuroraDraftAttachmentEditor(draftFile, onDismiss = {}, onSave = { _, _, _, _, _ -> })
                            }
                        }
                    }
                }
            }
        }
        awaitOriginal()
        onNodeWithText("Загружаем оригинал…").assertDoesNotExist()
    }

    @Test
    fun loadsTheOriginalForTheSecondAttachmentAtTheSameCallSite() = runDesktopComposeUiTest(1000, 900) {
        val current = mutableStateOf(draftFile)
        val second = draftFile.copy(id = "att-2", name = "clipboard-2.png")
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    Column {
                        CompositionLocalProvider(LocalDraftAttachmentImageLoader provides suspendingLoader()) {
                            Box(Modifier.size(620.dp, 560.dp)) {
                                AuroraDraftAttachmentEditor(current.value, onDismiss = {}, onSave = { _, _, _, _, _ -> })
                            }
                        }
                    }
                }
            }
        }
        awaitOriginal()
        runOnIdle { current.value = second }
        awaitOriginal()
        onNodeWithText("Загружаем оригинал…").assertDoesNotExist()
        onNodeWithText("clipboard-2.png").assertExists()
    }

    @Test
    fun loadsTheOriginalForTheSecondAttachmentWithoutTheOverlayHost() = runDesktopComposeUiTest(1000, 900) {
        val current = mutableStateOf(draftFile)
        val second = draftFile.copy(id = "att-2", name = "clipboard-2.png")
        setContent {
            CompositionLocalProvider(LocalDraftAttachmentImageLoader provides suspendingLoader()) {
                HbTheme {
                    Box(Modifier.size(620.dp, 560.dp)) {
                        AuroraDraftAttachmentEditor(current.value, onDismiss = {}, onSave = { _, _, _, _, _ -> })
                    }
                }
            }
        }
        awaitOriginal()
        runOnIdle { current.value = second }
        awaitOriginal()
        onNodeWithText("Загружаем оригинал…").assertDoesNotExist()
    }

    private fun suspendingLoader() = DraftAttachmentImageLoader { file ->
        withContext(Dispatchers.Default) {
            delay(50)
            Result.success(file.copy(content = Base64.encode(originalPng), base64Encoded = true, mimeType = "image/png"))
        }
    }

    private fun ComposeUiTest.awaitOriginal() {
        waitUntil(timeoutMillis = 5_000) {
            runCatching { onNode(hasContentDescription("Редактировать изображение")).assertExists() }.isSuccess
        }
        onNode(hasContentDescription("Редактировать изображение")).assertExists()
    }

    private val draftFile = File(
        id = "att-1", name = "clipboard-1.png", kind = "Изображение", content = "",
        image = ImageAttachment("image/png", Base64.encode(png(96, 21))),
        mimeType = "image/png", base64Encoded = false,
        managedCopyPath = "00000000-0000-0000-0000-000000000000/drafts/d-1/clipboard-1/clipboard-1.png",
        sourceSizeBytes = 9_300L,
    )

    private fun png(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) {
            for (y in 0 until height) {
                image.setRGB(x, y, if ((x + y) % 7 == 0) 0xFF203040.toInt() else 0xFFF5F3F7.toInt())
            }
        }
        ByteArrayOutputStream().use {
            check(ImageIO.write(image, "png", it))
            return it.toByteArray()
        }
    }

    private val originalPng = png(640, 143)
}
