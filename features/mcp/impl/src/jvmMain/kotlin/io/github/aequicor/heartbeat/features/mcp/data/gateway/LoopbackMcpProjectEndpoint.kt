package io.github.aequicor.heartbeat.features.mcp.data.gateway

import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpoint
import java.nio.charset.StandardCharsets.US_ASCII
import java.security.MessageDigest
import kotlinx.coroutines.Job

internal class LoopbackMcpProjectEndpoint(
    override val url: String,
    override val bearerToken: String,
    val catalog: McpProjectEndpointCatalog,
    private val onClose: () -> Unit,
) : McpProjectEndpoint {

    private val lock = Any()
    private val authorization = "Bearer $bearerToken".toByteArray(US_ASCII)
    private val active = mutableSetOf<Job>()
    private var closed = false

    fun admit(header: String, job: Job): Boolean = synchronized(lock) {
        if (closed || active.size >= 8 || header.length != authorization.size ||
            !MessageDigest.isEqual(authorization, header.toByteArray(US_ASCII))
        ) return false
        active.add(job)
    }

    fun release(job: Job) {
        synchronized(lock) { active.remove(job) }
    }

    override fun close() {
        val pending = synchronized(lock) {
            if (closed) return
            closed = true
            active.toList().also { active.clear() }
        }
        onClose()
        pending.forEach { it.cancel() }
    }
}
