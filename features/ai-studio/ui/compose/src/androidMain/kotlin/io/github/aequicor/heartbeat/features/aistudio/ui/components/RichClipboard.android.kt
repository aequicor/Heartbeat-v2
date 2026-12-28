package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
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
        return runCatching { manager.setPrimaryClip(clip.withDraftMarkdown(markdown)) }.isSuccess
    }
}

// Keep ordinary Android consumers on the visible text. Heartbeat can additionally
// recover the exact source through the clipboard description on API 24+.
internal fun ClipData.withDraftMarkdown(markdown: String?): ClipData {
    if (markdown.isNullOrBlank()) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        description.extras = PersistableBundle().apply { putString(MarkdownKey, markdown) }
        this
    } else ClipData("Heartbeat", arrayOf("text/markdown", "text/plain"), ClipData.Item(markdown))
}

internal fun ClipData.markdownSource(): String? = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && description.extras?.containsKey(MarkdownKey) == true ->
        description.extras?.getString(MarkdownKey)
    description.hasMimeType("text/markdown") -> getItemAt(0).text?.toString()
    else -> null
}

private const val MarkdownKey = "io.github.aequicor.heartbeat.markdown"
