package io.github.aequicor.heartbeat.core.process.windows

import io.github.aequicor.heartbeat.core.process.ManagedStdioProcess
import java.io.IOException
import java.nio.file.Path
import kotlin.Throws as Throwable
import kotlin.time.Duration

/** Owns the pinned staged image and its AppContainer for the entire child lifetime. */
internal class WindowsLocalProcess(
    private val child: WindowsSuspendedProcess,
    private val stage: WindowsStagedArtifacts,
    private val job: WindowsJobObject,
    private val profile: WindowsAppContainerProfile,
    private val project: WindowsProjectSnapshot?,
) : ManagedStdioProcess {

    val workingDirectory: Path get() = stage.directory

    val pipes: WindowsStdioPipes get() = child.pipes

    override val stdin get() = pipes.stdin

    override val stdout get() = pipes.stdout

    override val stderr get() = pipes.stderr

    private var closed = false

    @Throwable(IOException::class)
    override fun awaitExit(timeout: Duration): Boolean = try {
        child.awaitExit(timeout.inWholeMilliseconds.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
    } catch (cause: WindowsIsolationException) {
        throw IOException("Could not wait for the Windows process", cause)
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    fun resume() {
        check(!closed)
        child.resume()
    }

    @Synchronized
    @Throwable(IOException::class)
    override fun close() {
        if (closed) return
        var failure: Exception? = null
        try {
            job.close()
        } catch (cleanup: WindowsIsolationException) {
            failure = cleanup
        }
        try {
            child.close()
        } catch (cleanup: WindowsIsolationException) {
            failure?.let(cleanup::addSuppressed)
            throw IOException("Could not stop the Windows process", cleanup)
        }
        for (resource in listOfNotNull(stage, project, profile)) {
            try {
                resource.close()
            } catch (cleanup: Exception) {
                if (failure == null) failure = cleanup else failure.addSuppressed(cleanup)
            }
        }
        failure?.let { throw IOException("Could not release the Windows process resources", it) }
        closed = true
    }
}
