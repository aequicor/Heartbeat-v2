package io.github.aequicor.heartbeat.features.mcp.domain.interactor

import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpGatewayAuditDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectGatewayDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpToolConfirmationDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpToolResourcePolicy
import io.github.aequicor.heartbeat.features.mcp.domain.exception.McpGatewayException
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayAudit
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayConnectionPolicy
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpProjectSession
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpToolConfirmationRequest
import io.github.aequicor.heartbeat.features.mcp.domain.model.canonical
import io.github.aequicor.heartbeat.features.mcp.domain.model.definitionFingerprint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.TimeSource

internal class McpProjectGatewayImpl(
    private val source: McpProjectGatewayDataSource,
    private val confirmation: McpToolConfirmationDataSource,
    private val resources: McpToolResourcePolicy,
    private val audit: McpGatewayAuditDataSource,
    private val clock: Clock = Clock.System,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : McpProjectGateway {

    override fun bind(session: McpProjectSession): McpProjectToolChannel = ProjectChannel(session)

    private inner class ProjectChannel(private val session: McpProjectSession) : McpProjectToolChannel {

        @Throwable(CancellationException::class)
        override suspend fun listTools(connectionId: String): Result<List<McpGatewayTool>> = runCatching {
            val policy = source.policy(session, connectionId)
            if (policy == null || !policy.enabled || expired(policy)) return@runCatching emptyList()
            val catalog = source.tools(session, policy)
            if (source.policy(session, connectionId) != policy || expired(policy)) return@runCatching emptyList()
            catalog.filter { tool -> availableMode(policy, tool) != McpGatewayConnectionPolicy.Mode.Denied }
        }.rethrowCancellation().mapFailure()

        @Throwable(CancellationException::class)
        override suspend fun callTool(connectionId: String, name: String, arguments: JsonObject): Result<JsonElement> {
            val start = timeSource.markNow()
            val outcome = runCatching {
                invoke(connectionId, name, arguments.canonical() as JsonObject)
            }
            try {
                return outcome.rethrowCancellation().mapFailure()
            } finally {
                audit.append(McpGatewayAudit(session, connectionId, name, decision(outcome.exceptionOrNull()), start.elapsedNow().inWholeMilliseconds))
            }
        }

        @Throwable(McpGatewayException::class, CancellationException::class)
        private suspend fun invoke(connectionId: String, name: String, arguments: JsonObject): JsonElement {
            val policy = requirePolicy(source.policy(session, connectionId))
            val tool = whileAccessValid(policy) { source.tools(session, policy) }.singleOrNull { it.name == name }
                ?: throw McpGatewayException.Denied()
            val mode = availableMode(policy, tool)
            if (mode == McpGatewayConnectionPolicy.Mode.Denied || !resources.permits(session, policy, tool, arguments)) {
                throw McpGatewayException.Denied()
            }
            if (mode == McpGatewayConnectionPolicy.Mode.Confirm) {
                if (requirePolicy(source.policy(session, connectionId)) != policy) throw McpGatewayException.Denied()
                val approved = whileAccessValid(policy) {
                    confirmation.confirm(McpToolConfirmationRequest(session, connectionId, policy.revision, tool, arguments))
                }
                if (!approved) throw McpGatewayException.Declined()
            }

            currentCoroutineContext().ensureActive()
            val current = requirePolicy(source.policy(session, connectionId))
            if (current != policy || !resources.permits(session, current, tool, arguments)) throw McpGatewayException.Denied()
            return whileAccessValid(current) { send(current, tool, arguments) }
        }

        @Throwable(McpGatewayException.Denied::class, McpGatewayException.Transport::class, CancellationException::class)
        private suspend fun send(
            policy: McpGatewayConnectionPolicy,
            tool: McpGatewayTool,
            arguments: JsonObject,
        ): JsonElement = source.sendIfCurrent(session, policy, tool, arguments) ?: throw McpGatewayException.Denied()
    }

    @Throwable(McpGatewayException::class, CancellationException::class)
    private suspend fun <T : Any> whileAccessValid(policy: McpGatewayConnectionPolicy, operation: suspend () -> T): T {
        val deadline = policy.expiresAtEpochMillis ?: return operation()
        val remainingMillis = deadline - clock.now().toEpochMilliseconds()
        if (remainingMillis <= 0) throw McpGatewayException.Expired()
        return withTimeoutOrNull(remainingMillis) { operation() } ?: throw McpGatewayException.Expired()
    }

    @Throwable(McpGatewayException.Denied::class, McpGatewayException.Expired::class)
    private fun requirePolicy(policy: McpGatewayConnectionPolicy?): McpGatewayConnectionPolicy {
        if (policy == null || !policy.enabled) throw McpGatewayException.Denied()
        if (expired(policy)) throw McpGatewayException.Expired()
        return policy
    }

    private fun expired(policy: McpGatewayConnectionPolicy): Boolean =
        policy.expiresAtEpochMillis?.let { it <= clock.now().toEpochMilliseconds() } == true

    private fun availableMode(policy: McpGatewayConnectionPolicy, tool: McpGatewayTool): McpGatewayConnectionPolicy.Mode =
        policy.permissions[tool.name]?.takeIf { it.definitionFingerprint == tool.definitionFingerprint() }?.mode
            ?: McpGatewayConnectionPolicy.Mode.Denied

    private fun decision(error: kotlin.Throwable?): McpGatewayAudit.Decision = when (error) {
        null -> McpGatewayAudit.Decision.Completed
        is McpGatewayException.Denied -> McpGatewayAudit.Decision.Denied
        is McpGatewayException.Declined -> McpGatewayAudit.Decision.Declined
        is McpGatewayException.Expired -> McpGatewayAudit.Decision.Expired
        is CancellationException -> McpGatewayAudit.Decision.Cancelled
        else -> McpGatewayAudit.Decision.Failed
    }

    private fun <T> Result<T>.mapFailure(): Result<T> = fold(
        onSuccess = { this },
        onFailure = { Result.failure(it as? McpGatewayException ?: McpGatewayException.Transport()) },
    )

    @Throwable(CancellationException::class)
    private fun <T> Result<T>.rethrowCancellation(): Result<T> {
        val failure = exceptionOrNull()
        if (failure is CancellationException) throw failure
        return this
    }
}
