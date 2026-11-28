package io.github.aequicor.heartbeat.features.mcp.data.stdio

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class McpStdioProjectSessionsImpl(
    private val application: AppCoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val timeouts: McpStdioTimeouts = McpStdioTimeouts(),
    private val startupTimeout: Duration = 30.seconds,
) : McpStdioProjectSessions {

    private val admission = Mutex()
    private val entries = ConcurrentHashMap<McpStdioProjectAccess.Key, Entry>()

    @Throwable(IOException::class, CancellationException::class)
    override suspend fun <T> use(access: McpStdioProjectAccess, operation: suspend (McpStdioConnection) -> T): T {
        if (!access.isCurrent()) throw IOException("MCP project access has ended")
        val entry = admit(access)
        if (!entry.request.tryAcquire()) throw IOException("MCP project process is busy")
        try {
            val connection = withTimeoutOrNull(startupTimeout) { entry.ready.await() }
            if (connection == null) {
                entry.owner.cancel()
                throw SocketTimeoutException("MCP project process startup timed out")
            }
            return request(access, entry, connection, operation)
        } catch (cancelled: CancellationException) {
            entry.owner.cancel()
            throw cancelled
        } finally {
            entry.request.release()
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun admit(access: McpStdioProjectAccess): Entry = admission.withLock {
        application.coroutineContext.ensureActive()
        entries[access.key]?.let { existing ->
            if (existing.revision != access.revision || existing.ended.isCompleted) {
                throw IOException("MCP project process is closing")
            }
            return@withLock existing
        }
        if (entries.size >= maxProcesses) throw IOException("MCP project process limit exceeded")
        val entry = Entry(access.revision)
        entry.owner = application.launch(start = CoroutineStart.LAZY) { ownProcess(access, entry) }
        entries[access.key] = entry
        entry.owner.invokeOnCompletion {
            entry.end(IOException("MCP project process has stopped"))
            if (!entry.cleanupUncertain) entries.remove(access.key, entry)
        }
        entry.owner.start()
        entry
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun <T> request(
        access: McpStdioProjectAccess,
        entry: Entry,
        connection: McpStdioConnection,
        operation: suspend (McpStdioConnection) -> T,
    ): T = supervisorScope {
        val work = async(start = CoroutineStart.LAZY) {
            checkAccess(access, entry, connection)
            val result = operation(connection)
            checkAccess(access, entry, connection)
            result
        }
        try {
            select<T> {
                entry.ended.onAwait { throw it }
                work.onAwait { it }
            }
        } finally {
            work.cancel()
        }
    }

    @Throwable(IOException::class, CancellationException::class)
    private suspend fun checkAccess(access: McpStdioProjectAccess, entry: Entry, connection: McpStdioConnection) {
        if (entry.ended.isCompleted || !connection.isAcceptingRequests() || !access.isCurrent()) {
            throw IOException("MCP project access has ended")
        }
    }

    private suspend fun ownProcess(access: McpStdioProjectAccess, entry: Entry) = supervisorScope {
        val process = AtomicReference<ManagedStdioProcess?>()
        val invalidated = async { access.awaitInvalidation() }
        val session = async {
            if (!access.isCurrent()) throw IOException("MCP project access has ended")
            val opened = withContext(NonCancellable) {
                withContext(ioDispatcher) { access.startProcess() }.also(process::set)
            }
            currentCoroutineContext().ensureActive()
            if (!access.isCurrent()) throw IOException("MCP project access has ended")
            McpStdioConnectionImpl.use(opened, ioDispatcher, timeouts) { connection ->
                entry.ready.complete(connection)
                connection.awaitClose()
            }
        }
        try {
            select<Unit> {
                invalidated.onAwait { throw IOException("MCP project access has ended") }
                session.onAwait { }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            entry.end(failure as? IOException ?: IOException("MCP project process failed", failure))
        } finally {
            entry.end(IOException("MCP project process has stopped"))
            invalidated.cancel()
            session.cancel()
            withContext(NonCancellable) {
                closeProcess(process.get(), entry)
                session.cancelAndJoin()
                // A cancelled startup can publish its process only after the first close attempt.
                closeProcess(process.getAndSet(null), entry)
            }
        }
    }

    private suspend fun closeProcess(process: ManagedStdioProcess?, entry: Entry) {
        if (process == null) return
        entry.cleanupUncertain = try {
            withContext(ioDispatcher) { process.close() }
            false
        } catch (_: IOException) {
            true
        }
    }

    private class Entry(val revision: Long) {

        val ready = CompletableDeferred<McpStdioConnection>()
        val ended = CompletableDeferred<IOException>()
        val request = Semaphore(1)
        lateinit var owner: Job

        @Volatile
        var cleanupUncertain = false

        fun end(failure: IOException) {
            ended.complete(failure)
            ready.completeExceptionally(failure)
        }
    }

    private companion object {

        const val maxProcesses = 16
    }
}
