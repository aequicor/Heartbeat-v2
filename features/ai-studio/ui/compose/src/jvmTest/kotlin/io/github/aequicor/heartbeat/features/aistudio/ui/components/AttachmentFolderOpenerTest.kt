package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

internal class AttachmentFolderOpenerTest {

    @Test
    fun openingASnapshotKeepsItsBytesWhileRevealSelectsTheSource() = withTemporaryRoot { root ->
        val original = root.resolve("Вложение 100%, 1.bin")
        original.writeText("Changed original")
        val file = File(
            "binary", "snapshot.bin", "attachment", "AAH/",
            base64Encoded = true, originalUri = original.toUri().toString(),
        )

        val exported = desktopAttachmentOpenPath(root.toString(), file)
        try {
            assertNotEquals(original, exported)
            assertContentEquals(byteArrayOf(0, 1, -1), exported.readBytes())
            assertEquals("snapshot.bin", exported.fileName.toString())
            assertEquals(original, attachmentPathForReveal(root.toString(), file.originalUri, null))
        } finally {
            Files.delete(exported)
            Files.delete(exported.parent)
        }
    }

    @Test
    fun resourceLinksAndMetadataOnlyFilesUseTheExistingPath() = withTemporaryRoot { root ->
        val source = root.resolve("document.txt")
        source.writeText("On disk")
        val file = File("text", "document.txt", "text", "Initial copy", originalUri = source.toUri().toString())

        assertEquals(source, desktopAttachmentOpenPath(root.toString(), file.copy(deferredReading = true)))
        assertEquals(source, desktopAttachmentOpenPath(root.toString(), file.copy(content = "")))
    }

    @Test
    fun emptySnapshotIsExportedWithASafeTemporaryFileName() = withTemporaryRoot { root ->
        val file = File("empty", "../snapshot.bin", "attachment", "", sourceSizeBytes = 0L)
        val exported = desktopAttachmentOpenPath(root.toString(), file)
        try {
            assertEquals(0L, Files.size(exported))
            assertEquals(exported.parent, exported.normalize().parent)
            assertTrue(exported.fileName.toString().endsWith(".bin"))
            assertEquals("attachment-CON.txt", attachmentExportName(" CON.txt. "))
        } finally {
            Files.delete(exported)
            Files.delete(exported.parent)
        }
    }

    @Test
    fun directoriesOpenInPlace() = withTemporaryRoot { root ->
        val directory = Files.createDirectory(root.resolve("Existing folder"))
        val file = File("directory", "Existing folder", "folder", "", originalUri = directory.toUri().toString())

        assertEquals(directory, desktopAttachmentOpenPath(root.toString(), file))
        val selected = attachmentPathForReveal(root.toString(), file.originalUri, null, allowDirectories = true)
        assertEquals(directory, selected)
    }

    @Test
    fun managedPathsStayInsideTheAttachmentDirectory() = withTemporaryRoot { root ->
        val attachments = Files.createDirectory(root.resolve("attachments"))
        val managed = attachments.resolve("managed.txt")
        managed.writeText("Inside attachment directory")
        val outside = root.resolve("outside.txt")
        outside.writeText("Outside attachment directory")

        assertEquals(managed.toRealPath(), attachmentPathForReveal(root.toString(), null, "managed.txt"))
        assertFailsWith<IllegalArgumentException> {
            attachmentPathForReveal(root.toString(), null, "../outside.txt")
        }
        assertFailsWith<IllegalArgumentException> {
            attachmentPathForReveal(root.toString(), null, outside.toString())
        }
        if (!System.getProperty("os.name").startsWith("Windows")) {
            Files.createSymbolicLink(attachments.resolve("symlink"), outside)
            assertFailsWith<IllegalArgumentException> {
                attachmentPathForReveal(root.toString(), null, "symlink")
            }
        }
    }

    @Test
    fun linuxRevealEncodesThePathAsOneFileUri() = withTemporaryRoot { root ->
        val path = root.resolve("Quoted name's # 100%, пример.txt")
        val command = linuxAttachmentRevealCommand(Path.of("/usr/bin/gdbus"), path)
        val (method, argument, startupId) = command.takeLast(3)
        assertEquals("org.freedesktop.FileManager1.ShowItems", method)
        assertTrue(argument.startsWith("['") && argument.endsWith("']"))
        val uri = argument.substring(2, argument.length - 2)
        assertFalse('\'' in uri, "A filename quote must stay inside the URI argument")
        assertEquals(path, Path.of(URI(uri)))
        assertEquals("''", startupId)
    }

    @Test
    fun executableFilesAndShortcutsRouteToReveal() {
        val launchers = listOf("Demo.app", "Run.command", "Start.EXE", "shell.cmd", "Link.LnK", "Launcher.desktop")
        launchers.forEach { assertTrue(attachmentShouldReveal(it, null), it) }
        assertTrue(attachmentShouldReveal("extensionless", "APPLICATION/X-EXECUTABLE; charset=binary"))
        assertFalse(attachmentShouldReveal("report.pdf", "application/pdf"))
        assertFalse(attachmentShouldReveal("source.txt", "text/plain"))
    }

    @Test
    fun missingSourceReturnsFailureWithoutExportingAnEmptyFile() = withTemporaryRoot { root ->
        runBlocking {
            val missing = root.resolve("missing.txt").toUri().toString()
            val file = File("missing", "missing.txt", "text", "", originalUri = missing)
            val opener = AttachmentFolderOpenerImpl(root.toString(), Dispatchers.IO)

            assertIs<NoSuchFileException>(opener.open(file).exceptionOrNull())
            assertIs<NoSuchFileException>(opener.reveal(missing, null).exceptionOrNull())
        }
    }

    @Test
    fun associatedApplicationTakesPrecedenceOverReveal() {
        val file = Path.of("attachment.txt")
        var opened: Path? = null
        openAssociatedAttachment(file, open = { opened = it }, reveal = { error("Unexpected fallback") })
        assertEquals(file, opened)
    }

    @Test
    fun absentAssociationOrOpenerFallsBackToSelectingTheSameFile() {
        val file = Path.of("attachment.custom")
        for (failure in listOf(IOException("No associated application"), UnsupportedOperationException())) {
            var selected: Path? = null
            openAssociatedAttachment(file, open = { throw failure }, reveal = { selected = it })
            assertEquals(file, selected)
        }
    }

    @Test
    fun linuxSelectionFailureFallsBackToTheContainingFolder() {
        val folder = Path.of("parent folder")
        val file = folder.resolve("attachment.txt")
        val selected = mutableListOf<Path>()
        val opened = mutableListOf<Path>()
        revealLinuxAttachment(file, select = { selected.add(it) }, openFolder = { opened.add(it) })
        assertEquals(listOf(file), selected)
        assertTrue(opened.isEmpty())

        revealLinuxAttachment(file, select = { throw IOException("File manager unavailable") }, openFolder = {
            opened.add(it)
        })
        assertEquals(listOf(folder), opened)
    }

    @Test
    fun failedFallbackRetainsTheOriginalAssociationError() {
        val file = Path.of("attachment.txt")
        val associationFailure = IOException("No associated application")
        val revealFailure = IOException("File manager unavailable")
        val result = assertFailsWith<IOException> {
            openAssociatedAttachment(file, open = { throw associationFailure }, reveal = { throw revealFailure })
        }
        assertSame(revealFailure, result)
        assertEquals(listOf(associationFailure), result.suppressed.toList())
    }

    private fun withTemporaryRoot(test: (Path) -> Unit) {
        val root = createTempDirectory("heartbeat-attachment-opener-test")
        try {
            test(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
