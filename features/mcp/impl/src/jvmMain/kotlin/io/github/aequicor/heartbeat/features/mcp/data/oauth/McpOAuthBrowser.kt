package io.github.aequicor.heartbeat.features.mcp.data.oauth

import okhttp3.HttpUrl
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal fun interface McpOAuthBrowser {

    @Throwable(McpOAuthException::class, CancellationException::class)
    suspend fun open(url: HttpUrl)
}
