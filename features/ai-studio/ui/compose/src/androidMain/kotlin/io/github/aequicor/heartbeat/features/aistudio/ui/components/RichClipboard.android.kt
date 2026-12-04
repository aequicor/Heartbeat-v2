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

    override fun copy(plain: String, markdown: String?, html: String): Boolean {
        val manager = clipboard ?: return false
        val clip = if (html.isBlank()) ClipData.newPlainText("Heartbeat", plain)
        else ClipData.newHtmlText("Heartbeat", plain, html)
        return runCatching { manager.setPrimaryClip(clip) }.isSuccess
    }
}
