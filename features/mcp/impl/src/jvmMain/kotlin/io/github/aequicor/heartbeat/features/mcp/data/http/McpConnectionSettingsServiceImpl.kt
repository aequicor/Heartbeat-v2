package io.github.aequicor.heartbeat.features.mcp.data.http

import io.github.aequicor.heartbeat.features.mcp.data.protocol.McpWireTool
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionCheck
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsException
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsService
import io.github.aequicor.heartbeat.features.mcp.api.McpHttpConnectionDraft
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.entity.McpConfigurationRecord
import io.github.aequicor.heartbeat.features.mcp.data.gateway.McpDelegatedLaunchParameters
import io.github.aequicor.heartbeat.features.mcp.domain.model.McpGatewayTool
import io.github.aequicor.heartbeat.features.mcp.domain.model.definitionFingerprint
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.uuid.Uuid

internal class McpConnectionSettingsServiceImpl(
    private val storage: McpConfigurationStorage,
    private val probe: McpHttpConnectionProbe,
    private val saver: McpHttpConnectionSaver,
    private val clock: Clock = Clock.System,
) : McpConnectionSettingsService {

    private val restorer = McpHttpConnectionRestorerImpl(storage)

    override fun newId(): String = storage.newConnectionId()

    @Throwable(CancellationException::class)
    override suspend fun list(): Result<List<McpConnectionSettings>> = attempt {
        storage.listIds().mapNotNull { storage.find(it)?.toSettings() }
    }

    @Throwable(CancellationException::class)
    override suspend fun load(id: String): Result<McpConnectionSettings?> = attempt { storage.find(id)?.toSettings() }

    @Throwable(CancellationException::class)
    override suspend fun verify(draft: McpHttpConnectionDraft): Result<McpConnectionCheck.Outcome> = attempt {
        val current = storage.find(draft.id)
        if (current?.revision != draft.expectedRevision) throw McpConnectionSettingsException.Stale()
        val destination = McpHttpDestination.parse(draft.endpoint.trim(), draft.allowLocalAddresses)
        val names = draft.headers.map { it.name.lowercase() }
        if (names.any { it.isBlank() } || names.toSet().size != names.size) throw McpConnectionSettingsException.InvalidSettings()
        val saved = current?.toSettings()
        val sameDestination = saved?.transport == McpConnectionSettings.Transport.Http &&
            saved.endpoint == destination.url.toString() &&
            saved.allowLocalAddresses == draft.allowLocalAddresses
        val useSaved = sameDestination &&
            saved.headerNames.map(String::lowercase).toSet() == names.toSet() &&
            draft.headers.all { it.value == null }
        val checked = if (useSaved) {
            probe.inspectSaved(checkNotNull(current)) ?: throw McpConnectionSettingsException.Stale()
        } else {
            val savedHeaders = if (draft.headers.any { it.value == null }) {
                if (!sameDestination) throw McpConnectionSettingsException.InvalidSettings()
                restorer.restore(current)?.headers?.mapKeys { it.key.lowercase() }
                    ?: throw McpConnectionSettingsException.Stale()
            } else {
                emptyMap()
            }
            val headers = draft.headers.associate { header ->
                val value = header.value ?: savedHeaders[header.name.lowercase()]
                    ?: throw McpConnectionSettingsException.InvalidSettings()
                header.name to value
            }
            probe.inspect(draft.id, draft.expectedRevision, destination.url.toString(), draft.allowLocalAddresses, headers)
        }
        checked.outcome(useSaved)
    }

    @Throwable(CancellationException::class)
    override suspend fun authorize(check: McpConnectionCheck): Result<McpConnectionCheck.Outcome.Verified> = attempt {
        val state = check as? Authorization ?: throw McpConnectionSettingsException.InvalidSettings()
        val pending = state.pending
        if (storage.find(pending.connectionId)?.revision != pending.expectedRevision) throw McpConnectionSettingsException.Stale()
        probe.authorize(pending).verified(useSaved = false)
    }

    @Throwable(CancellationException::class)
    override suspend fun save(
        check: McpConnectionCheck,
        name: String,
        duration: McpConnectionSettings.Duration,
        projects: List<McpConnectionSettings.ProjectAccess>,
        renewExpiredAccess: Boolean,
    ): Result<McpConnectionSettings> = attempt {
        val verified = check as? Verified ?: throw McpConnectionSettingsException.InvalidSettings()
        val checked = verified.ready
        val current = storage.find(checked.connectionId)
        if (current?.revision != checked.expectedRevision) throw McpConnectionSettingsException.Stale()
        val normalizedName = name.trim().takeIf { it.isNotEmpty() } ?: throw McpConnectionSettingsException.InvalidSettings()
        val projectIds = projects.map { access -> Uuid.parseOrNull(access.projectId) }
        if (projectIds.any { it == null || it == Uuid.NIL } || projectIds.toSet().size != projects.size) {
            throw McpConnectionSettingsException.InvalidSettings()
        }
        val definitions = checked.tools.associate { it.descriptor.name to it.fingerprint() }
        val access = projects.mapIndexed { index, project ->
            if (project.permissions.map { it.name }.toSet().size != project.permissions.size) {
                throw McpConnectionSettingsException.InvalidSettings()
            }
            val permissions = project.permissions.map { permission ->
                if (definitions[permission.name] != permission.fingerprint) throw McpConnectionSettingsException.Stale()
                McpConfigurationRecord.ToolPermission(permission.name, permission.mode.name.lowercase(), permission.fingerprint)
            }
            McpConfigurationRecord.ProjectAccess(checkNotNull(projectIds[index]).toString(), "{}", permissions)
        }
        val now = clock.now().toEpochMilliseconds()
        val keepDeadline = current != null && current.accessEnabled && verified.useSaved &&
            current.durationSeconds == duration.seconds &&
            !(renewExpiredAccess && current.expiresAtEpochMillis?.let { it <= now } == true)
        val deadline = if (keepDeadline) current.expiresAtEpochMillis else null
        val expiresAtCommit = duration.seconds?.takeUnless { keepDeadline }?.let { seconds ->
            { clock.now().toEpochMilliseconds() + seconds * 1000 }
        }
        val record = McpConfigurationRecord(
            checked.connectionId, normalizedName, "http", current?.parametersJson.orEmpty(),
            duration.seconds, deadline, true, checked.expectedRevision, access, emptyMap(),
        )
        val revision = if (verified.useSaved) {
            storage.save(record, emptyMap(), expiresAtCommit)
        } else {
            saver.save(record, checked, expiresAtCommit)
        }
        val saved = storage.find(record.id)
        if (revision == null || saved?.revision != revision) throw McpConnectionSettingsException.Stale()
        saved.toSettings()
    }

    @Throwable(CancellationException::class)
    override suspend fun revoke(id: String, revision: Long): Result<Unit> = attempt {
        val current = storage.find(id)?.takeIf { it.revision == revision } ?: throw McpConnectionSettingsException.Stale()
        if (storage.save(current.copy(accessEnabled = false, expiresAtEpochMillis = null), emptyMap()) == null) {
            throw McpConnectionSettingsException.Stale()
        }
    }

    private fun McpHttpConnectionCheck.outcome(useSaved: Boolean): McpConnectionCheck.Outcome = when (this) {
        is McpHttpConnectionCheck.Ready -> verified(useSaved)
        is McpHttpConnectionCheck.NeedsAuthorization -> McpConnectionCheck.Outcome.AuthorizationRequired(Authorization(this))
    }

    private fun McpHttpConnectionCheck.Ready.verified(useSaved: Boolean): McpConnectionCheck.Outcome.Verified =
        McpConnectionCheck.Outcome.Verified(
            Verified(this, useSaved),
            tools.map { McpConnectionCheck.Tool(it.descriptor.name, it.descriptor.description, it.fingerprint()) },
        )

    private fun McpWireTool.fingerprint(): String =
        McpGatewayTool(descriptor.name, descriptor.description, inputSchema).definitionFingerprint()

    private fun McpConfigurationRecord.toSettings(): McpConnectionSettings {
        val isHttp = transport == "http"
        val parameters = if (isHttp) McpHttpReply.decodeJson(parametersJson.encodeToByteArray()) else null
        val projectAccess = projects.map { project ->
            McpConnectionSettings.ProjectAccess(project.projectId, project.tools.map { tool ->
                val mode = when (tool.mode) {
                    "confirm" -> McpConnectionSettings.Mode.Confirm
                    "allowed" -> McpConnectionSettings.Mode.Allowed
                    else -> McpConnectionSettings.Mode.Denied
                }
                McpConnectionSettings.ToolPermission(tool.name, tool.definitionFingerprint, mode)
            })
        }
        return McpConnectionSettings(
            id, checkNotNull(revision), name,
            when (transport) {
                "http" -> McpConnectionSettings.Transport.Http
                "agent" -> McpConnectionSettings.Transport.Agent
                else -> McpConnectionSettings.Transport.Stdio
            },
            (parameters?.get("endpoint") as? JsonPrimitive)?.content,
            (parameters?.get("allowLocalAddresses") as? JsonPrimitive)?.booleanOrNull == true,
            (parameters?.get("headerNames") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content },
            McpConnectionSettings.Duration.entries.firstOrNull { it.seconds == durationSeconds }
                ?: McpConnectionSettings.Duration.OneHour,
            expiresAtEpochMillis, accessEnabled, projectAccess,
            if (transport == "agent") McpDelegatedLaunchParameters.decode(parametersJson) else null,
        )
    }

    @Suppress("TooGenericExceptionCaught")
    @Throwable(CancellationException::class)
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: McpConnectionSettingsException) {
        Result.failure(failure)
    } catch (_: McpHttpException.InvalidEndpoint) {
        Result.failure(McpConnectionSettingsException.InvalidSettings())
    } catch (_: McpHttpException.InvalidHeader) {
        Result.failure(McpConnectionSettingsException.InvalidSettings())
    } catch (_: Exception) {
        Result.failure(McpConnectionSettingsException.Unavailable())
    }

    private class Verified(val ready: McpHttpConnectionCheck.Ready, val useSaved: Boolean) : McpConnectionCheck

    private class Authorization(val pending: McpHttpConnectionCheck.NeedsAuthorization) : McpConnectionCheck
}
