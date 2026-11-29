package io.github.aequicor.heartbeat.features.acp.data.api

import io.github.aequicor.heartbeat.features.acp.data.acpFailureHints
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

private val StderrPollInterval = 25.milliseconds

/** Drain stderr independently of ACP stdout. Only a known error code and exit status leave the adapter. */
internal suspend fun Process.readProbeDiagnostic(): String? {
    val prefix = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    try {
        do {
            currentCoroutineContext().ensureActive()
            val running = isAlive
            val available = minOf(errorStream.available(), buffer.size)
            if (available > 0) {
                val read = errorStream.read(buffer, 0, available)
                if (read < 0) break
                prefix.write(buffer, 0, minOf(read, buffer.size - prefix.size()))
            } else if (running) {
                delay(StderrPollInterval)
            }
        } while (running || available > 0)
    } catch (_: IOException) {
        // Some Windows pipes report that the handle is closed instead of returning EOF.
    }
    val exitCode = if (isAlive) {
        null
    } else {
        runCatching { exitValue() }
            .onFailure { failure -> System.err.println("heartbeat.acp: failed to read probe exit code: ${failure.message}") }
            .getOrNull()
    }
    return acpFailureHints(prefix.toString(Charsets.UTF_8), exitCode)
}
