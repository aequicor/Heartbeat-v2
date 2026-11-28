package io.github.aequicor.heartbeat.features.mcp.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpConnectionSettingsService {

    public fun newId(): String

    @Throwable(CancellationException::class)
    public suspend fun list(): Result<List<McpConnectionSettings>>

    @Throwable(CancellationException::class)
    public suspend fun load(id: String): Result<McpConnectionSettings?>

    @Throwable(CancellationException::class)
    public suspend fun verify(draft: McpHttpConnectionDraft): Result<McpConnectionCheck.Outcome>

    @Throwable(CancellationException::class)
    public suspend fun authorize(check: McpConnectionCheck): Result<McpConnectionCheck.Outcome.Verified>

    @Throwable(CancellationException::class)
    public suspend fun save(
        check: McpConnectionCheck,
        name: String,
        duration: McpConnectionSettings.Duration,
        projects: List<McpConnectionSettings.ProjectAccess>,
        renewExpiredAccess: Boolean = false,
    ): Result<McpConnectionSettings>

    @Throwable(CancellationException::class)
    public suspend fun revoke(id: String, revision: Long): Result<Unit>
}
