package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent.PromptFile
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forStage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class PromptAttachmentFilesTest {

    private val testThreads = SkillTestDispatchers()

    private val embeddedLimit = 1_048_576
    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x01, 0x02,
    )

    private fun withStore(
        block: suspend (Path, PromptAttachmentDataSourceImpl, (String, String, ByteArray) -> PromptAttachment) -> Unit,
    ) =
        runBlocking {
            val directory = Files.createTempDirectory("skill-attachment-").toRealPath()
            try {
                val attachments = directory.resolve("attachments").resolve("skill-builder").resolve("scope")
                Files.createDirectories(attachments)
                fun write(id: String, name: String, bytes: ByteArray): PromptAttachment {
                    val folder = attachments.resolve(id)
                    Files.createDirectories(folder)
                    val suffix = name.substringAfterLast('.', "").takeIf { it.isNotBlank() }
                    val target = folder.resolve(suffix?.let { "attachment.$it" } ?: "attachment")
                    Files.write(target, bytes)
                    return PromptAttachment(
                        id = id,
                        name = name,
                        mimeType = name.substringAfterLast('.', "").let {
                            when (it.lowercase()) {
                                "png" -> "image/png"
                                "mp3" -> "audio/mpeg"
                                "mp4" -> "video/mp4"
                                else -> "text/plain"
                            }
                        },
                        sizeBytes = bytes.size.toLong(),
                        managedPath = "skill-builder/scope/$id/${target.fileName}",
                    )
                }
                block(directory, PromptAttachmentDataSourceImpl(directory.toString(), testThreads.io), ::write)
            } finally {
                directory.toFile().deleteRecursively()
            }
        }

    @Test
    fun textImageAudioAndVideoTravelAsChatCompatiblePromptFiles() = withStore { _, source, write ->
        val text = write("note", "note.txt", "Привет, мир".encodeToByteArray())
        val image = write("image", "picture.png", png)
        val audio = write("audio", "voice.mp3", byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x00, 0x01))
        val video = write("video", "clip.mp4", byteArrayOf(0x00, 0x00, 0x00, 0x18, 0xFF.toByte(), 0x00))
        val input = Experiment(
            "project",
            prompt = "Задача",
            promptDetails = Experiment.Details(files = listOf(image, text, audio, video)),
        )
        val prompt = input.render(PromptStage.Execution)

        val files = prompt.promptFiles(input.forRole(false), ".", embedded = true, imagePrompts = true, source)

        assertEquals(
            listOf("picture.png", "note.txt", "voice.mp3", "clip.mp4"),
            files.map { (it as PromptFile.Resource).name },
        )
        val imageResource = assertIs<PromptFile.Resource>(files[0])
        assertEquals("image/png", imageResource.mimeType)
        assertContentEquals(Base64.decode((imageResource.content as PromptFile.Resource.Content.Binary).base64), png)
        val textResource = assertIs<PromptFile.Resource>(files[1])
        assertEquals("Привет, мир", (textResource.content as PromptFile.Resource.Content.Text).value)
        assertEquals("text/plain", textResource.mimeType)
        assertIs<PromptFile.Resource.Content.Binary>(assertIs<PromptFile.Resource>(files[2]).content)
        assertEquals("audio/mpeg", assertIs<PromptFile.Resource>(files[2]).mimeType)
        assertIs<PromptFile.Resource.Content.Binary>(assertIs<PromptFile.Resource>(files[3]).content)
        assertEquals("video/mp4", assertIs<PromptFile.Resource>(files[3]).mimeType)
    }

    @Test
    fun imageCapableAgentWithoutEmbeddedResourcesGetsBothTaskAndExpectedFiles() =
        withStore { _, source, write ->
            val task = write("task", "before.png", png)
            val image = write("expected", "after.png", png)
            val deferred = write("deferred", "ref.png", png).copy(deferred = true)
            val note = write("details", "details.txt", "Reference".encodeToByteArray()).copy(deferred = true)
            val input = Experiment(
                "project", prompt = "Compare",
                promptDetails = Experiment.Details(files = listOf(task)),
                expectedDetails = Experiment.Details(files = listOf(image, deferred, note)),
            )
            for (stage in listOf(PromptStage.Hypotheses, PromptStage.Refinement)) {
                val files = input.render(stage).promptFiles(
                    input.forStage(stage), ".", embedded = false, imagePrompts = true, source,
                )
                assertEquals(4, files.size)
                assertEquals(task.name, assertIs<PromptFile.Resource>(files[0]).name)
                assertEquals(image.name, assertIs<PromptFile.Resource>(files[1]).name)
                assertEquals(deferred.name, assertIs<PromptFile.ResourceLink>(files[2]).name)
                assertEquals(note.name, assertIs<PromptFile.ResourceLink>(files[3]).name)
            }
            assertEquals(listOf(task), input.render(PromptStage.Execution).attachedFiles)

            val unsupported = input.copy(
                expectedDetails = Experiment.Details(files = listOf(note.copy(deferred = false))),
            )
            val stage = PromptStage.Hypotheses
            val error = assertFailsWith<IllegalArgumentException> {
                unsupported.render(stage).promptFiles(
                    unsupported.forStage(stage), ".", embedded = false, imagePrompts = true, source,
                )
            }
            assertTrue(note.name in error.message.orEmpty())
            assertTrue("отложенное чтение" in error.message.orEmpty())
        }

    @Test
    fun deferredFilesBecomeResourceLinksWithMetadata() = withStore { _, source, write ->
        val audio = write("audio", "voice.mp3", byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x00)).copy(
            description = "Аудио-пример",
            deferred = true,
        )
        val input = Experiment("project", prompt = "Задача", promptDetails = Experiment.Details(files = listOf(audio)))
        val prompt = input.render(PromptStage.Execution)

        val files = prompt.promptFiles(input.forRole(false), ".", embedded = false, imagePrompts = false, source)

        val link = assertIs<PromptFile.ResourceLink>(files.single())
        assertEquals("voice.mp3", link.name)
        assertEquals("audio/mpeg", link.mimeType)
        assertEquals(audio.sizeBytes, link.sizeBytes)
        assertEquals("Аудио-пример", link.description)
        assertTrue(link.uri.startsWith("file:") && link.uri.endsWith("attachment.mp3"))
    }

    @Test
    fun attachmentDescriptionsAppearOnceAndLinksKeepNativeMetadata() = withStore { _, source, write ->
        val image = write("image", "screen.png", png).copy(description = "Образец экрана")
        val document = write("doc", "ref.txt", "Private contents".encodeToByteArray())
            .copy(description = "Обязательные требования", deferred = true)
        val input = Experiment(
            "project", prompt = "Review",
            promptDetails = Experiment.Details(files = listOf(image, document)),
        )
        val author = input.render(PromptStage.Hypotheses)
        val files = author.promptFiles(input.forStage(PromptStage.Hypotheses), ".", true, true, source)
        assertEquals(1, author.body.split("Образец экрана").size - 1)
        assertEquals(1, author.body.split("Обязательные требования").size - 1)
        assertTrue("Private contents" !in author.body)
        assertEquals(null, assertIs<PromptFile.Resource>(files[0]).description)
        assertEquals(document.description, assertIs<PromptFile.ResourceLink>(files[1]).description)

        val execution = input.render(PromptStage.Execution)
        val worker = execution.promptFiles(input.forRole(false), ".", true, true, source)
        assertEquals(input.prompt, execution.text)
        assertEquals(image.description, assertIs<PromptFile.Resource>(worker[0]).description)
        assertEquals(files[1], worker[1])
        val error = assertFailsWith<IllegalArgumentException> {
            execution.promptFiles(input.forRole(false), ".", true, true, source, AiEngineConnection.EMBEDDED)
        }
        assertTrue(document.name in error.message.orEmpty())
    }

    @Test
    fun embeddedResourceLimitsMatchChat() = withStore { _, source, write ->
        val large = write("large", "large.mp4", ByteArray(embeddedLimit + 1) { 0x01 })
        val input = Experiment("project", prompt = "Задача", promptDetails = Experiment.Details(files = listOf(large)))
        val prompt = input.render(PromptStage.Execution)
        val embedded = assertFailsWith<IllegalArgumentException> {
            prompt.promptFiles(input.forRole(false), ".", embedded = true, imagePrompts = true, source)
        }
        assertTrue("превышает лимит" in embedded.message.orEmpty())

        val image = write("image", "picture.png", png)
        val unsupported = input.copy(
            promptDetails = Experiment.Details(files = listOf(image)),
        ).render(PromptStage.Execution)
        assertIs<PromptFile.Resource>(
            unsupported.promptFiles(
                input.forRole(false), ".", embedded = false, imagePrompts = true, source,
            ).single(),
        )
        val rejected = assertFailsWith<IllegalArgumentException> {
            unsupported.promptFiles(input.forRole(false), ".", embedded = false, imagePrompts = false, source)
        }
        assertTrue("не поддерживает встроенные" in rejected.message.orEmpty())
    }

    @Test
    fun importedTextAttachmentsStillCheckSecrets() = withStore { _, source, write ->
        val secret = write("secret", "config.txt", "api_key=abcdefghijklmnop".encodeToByteArray())
        val input = Experiment("project", prompt = "Задача", promptDetails = Experiment.Details(files = listOf(secret)))
        val prompt = input.render(PromptStage.Execution)

        assertFailsWith<IllegalArgumentException> {
            prompt.promptFiles(input.forRole(false), ".", embedded = true, imagePrompts = true, source)
        }
    }

    @Test
    fun missingManagedFileIsReportedByName() = withStore { _, source, _ ->
        val missing = PromptAttachment(
            "missing", "image.png", "image/png", 10, "skill-builder/scope/missing/attachment.png",
        )
        val input = Experiment(
            "project",
            prompt = "Задача",
            promptDetails = Experiment.Details(files = listOf(missing)),
        )
        val prompt = input.render(PromptStage.Execution)

        val failure = assertFailsWith<IllegalArgumentException> {
            prompt.promptFiles(input.forRole(false), ".", embedded = true, imagePrompts = true, source)
        }
        assertTrue("image.png" in failure.message.orEmpty())
    }
}
