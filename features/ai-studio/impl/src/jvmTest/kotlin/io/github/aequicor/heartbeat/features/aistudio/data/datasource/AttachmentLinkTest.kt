package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.domain.model.FileLinkPath
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.WorkspaceFiles
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import java.nio.ByteBuffer
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AttachmentLinkTest {

    @Test
    fun resolvesRelativePathsWithSpacesEscapesLineSuffixAndAnchors() = runTest {
        withProject { directory, useCase ->
            Files.createDirectory(directory.resolve("docs"))
            val note = directory.resolve("manual + notes#.md")
            Files.writeString(note, "# Project")
            Files.writeString(directory.resolve("literal%20.txt"), "read once")

            val target = parseLink("[файл](docs/../manual%20+%20notes%23.md:18:3#L18)")
            val link = useCase.readAttachmentLink(target, ProjectId).getOrThrow()
            assertTrue(link.previewAvailable)
            assertEquals("manual + notes#.md", link.file.name)
            assertEquals("# Project", link.file.content)
            assertEquals(note.toRealPath().toUri().toASCIIString(), link.file.source?.location?.originalUri)
            assertEquals("read once", useCase.readAttachmentLink("literal%2520.txt", ProjectId).getOrThrow().file.content)
            assertEquals("# Project", useCase.readAttachmentLink("${note.toUri()}#title", null).getOrThrow().file.content)

            val windowsTarget = parseLink("""[файл](C:\Users\notes.txt:21:7)""")
            val windowsPath = FileLinkPath.withoutLocation(windowsTarget)
            assertTrue(FileLinkPath.isAbsolute(windowsPath))
            assertEquals("C:/Users/notes.txt", FileLinkPath.normalizeSeparators(FileLinkPath.decode(windowsPath)))
        }
    }

    @Test
    fun relativeProjectFilesCannotEscapeByParentSegmentsOrSymlinks() = runTest {
        withProject { directory, useCase ->
            val outside = Files.writeString(directory.parent.resolve("outside.txt"), "outside")

            assertTrue(useCase.readAttachmentLink("../outside.txt", ProjectId).isFailure)
            assertTrue(useCase.readAttachmentLink("%2e%2e%2foutside.txt", ProjectId).isFailure)
            assertTrue(useCase.readAttachmentLink("missing.txt", ProjectId).isFailure)
            assertTrue(useCase.readAttachmentLink("outside.txt", null).isFailure)

            val alias = try {
                Files.createSymbolicLink(directory.resolve("alias.txt"), outside)
            } catch (_: FileSystemException) {
                // The local Windows configuration may disallow creating symlinks.
                return@withProject
            }
            assertTrue(Files.exists(alias))
            assertTrue(useCase.readAttachmentLink(alias.fileName.toString(), ProjectId).isFailure)
        }
    }

    @Test
    fun sendsRealMetadataForExternalFilesAndReturnsFullSupportedPreviews() = runTest {
        withProject { directory, useCase ->
            val large = directory.resolve("large.pdf")
            Files.newByteChannel(large, CREATE, WRITE)
                .use { it.position(17L * 1024 * 1024).write(ByteBuffer.wrap(byteArrayOf(0))) }
            val html = "<html><p>Hello</p></html>"
            Files.writeString(directory.resolve("sample.html"), html)
            Files.write(directory.resolve("picture.png"), Base64.decode(Png))
            val folder = Files.createDirectory(directory.resolve("folder.txt"))

            val external = useCase.readAttachmentLink("large.pdf", ProjectId).getOrThrow()
            assertFalse(external.previewAvailable)
            assertEquals("large.pdf", external.file.name)
            assertEquals("", external.file.content)
            assertEquals(Files.size(large), external.file.source?.sizeBytes)
            assertEquals(large.toRealPath().toUri().toASCIIString(), external.file.source?.location?.originalUri)
            assertEquals(html, useCase.readAttachmentLink("sample.html", ProjectId).getOrThrow().file.content)
            val image = useCase.readAttachmentLink("picture.png", ProjectId).getOrThrow()
            assertTrue(image.previewAvailable)
            assertEquals("image/png", image.file.image?.mimeType)
            assertEquals(Png, image.file.content)
            val folderLink = useCase.readAttachmentLink("folder.txt", ProjectId).getOrThrow()
            assertFalse(folderLink.previewAvailable)
            assertEquals("inode/directory", folderLink.file.mimeType)
            assertEquals(folder.toRealPath().toUri().toASCIIString(), folderLink.file.source?.location?.originalUri)
        }
    }

    @Test
    fun exactCatalogPathsAndIdsDoNotFallBackToTheWrongBasename() {
        val first = File("one", "report.txt", "TXT", "first", originalUri = "file:///project/a/report.txt")
        val second = File("two", "report.txt", "TXT", "second", originalUri = "file:///project/b/report.txt")
        val catalog = WorkspaceFiles().apply { refresh(listOf(User("message", "", "", listOf(first, second)))) }

        assertEquals(second, catalog.find("two"))
        assertEquals(first, catalog.findByPath("file:///project/a/report.txt#L2"))
        assertNull(catalog.findByPath("file:///elsewhere/report.txt"))
        assertNull(catalog.findByName("report.txt"))
        assertNull(catalog.findByName("does-not-exist/report.txt"))
    }

    private suspend fun withProject(block: suspend (Path, ImportChatAttachmentUseCaseImpl) -> Unit) {
        val temporary = Files.createTempDirectory("heartbeat-link-test")
        try {
            val directory = Files.createDirectory(temporary.resolve("project root"))
            val catalog = object : StudioLocalProjectCatalog {
                override suspend fun list(): Result<List<StudioLocalProjectCatalog.LocalProject>> = Result.success(emptyList())

                override suspend fun directoryFor(projectId: String): Result<String> {
                    assertEquals(ProjectId, projectId)
                    return Result.success(directory.toString())
                }
            }
            val platform = ChatAttachmentDataSourceImpl(temporary.toString(), Dispatchers.IO)
            block(directory, ImportChatAttachmentUseCaseImpl(platform, catalog))
        } finally {
            temporary.toFile().deleteRecursively()
        }
    }

    private fun parseLink(markdown: String): String {
        val paragraph = assertIs<ReplyBlock.Paragraph>(parseReplyMarkdown(markdown).blocks.single())
        return assertNotNull(paragraph.lines.single().single().linkTarget)
    }

    private companion object {
        const val ProjectId = "test-project"
        const val Png = "iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAEklEQVR4nGP4z8DAAMIM/4EAAB/uBfsL2WiLAAAAAElFTkSuQmCC"
    }
}
