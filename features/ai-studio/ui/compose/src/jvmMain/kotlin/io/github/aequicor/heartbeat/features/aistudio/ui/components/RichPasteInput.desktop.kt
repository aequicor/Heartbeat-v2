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

/** The largest clipboard text fragment converted on the UI thread. */
private const val MaxClipboardTextLength = 262_144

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
            if (!isEnabled.value) return@onPreviewKeyEvent false
            val plain = event.isPlainPasteShortcut()
            if (!plain && !event.isPasteShortcut()) return@onPreviewKeyEvent false
            val value = field.value()
            if (value.composition != null) return@onPreviewKeyEvent false
            val pasted = clipboard()?.let { value.pasteFromClipboard(it, plain) }
            if (pasted == null) return@onPreviewKeyEvent false
            paste.value(pasted)
            true
        }
    }
}

private fun clipboard(): Transferable? =
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull()

internal fun TextFieldValue.pasteFromClipboard(contents: Transferable, plain: Boolean): TextFieldValue? =
    if (plain) contents.clipboardText()?.let(::replaceSelection)
    else contents.clipboardMarkdown()?.let(::insertPasted)

private fun Transferable.clipboardText(): String? =
    runCatching { getTransferData(DataFlavor.stringFlavor) as? String }.getOrNull()

private fun Transferable.clipboardMarkdown(): String? =
    markdownText()?.takeIf { it.isNotBlank() && it.length <= MaxClipboardTextLength } ?: htmlMarkdown()

private fun Transferable.markdownText(): String? =
    transferDataFlavors
        .firstOrNull { it.isMimeTypeEqual("text/markdown") }
        ?.let { flavor -> runCatching { flavor.getReaderForText(this).use { it.readText() } }.getOrNull() }

private fun Transferable.htmlMarkdown(): String? =
    runCatching { readHtml() }.getOrNull()
        ?.takeIf { it.length <= MaxClipboardTextLength }
        ?.let { raw ->
            runCatching {
                htmlToMarkdown(raw) { clipboardText()?.takeIf { it.length <= MaxClipboardTextLength } }
            }.getOrNull()
        }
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
