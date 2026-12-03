package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class HtmlBrowserRuntime {

    var nativePage: Any? by mutableStateOf(null)
    var closePage: (() -> Unit)? = null
    var onContentHeight: ((Int) -> Unit)? = null
    var onFailure: () -> Unit = {}
    var ready by mutableStateOf(false)
    var measured by mutableStateOf(false)
    private var hosts = 0
    private var pendingClose: Job? = null

    fun attach() {
        pendingClose?.cancel()
        pendingClose = null
        hosts++
    }

    fun detach() {
        hosts--
        if (hosts != 0) return
        // The chat and overlay compose in separate passes.
        pendingClose = CoroutineScope(Dispatchers.Main).launch {
            delay(500)
            reset()
            onContentHeight = null
            onFailure = {}
        }
    }

    fun reset() {
        closePage?.invoke()
        closePage = null
        nativePage = null
        ready = false
        measured = false
    }
}

@Composable
internal fun RetainHtmlBrowser(runtime: HtmlBrowserRuntime) {
    DisposableEffect(runtime) {
        runtime.attach()
        onDispose { runtime.detach() }
    }
}
