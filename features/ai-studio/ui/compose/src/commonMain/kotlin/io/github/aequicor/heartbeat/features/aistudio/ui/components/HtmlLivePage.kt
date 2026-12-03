package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.HtmlPreviewState

internal class HtmlLivePage(val file: File, val request: String, initialHeight: Int) {

    val markup = HtmlMarkupBrowser()
    val runtime = HtmlBrowserRuntime()
    var loaded: HtmlPreviewState.Ready? = null
    var attempt by mutableIntStateOf(0)
        private set
    private var readers = 0

    val content = movableContentOf { options: Options ->
        AuroraHtmlContent(
            file, request, options.active, options.onAction, initialHeight, options.restoredHeight,
            options.onContentHeight, this,
        )
    }

    fun represents(viewed: File): Boolean {
        if (file.openId == viewed.openId) return true
        // A freshly published reply can have the source id before the viewer receives the snapshot id.
        val version = file.htmlVersion ?: loaded?.number
        return file.openId == file.id && file.id == viewed.id && version != null && version == viewed.htmlVersion
    }

    @Composable
    fun Bind(active: Boolean, onAction: (AiStudioAction) -> Unit) {
        val send by rememberUpdatedState(onAction)
        val expired = file.htmlVersionEvicted || file.openId in LocalRemovedAttachmentLinks.current
        DisposableEffect(this, active, expired) {
            val subscribed = active && !expired
            if (subscribed && readers++ == 0) send(AiStudioAction.LoadHtmlPreview(request, file))
            onDispose {
                if (subscribed && --readers == 0) send(AiStudioAction.ReleaseHtmlPreview(request))
            }
        }
    }

    fun retry(onAction: (AiStudioAction) -> Unit) {
        loaded = null
        runtime.reset()
        attempt++
        onAction(AiStudioAction.LoadHtmlPreview(request, file))
    }

    internal data class Options(
        val active: Boolean,
        val restoredHeight: Int?,
        val onContentHeight: ((Int) -> Unit)?,
        val onAction: (AiStudioAction) -> Unit,
    )
}

internal val LocalHtmlLivePage = compositionLocalOf<MutableState<HtmlLivePage?>?> { null }
internal val LocalExpandedHtmlPage = compositionLocalOf<HtmlLivePage?> { null }
