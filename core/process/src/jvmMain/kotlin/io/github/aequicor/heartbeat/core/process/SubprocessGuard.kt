package io.github.aequicor.heartbeat.core.process

import com.sun.jna.Platform
import io.github.aequicor.heartbeat.core.process.windows.WindowsIsolationException
import io.github.aequicor.heartbeat.core.process.windows.WindowsJobObject

/** Guarantees that subprocesses started by the application end together with it. */
public object SubprocessGuard {

    private var killOnExitJob: WindowsJobObject? = null

    /**
     * Hands the process tree to the operating system: the job handle closes when this process ends, and
     * a job created with `KILL_ON_JOB_CLOSE` takes every member process with it. A shutdown hook cannot
     * replace this — it does not run when the process crashes or is killed, which is how an orphaned
     * `cef_server.exe` kept the packaged application directory locked.
     *
     * Call this before the first subprocess is started: job membership is fixed when a process is
     * created. The job handle stays open for the whole lifetime of the process — closing it ends the
     * tree immediately.
     *
     * Returns null when the guarantee is in effect, otherwise the reason it is unavailable.
     */
    public fun installKillOnExit(): String? = when {
        killOnExitJob != null -> null
        !Platform.isWindows() -> "kill-on-exit job requires Windows"
        else -> attachKillOnExitJob()
    }

    private fun attachKillOnExitJob(): String? = try {
        val job = WindowsJobObject.createKillOnExit()
        job.attachToCurrentProcess()
        killOnExitJob = job
        null
    } catch (failure: WindowsIsolationException) {
        failure.message
    } catch (failure: LinkageError) {
        "kernel32 job functions are unavailable: ${failure.message}"
    }

    /**
     * Forcefully ends the subprocesses that are still running and returns how many were stopped. Nothing
     * here waits for an orderly exit, so the call is safe inside a shutdown hook on a platform without a
     * kill-on-exit job.
     */
    public fun forceStopRemaining(): Int {
        val children = ProcessHandle.current().descendants().use { it.toList() }
        children.forEach(ProcessHandle::destroyForcibly)
        return children.size
    }
}
