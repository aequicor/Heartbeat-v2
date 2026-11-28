package io.github.aequicor.heartbeat.core.process

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.Throws as Throwable
import kotlin.time.Duration

/** Standard streams and termination of a process already started by a supervisor. */
public interface ManagedStdioProcess : AutoCloseable {

    public val stdin: OutputStream

    public val stdout: InputStream

    public val stderr: InputStream

    /** Waits at most [timeout]. Another thread can close the process during the wait. */
    @Throwable(IOException::class)
    public fun awaitExit(timeout: Duration): Boolean

    /** Stops the process and releases operations blocked on any of its streams. */
    @Throwable(IOException::class)
    override fun close()
}
