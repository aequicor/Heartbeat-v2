package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aistudio.api.StudioLocalProjectCatalog
import io.github.aequicor.heartbeat.features.aistudio.data.dao.MarkdownViewerDao
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatEntryRecord
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.MarkdownViewerException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import java.lang.reflect.Proxy
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

internal class MarkdownViewerFilesTest {

    @Test
    fun workingLinkStaysInsideTheProjectForThisSession() = runTest {
        withProject { root, work ->
            val parent = Files.writeString(work.resolve("protocol.md"), "# Protocol")
            Files.writeString(work.resolve("diagram.puml"), "@startuml\nA -> B\n@enduml")
            val outside = Files.writeString(root.resolve("outside.md"), "outside")
            val sources = sources(work)
            val location = AttachmentLocation.Original(parent.toUri().toString())

            assertEquals("diagram.puml", sources.resolveLinkedFile("current", "protocol", location, "./diagram.puml")?.file?.name)
            Files.writeString(work.resolve("QA report.pdf"), "%PDF-1.7")
            val pdf = sources.resolveLinkedFile("current", "protocol", location, "./QA%20report.pdf#page=2")
            assertEquals("QA report.pdf", pdf?.file?.name)
            assertEquals(false, pdf?.previewAvailable)
            assertNull(sources.resolveLinkedFile("current", "protocol", location, "../outside.md"))
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Files.createSymbolicLink(work.resolve("alias.md"), outside)
                assertNull(sources.resolveLinkedFile("current", "protocol", location, "alias.md"))
            }
            assertNull(sources.resolveLinkedFile("current", "protocol", location, outside.toUri().toString()))
            assertNull(sources.resolveLinkedFile("current", "protocol", location, "https://example.com/diagram.puml"))
            assertNull(sources.resolveLinkedFile("other", "protocol", location, "./diagram.puml"))
        }
    }

    @Test
    fun replaceOriginalFromTheExpectedRevisionAndDetectExternalChanges() = runTest {
        withProject { _, work ->
            val parent = Files.writeString(work.resolve("protocol.md"), "saved")
            val sources = sources(work)
            val location = AttachmentLocation.Original(parent.toUri().toString())
            val permissions = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
                .takeIf { FileSystems.getDefault().supportedFileAttributeViews().contains("posix") }
            if (permissions != null) Files.setPosixFilePermissions(parent, permissions)
            sources.saveOriginal("current", "protocol", location, "saved", "next")
            assertEquals("next", Files.readString(parent))
            if (permissions != null) assertEquals(permissions, Files.getPosixFilePermissions(parent))

            assertFailsWith<MarkdownViewerException.Conflict> {
                sources.saveOriginal("current", "protocol", location, "saved", "other")
            }
            assertEquals("next", Files.readString(parent))
        }
    }

    private fun sources(project: Path): MarkdownViewerDataSourceImpl {
        val dao = object : MarkdownViewerDao {

            override suspend fun sessionFiles(sessionId: String): List<ChatEntryRecord.Attachment> = emptyList()

            override suspend fun projectId(sessionId: String): String? = "project".takeIf { sessionId == "current" }

            override suspend fun copy(sessionId: String, id: String): ChatEntryRecord.Attachment? = error("Unexpected copy read")

            override suspend fun registerCopy(sessionId: String, file: AttachmentFile): Boolean = error("Unexpected copy write")
        }
        val history = ChatHistoryDataSource::class.java.let { type ->
            type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                error("Unexpected attachment history access: ${method.name}")
            })
        }
        val catalog = object : StudioLocalProjectCatalog {

            override suspend fun list(): Result<List<StudioLocalProjectCatalog.LocalProject>> = Result.success(emptyList())

            override suspend fun directoryFor(projectId: String): Result<String> = Result.success(project.toString())
        }
        val attachments = ChatAttachmentDataSourceImpl(project.toString(), Dispatchers.IO)
        return MarkdownViewerDataSourceImpl(dao, history, attachments, catalog, project.toString(), Dispatchers.IO, Mutex())
    }

    private suspend fun withProject(block: suspend (Path, Path) -> Unit) {
        val root = createTempDirectory("heartbeat-markdown-viewer")
        try {
            block(root, Files.createDirectory(root.resolve("project")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
