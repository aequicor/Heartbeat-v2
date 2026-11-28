package io.github.aequicor.heartbeat.features.mcp.data.configuration

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

internal class JvmMcpConfigurationLockImpl(
    dataDirectory: Path,
    private val ioDispatcher: CoroutineDispatcher,
) : McpConfigurationLock {

    private val lockFile = dataDirectory.resolve("mcp-configuration.lock")

    @Throwable(McpConfigurationLockException::class, CancellationException::class)
    override suspend fun <T> withLock(action: suspend () -> T): T = withContext(ioDispatcher) {
        processLock.withLock {
            try {
                FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
                    awaitLock(channel).use { action() }
                }
            } catch (failure: IOException) {
                throw McpConfigurationLockException(failure)
            } catch (failure: SecurityException) {
                throw McpConfigurationLockException(failure)
            }
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun awaitLock(channel: FileChannel): FileLock {
        while (true) {
            channel.tryLock()?.let { return it }
            delay(25.milliseconds)
        }
    }

    private companion object {

        // Some platforms release the process's locks if another channel to the same file closes.
        val processLock = Mutex()
    }
}
