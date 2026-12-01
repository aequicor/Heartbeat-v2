package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberRichClipboard(): RichClipboard {
    val context = LocalContext.current
    return remember(context) { AndroidRichClipboard(context.getSystemService(ClipboardManager::class.java)) }
}

private class AndroidRichClipboard(private val clipboard: ClipboardManager?) : RichClipboard {

    override fun copy(plain: String, markdown: String?, html: String) {
        val manager = clipboard ?: return
        if (html.isBlank()) return
        runCatching { manager.setPrimaryClip(ClipData.newHtmlText("Heartbeat", plain, html)) }
    }
}
