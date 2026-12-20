package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft

import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Windows may return a sharing violation while a child is exiting. Defer only the last, empty
 * directory. Never repeat recursive deletion: the original path may have been reused.
 */
internal class DeferredDirectoryRemoval(
    private val root: Path,
    private val executor: Executor,
    private val sameDirectory: () -> Boolean,
) {

    fun remove(deleteTree: () -> Unit) {
        if (!sameDirectory()) return
        try {
            deleteTree()
        } catch (failure: FileSystemException) {
            if (failure.file != root.toString() || !emptyOriginal()) throw failure
            schedule(0)
        }
    }

    private fun emptyOriginal(): Boolean =
        sameDirectory() && Files.newDirectoryStream(root).use { !it.iterator().hasNext() }

    private fun schedule(attempt: Int) {
        if (attempt == RetryMillis.size) {
            System.err.println("heartbeat.skill: временная папка всё ещё занята: ${root.fileName}")
            return
        }
        CompletableFuture.delayedExecutor(RetryMillis[attempt], TimeUnit.MILLISECONDS, executor).execute {
            retry { schedule(attempt + 1) }
        }
    }

    internal fun retry(later: () -> Unit) {
        try {
            if (emptyOriginal()) Files.deleteIfExists(root)
        } catch (_: IOException) {
            later()
        }
    }

    private companion object {
        val RetryMillis = longArrayOf(50, 150, 400, 1_000, 3_000, 10_000, 30_000, 60_000, 120_000)
    }
}
