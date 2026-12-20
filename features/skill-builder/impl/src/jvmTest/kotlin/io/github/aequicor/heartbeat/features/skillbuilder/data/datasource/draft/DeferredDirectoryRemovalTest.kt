package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft

import java.nio.file.FileSystemException
import java.nio.file.Files
import java.util.concurrent.Executor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DeferredDirectoryRemovalTest {

    @Test
    fun deferredRetryNeverWalksNewContentsOrDeletesAReplacementDirectory() {
        val root = Files.createTempDirectory("draft-deferred-")
        var original = true
        val removal = DeferredDirectoryRemoval(root, Executor { it.run() }) { original }
        try {
            val foreign = Files.writeString(root.resolve("later.txt"), "keep")
            removal.retry { error("Unexpected retry") }
            assertEquals("keep", Files.readString(foreign))
            Files.delete(foreign)
            original = false
            removal.retry { error("Unexpected retry") }
            assertTrue(Files.isDirectory(root))
            original = true
            removal.retry { error("Unexpected retry") }
            assertFalse(Files.exists(root))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun errorsOnFilesAndNonemptyFoldersRemainVisible() {
        val root = Files.createTempDirectory("draft-locked-file-")
        try {
            val removal = DeferredDirectoryRemoval(root, Executor { it.run() }) { true }
            val child = Files.writeString(root.resolve("file"), "keep")
            for (path in listOf(child, root)) {
                val locked = FileSystemException(path.toString())
                val failure = assertFailsWith<FileSystemException> { removal.remove { throw locked } }
                assertSame(locked, failure)
            }
            assertTrue(Files.exists(child))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun cleanupDoesNotReplaceAnOriginalExceptionOrCancellation() {
        for (cause in listOf(IllegalStateException("turn failed"), CancellationException("stopped"))) {
            val cleanup = FileSystemException("scratch")
            val result = Result.failure<String>(cause)
            val actual = assertFailsWith<IllegalStateException> {
                result.afterCleanup(Result.failure(cleanup))
            }
            assertSame(cause, actual)
            assertSame(cleanup, actual.suppressed.single())
        }
    }
}
