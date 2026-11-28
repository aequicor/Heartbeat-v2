package io.github.aequicor.heartbeat.features.mcp.data.configuration

import io.github.aequicor.heartbeat.features.mcp.api.McpStorageStartup

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpConfigurationLockException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpDatabaseException
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class DesktopMcpStorageStartupImpl(private val storage: McpConfigurationStorage) : McpStorageStartup {

    @Throwable(CancellationException::class)
    override suspend fun recover(): Boolean = try {
        storage.recoverUnlinkedSecrets()
        true
    } catch (_: McpConfigurationLockException) {
        false
    } catch (_: McpDatabaseException) {
        false
    } catch (_: McpSecretStoreException) {
        false
    }
}
