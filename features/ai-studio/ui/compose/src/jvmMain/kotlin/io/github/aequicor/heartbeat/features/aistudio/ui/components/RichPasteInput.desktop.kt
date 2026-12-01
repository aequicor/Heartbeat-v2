package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.input.TextFieldValue
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable

/** The largest clipboard HTML fragment converted on the UI thread. */
private const val MaxClipboardHtmlLength = 262_144

@Composable
internal actual fun rememberRichPasteModifier(
    enabled: Boolean,
    currentField: () -> TextFieldValue,
    onPaste: (TextFieldValue) -> Unit,
): Modifier {
    val isEnabled = rememberUpdatedState(enabled)
    val field = rememberUpdatedState(currentField)
    val paste = rememberUpdatedState(onPaste)
    return remember {
        Modifier.onPreviewKeyEvent { event ->
            val value = field.value()
            val pasted = when {
                !isEnabled.value || value.composition != null -> null
                event.isPlainPasteShortcut() -> clipboardText()?.let { value.replaceSelection(it) }
                event.isPasteShortcut() -> clipboardMarkdown()?.let { value.insertPasted(it) }
                else -> null
            } ?: return@onPreviewKeyEvent false
            paste.value(pasted)
            true
        }
    }
}

private fun clipboard(): Transferable? =
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()

private fun clipboardText(): String? = clipboard()?.let { transferable ->
    runCatching { transferable.getTransferData(DataFlavor.stringFlavor) as? String }.getOrNull()
}

private fun clipboardMarkdown(): String? = clipboard()?.let { transferable ->
    transferable.markdownText()?.takeIf { it.isNotBlank() && it.length <= MaxClipboardHtmlLength }
        ?: transferable.htmlMarkdown()
}

private fun Transferable.markdownText(): String? =
    transferDataFlavors
        .firstOrNull { it.isMimeTypeEqual("text/markdown") }
        ?.let { flavor -> runCatching { flavor.getReaderForText(this).use { it.readText() } }.getOrNull() }

private fun Transferable.htmlMarkdown(): String? =
    runCatching { readHtml() }.getOrNull()
        ?.takeIf { it.length <= MaxClipboardHtmlLength }
        ?.let { raw -> runCatching { htmlToMarkdown(raw) }.getOrNull() }
        ?.takeIf { it.isNotBlank() }

private fun Transferable.readHtml(): String? {
    val flavor = htmlFlavor() ?: return null
    return flavor.getReaderForText(this).use { it.readText() }
}

private fun Transferable.htmlFlavor(): DataFlavor? =
    transferDataFlavors
        .filter { it.isMimeTypeEqual("text/html") }
        .minByOrNull(::documentRank)

private fun documentRank(flavor: DataFlavor): Int =
    htmlDocuments.indexOf(flavor.getParameter("document").orEmpty()).takeIf { it >= 0 } ?: htmlDocuments.size

private val htmlDocuments = listOf("selection", "fragment", "all")
