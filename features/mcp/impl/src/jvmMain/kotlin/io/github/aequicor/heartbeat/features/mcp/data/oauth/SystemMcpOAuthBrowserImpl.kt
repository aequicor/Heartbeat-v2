package io.github.aequicor.heartbeat.features.mcp.data.oauth

import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpDestination
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpException
import java.awt.Desktop
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class SystemMcpOAuthBrowserImpl(private val ioDispatcher: CoroutineDispatcher) : McpOAuthBrowser {

    @Throwable(McpOAuthException::class, CancellationException::class)
    override suspend fun open(url: HttpUrl): Unit = withContext(ioDispatcher) {
        try {
            val destination = McpHttpDestination.parse(url.toString(), allowLocalAddresses = false)
            destination.dns(Dns.SYSTEM).lookup(url.host)
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                throw McpOAuthException.BrowserUnavailable()
            }
            Desktop.getDesktop().browse(url.toUri())
        } catch (_: McpHttpException) {
            throw McpOAuthException.InvalidMetadata()
        } catch (_: IOException) {
            throw McpOAuthException.BrowserUnavailable()
        } catch (_: UnsupportedOperationException) {
            throw McpOAuthException.BrowserUnavailable()
        } catch (_: SecurityException) {
            throw McpOAuthException.BrowserUnavailable()
        }
    }
}
