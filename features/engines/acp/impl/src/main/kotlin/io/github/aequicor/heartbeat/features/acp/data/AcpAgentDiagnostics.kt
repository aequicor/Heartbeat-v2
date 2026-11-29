package io.github.aequicor.heartbeat.features.acp.data

import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val ExitPollInterval = 10.milliseconds
private val AccessError = Regex("""\b(EPERM|EACCES)\b""")
private const val TailLength = 8_192

/**
 * Collects what the agent writes to its error stream.
 *
 * The agent keeps its diagnostics there while ACP itself uses stdout, so the collector drains it
 * continuously: a full pipe would stall the agent. Only a bounded tail is retained, and that tail
 * turns a bare "disconnected" into a reason the operator can act on.
 */
internal class AcpAgentDiagnostics(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {

    @Volatile
    private var tail: String = ""

    @Volatile
    private var exitCode: Int? = null

    private var reader: Job? = null

    fun attach(process: Process) {
        reader?.cancel()
        reader = scope.launch(dispatcher) { drain(process) }
    }

    /** Wait briefly for the exit to be observed, so [summary] can name it. */
    suspend fun awaitStopped(timeout: Duration) {
        withTimeoutOrNull(timeout) {
            while (exitCode == null) delay(ExitPollInterval)
        }
    }

    /** Operator-facing sentence about why the agent stopped, or `null` when nothing is known. */
    fun summary(): String? = acpFailureHints(tail, exitCode)

    fun close() {
        reader?.cancel()
        reader = null
    }

    private fun drain(process: Process) {
        val collected = StringBuilder()
        try {
            process.errorStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                System.err.println(line)
                collected.appendLine(line)
                if (collected.length > TailLength) collected.delete(0, collected.length - TailLength)
            }
        } catch (_: IOException) {
            // A closed handle means the agent is gone; the collected tail is still worth reporting.
        }
        tail = collected.toString()
        exitCode = runCatching { if (process.isAlive) null else process.exitValue() }
            .onFailure { failure ->
                System.err.println("heartbeat.acp: failed to read agent exit code: ${failure.message}")
            }
            .getOrNull()
    }
}

/** Translate the agent's stderr into sentences that name the failure instead of repeating a stack trace. */
internal fun acpFailureHints(text: String, exitCode: Int?): String? = listOfNotNull(
    AccessError.find(text)?.value?.let { code -> "Движок сообщил об отказе в доступе ($code)." },
    exitCode?.let { code -> "Движок завершился с кодом $code." },
).takeIf { it.isNotEmpty() }?.joinToString(" ")
