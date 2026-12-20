package io.github.aequicor.heartbeat.features.acp.data.api

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.SessionId
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeApi
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeException
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeException.Stage
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeResult
import io.github.aequicor.heartbeat.features.acp.api.ProbeCleanup
import io.github.aequicor.heartbeat.features.acp.data.AcpConnection
import io.github.aequicor.heartbeat.features.acp.data.acpProcessBuilder
import io.github.aequicor.heartbeat.features.acp.data.terminateTree
import io.github.aequicor.heartbeat.features.acp.data.withinRequestTimeout
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val DiagnosticWait = 250.milliseconds
private val CleanupTimeout = 3.seconds

@OptIn(UnstableApi::class)
@ContributesBinding(AppScope::class)
public class AcpProbeApiImpl(@Named("io") private val ioDispatcher: CoroutineDispatcher) : AcpProbeApi {

    @Throwable(AcpProbeException::class, CancellationException::class)
    override suspend fun initialize(command: String, arguments: List<String>, environment: Map<String, String>): Int =
        probe(command, arguments, environment) { active -> active.agent.protocolVersion }

    @Throwable(AcpProbeException::class, CancellationException::class)
    override suspend fun discoverSettings(
        command: String,
        arguments: List<String>,
        environment: Map<String, String>,
        workingDirectory: String,
    ): AcpProbeResult = probe(command, arguments, environment, workingDirectory) { active ->
        var id: SessionId? = null
        var cleanup = ProbeCleanup.Unsupported
        val settings = try {
            withinRequestTimeout { active.probeSession(workingDirectory) { id = it } }
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            throw AcpProbeException(Stage.NewSession, "Не получены настройки пробной сессии ACP", failure)
        } finally {
            id?.let { cleanup = active.cleanupProbe(it) }
        }
        AcpProbeResult(settings, cleanup)
    }

    private suspend fun AcpConnection.cleanupProbe(id: SessionId): ProbeCleanup = withContext(NonCancellable) {
        try {
            when (withTimeoutOrNull(CleanupTimeout) { deleteProbeSession(id) }) {
                true -> ProbeCleanup.Deleted
                false -> ProbeCleanup.Unsupported
                null -> ProbeCleanup.Failed
            }
        } catch (_: Exception) {
            ProbeCleanup.Failed
        }
    }

    @Suppress("TooGenericExceptionCaught") // Preserve the stage and report sanitized diagnostics.
    private suspend fun <T> probe(
        command: String,
        arguments: List<String>,
        environment: Map<String, String>,
        directory: String? = null,
        call: suspend (AcpConnection) -> T,
    ): T = withContext(ioDispatcher) {
        if (directory != null) {
            try {
                val path = Path.of(directory)
                require(path.isAbsolute && Files.isDirectory(path))
            } catch (failure: Exception) {
                throw AcpProbeException(Stage.Directory, "Каталог проекта недоступен", failure)
            }
        }
        val process = try {
            acpProcessBuilder(listOf(command) + arguments, environment, ProcessBuilder.Redirect.PIPE).start()
        } catch (failure: Exception) {
            throw AcpProbeException(Stage.Launch, "Не удалось запустить программу ACP", failure)
        }
        // The probe owns the connection until its bounded cleanup completes, including caller cancellation.
        val connectionScope = CoroutineScope(coroutineContext.minusKey(Job) + SupervisorJob())
        var connection: AcpConnection? = null
        val diagnostic = connectionScope.async { process.readProbeDiagnostic() }
        try {
            val active = try {
                val initialized = AcpConnection(process, connectionScope, ioDispatcher)
                connection = initialized
                withinRequestTimeout { initialized.initialize(supportsBooleanConfigOptions = directory != null) }
                initialized
            } catch (failure: Exception) {
                // The SDK also cancels a pending request when the agent closes its output.
                currentCoroutineContext().ensureActive()
                val message = withTimeoutOrNull(DiagnosticWait) { diagnostic.await() }
                    ?: "Не получен совместимый ответ ACP initialize"
                throw AcpProbeException(Stage.Initialize, message, failure)
            }
            call(active)
        } finally {
            try {
                if (connection == null) process.terminateTree() else connection.close()
            } finally {
                connectionScope.cancel()
            }
        }
    }
}
