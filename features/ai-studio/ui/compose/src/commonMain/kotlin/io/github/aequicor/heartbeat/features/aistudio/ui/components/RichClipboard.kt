package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable

internal interface RichClipboard {

    fun copy(plain: String, markdown: String?, html: String): Boolean
}

@Composable
internal expect fun rememberRichClipboard(): RichClipboard
