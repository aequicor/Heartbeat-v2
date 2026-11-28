package io.github.aequicor.heartbeat.features.mcp.data.secret

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface McpSecretStore {

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    suspend fun write(referenceId: String, value: ByteArray)

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    suspend fun read(referenceId: String): ByteArray?

    /** Deleting a missing entry succeeds, including when a previous attempt already deleted it. */
    @Throwable(McpSecretStoreException::class, CancellationException::class)
    suspend fun delete(referenceId: String)
}
