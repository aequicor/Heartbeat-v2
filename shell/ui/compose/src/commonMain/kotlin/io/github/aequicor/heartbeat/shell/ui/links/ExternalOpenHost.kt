package io.github.aequicor.heartbeat.shell.ui.links

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import io.github.aequicor.heartbeat.navigation.compose.ExternalFileOpener
import io.github.aequicor.heartbeat.navigation.compose.LocalExternalFileOpener
import kotlinx.coroutines.CompletableDeferred

/** A second click cannot replace a destination while the user is inspecting it. */
private class OpenRequests : UriHandler, ExternalFileOpener {

    class Request(val url: String? = null, val file: ExternalFile? = null) {

        val completed = CompletableDeferred<Unit>()
    }

    var pending by mutableStateOf<Request?>(null)
        private set

    override fun openUri(uri: String) {
        if (pending == null) pending = Request(url = uri)
    }

    override suspend fun open(file: ExternalFile): Result<Unit> {
        if (pending != null) return Result.failure(IllegalStateException("Уже ожидается выбор приложения"))
        val request = Request(file = file)
        pending = request
        try {
            request.completed.await()
        } finally {
            if (pending === request) pending = null
        }
        return Result.success(Unit)
    }

    fun dismiss() {
        val request = pending
        pending = null
        request?.completed?.complete(Unit)
    }
}

@Composable
internal fun ExternalOpenHost(
    platform: OpenPlatform = rememberOpenPlatform(),
    content: @Composable () -> Unit,
) {
    val requests = remember { OpenRequests() }
    DisposableEffect(requests) { onDispose { requests.dismiss() } }
    CompositionLocalProvider(
        LocalUriHandler provides requests,
        LocalExternalFileOpener provides requests,
        content = content,
    )
    val pending = requests.pending
    if (pending != null) {
        key(pending) {
            OpenDialog(platform, pending.url, pending.file, onDismiss = requests::dismiss)
        }
    }
}
