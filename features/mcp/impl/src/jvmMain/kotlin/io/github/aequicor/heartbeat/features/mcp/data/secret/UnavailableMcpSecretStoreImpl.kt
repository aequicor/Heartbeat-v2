package io.github.aequicor.heartbeat.features.mcp.data.secret

import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlin.Throws as Throwable

internal class UnavailableMcpSecretStoreImpl : McpSecretStore {

    @Throwable(McpSecretStoreException::class)
    override suspend fun write(referenceId: String, value: ByteArray): Unit = throw McpSecretStoreException()

    @Throwable(McpSecretStoreException::class)
    override suspend fun read(referenceId: String): ByteArray? = throw McpSecretStoreException()

    @Throwable(McpSecretStoreException::class)
    override suspend fun delete(referenceId: String): Unit = throw McpSecretStoreException()
}
