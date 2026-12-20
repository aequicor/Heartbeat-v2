package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class AttachmentInputTest {

    private val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)

    @Test
    fun storageCopiesTextImagesAudioAndVideoIntoTheManagedDirectory() {
        val data = Files.createTempDirectory("skill-attachment-data-").toRealPath()
        val source = Files.createTempDirectory("skill-attachment-source-").toRealPath()
        try {
            val store = SkillAttachmentFiles(data)
            val text = Files.writeString(source.resolve("brief.txt"), "Привет")
            val image = Files.newOutputStream(source.resolve("design.png")).use { output ->
                assertTrue(ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", output))
                source.resolve("design.png")
            }
            val audio = Files.write(source.resolve("voice.mp3"), byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x00))
            val video = Files.write(source.resolve("clip.mp4"), byteArrayOf(0x00, 0x00, 0x00, 0x18))

            val attachedText = store.import(text.toString(), "scope")
            val attachedImage = store.import(image.toUri().toString(), "scope")
            val attachedAudio = store.import(audio.toString(), "scope")
            val attachedVideo = store.import(video.toString(), "scope")

            assertEquals("brief.txt", attachedText.name)
            assertEquals("text/plain", attachedText.mimeType)
            assertEquals("Привет", store.readBytes(attachedText)?.decodeToString())
            assertEquals("image/png", attachedImage.mimeType)
            assertNotNull(store.decodeImage(attachedImage))
            assertEquals("audio/mpeg", attachedAudio.mimeType)
            assertEquals("video/mp4", attachedVideo.mimeType)
            assertTrue(attachedText.managedPath.startsWith("skill-builder/scope/"))
            listOf(attachedText, attachedImage, attachedAudio, attachedVideo).forEach { attachment ->
                assertTrue(Files.isRegularFile(store.resolve(attachment)))
            }
        } finally {
            data.toFile().deleteRecursively()
            source.toFile().deleteRecursively()
        }
    }

    @Test
    fun clipboardImagesReceiveUniqueNamesAndCanBeDiscarded() {
        val data = Files.createTempDirectory("skill-clipboard-data-").toRealPath()
        try {
            val store = SkillAttachmentFiles(data)
            val image = BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB)
            val first = store.importClipboardImage(image, "scope")
            val second = store.importClipboardImage(image, "scope")

            assertEquals("clipboard-1.png", first.name)
            assertEquals("clipboard-2.png", second.name)
            assertEquals("image/png", first.mimeType)
            assertNotNull(store.decodeImage(first))
            assertTrue(Files.isRegularFile(store.resolve(first)))
            store.discard(first)
            assertFalse(Files.exists(store.resolve(first)))
            assertTrue(Files.isRegularFile(store.resolve(second)))
        } finally {
            data.toFile().deleteRecursively()
        }
    }

    @Test
    fun pastedFilesOpenTheConfirmationAndCallOnAdd() = runDesktopComposeUiTest(1000, 800) {
        val data = Files.createTempDirectory("skill-paste-data-").toRealPath()
        val source = Files.createTempDirectory("skill-paste-source-").toRealPath()
        val file = Files.writeString(source.resolve("brief.txt"), "Текст")
        try {
            val store = SkillAttachmentFiles(data)
            val added = mutableListOf<PromptAttachment>()
            setContent {
                HbTheme {
                    CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                        val editor = rememberAttachmentEditor(
                            dispatchers, "scope",
                            onAdd = { added += it },
                            onUpdate = {},
                        )
                        LaunchedEffect(Unit) {
                            editor.paste(transferableFiles(listOf(file.toFile())))
                        }
                        AttachmentDialog(editor, dispatchers, "Исходный промпт")
                        AttachmentStatus(editor)
                    }
                }
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("Выбран файл: brief.txt").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Добавить вложение · Исходный промпт").assertExists()
            onNodeWithText("Добавить").performClick()
            waitForIdle()

            val attachment = added.single()
            assertEquals("brief.txt", attachment.name)
            assertEquals("text/plain", attachment.mimeType)
            assertEquals("Текст", store.readBytes(attachment)?.decodeToString())
        } finally {
            data.toFile().deleteRecursively()
            source.toFile().deleteRecursively()
        }
    }

    @Test
    fun pastedClipboardImageBecomesPngAttachment() = runDesktopComposeUiTest(1000, 800) {
        val data = Files.createTempDirectory("skill-paste-image-data-").toRealPath()
        try {
            val store = SkillAttachmentFiles(data)
            val added = mutableListOf<PromptAttachment>()
            setContent {
                HbTheme {
                    CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                        val editor = rememberAttachmentEditor(
                            dispatchers, "scope",
                            onAdd = { added += it },
                            onUpdate = {},
                        )
                        LaunchedEffect(Unit) {
                            editor.paste(transferableImage(BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB)))
                        }
                        AttachmentDialog(editor, dispatchers)
                        AttachmentStatus(editor)
                    }
                }
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("Выбран файл: clipboard-1.png").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithContentDescription("Предпросмотр вложения clipboard-1.png").assertExists()
            onNodeWithText("Добавить").performClick()
            waitForIdle()

            val attachment = added.single()
            assertEquals("clipboard-1.png", attachment.name)
            assertEquals("image/png", attachment.mimeType)
            assertNotNull(store.decodeImage(attachment))
        } finally {
            data.toFile().deleteRecursively()
        }
    }

    @Test
    fun existingFileCanBeEditedAndSaved() = runDesktopComposeUiTest(1200, 900) {
        val data = Files.createTempDirectory("skill-edit-data-").toRealPath()
        try {
            val store = SkillAttachmentFiles(data)
            val added = mutableListOf<PromptAttachment>()
            val updated = mutableListOf<PromptAttachment>()
            val initial = PromptAttachment(
                id = "file",
                name = "old.txt",
                mimeType = "text/plain",
                sizeBytes = 5,
                managedPath = "skill-builder/scope/file/attachment.txt",
            ).also { attachment ->
                Files.createDirectories(store.resolve(attachment).parent)
                Files.writeString(store.resolve(attachment), "hello")
            }
            setContent {
                HbTheme {
                    CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                        val editor = rememberAttachmentEditor(
                            dispatchers, "scope",
                            onAdd = { added += it },
                            onUpdate = { updated += it },
                        )
                        FileAttachmentChips(
                            listOf(initial), store, dispatchers,
                            onEdit = editor::edit,
                            onRemove = {},
                        )
                        AttachmentDialog(editor, dispatchers, "Задача")
                    }
                }
            }

            onNodeWithContentDescription("Изменить вложение old.txt").performClick()
            onNodeWithText("Изменить вложение · Задача").assertExists()
            onNodeWithContentDescription("Имя вложения").performTextReplacement("new.txt")
            onNodeWithText("Отложенное чтение · выкл").performClick()
            onNodeWithText("Отложенное чтение · вкл").assertExists()
            onNodeWithText("Сохранить").performClick()
            waitForIdle()

            assertTrue(added.isEmpty())
            val saved = updated.single()
            assertEquals("new.txt", saved.name)
            assertTrue(saved.deferred)
        } finally {
            data.toFile().deleteRecursively()
        }
    }

    @Test
    fun wizardTaskFieldShowsImportedFilesAndForwardsEdits() = runDesktopComposeUiTest(1200, 900) {
        val data = Files.createTempDirectory("skill-inputs-data-").toRealPath()
        try {
            val store = SkillAttachmentFiles(data)
            val attachment = PromptAttachment(
                id = "file",
                name = "reference.txt",
                mimeType = "text/plain",
                sizeBytes = 5,
                managedPath = "skill-builder/scope/file/attachment.txt",
            ).also { file ->
                Files.createDirectories(store.resolve(file).parent)
                Files.writeString(store.resolve(file), "hello")
            }
            val input = Experiment(
                "project",
                engine = "test",
                prompt = "Задача",
                promptDetails = Experiment.Details(files = listOf(attachment)),
            )
            val actions = mutableListOf<SkillAction>()
            setContent {
                HbTheme {
                    CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                        SkillInputs(input, dispatchers, { actions += it }, busy = false)
                    }
                }
            }

            onNodeWithContentDescription("Изменить вложение reference.txt").performClick()
            onNodeWithText("Изменить вложение · Исходный промпт").assertExists()
            onNodeWithContentDescription("Имя вложения").performTextReplacement("renamed.txt")
            onNodeWithText("Сохранить").performClick()
            waitForIdle()

            val saved = (actions.single() as SkillAction.Edit).value
            assertEquals("renamed.txt", saved.promptDetails.files.single().name)
        } finally {
            data.toFile().deleteRecursively()
        }
    }

    private fun transferableFiles(files: List<File>) = object : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.javaFileListFlavor
        override fun getTransferData(flavor: DataFlavor): Any = files
    }

    private fun transferableImage(image: BufferedImage) = object : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor
        override fun getTransferData(flavor: DataFlavor): Any = image
    }
}
