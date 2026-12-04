package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.nio.charset.StandardCharsets
import java.util.Locale

@Composable
internal actual fun rememberRichClipboard(): RichClipboard = remember { DesktopRichClipboard() }

internal class ClipboardTransferable(
    private val plain: String,
    private val markdown: String?,
    html: String,
) : Transferable {

    private val htmlPayload: String by lazy { if (isWindows) cfHtml(html) else html }

    override fun getTransferDataFlavors(): Array<DataFlavor> = buildList {
        add(DataFlavor.stringFlavor)
        add(DataFlavor.selectionHtmlFlavor)
        if (markdown != null) add(markdownFlavor)
    }.toTypedArray()

    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean =
        flavor == DataFlavor.stringFlavor ||
            flavor.isMimeTypeEqual("text/html") ||
            (markdown != null && flavor.isMimeTypeEqual("text/markdown"))

    override fun getTransferData(flavor: DataFlavor): Any = when {
        flavor == DataFlavor.stringFlavor -> plain
        flavor.isMimeTypeEqual("text/html") -> htmlPayload
        flavor.isMimeTypeEqual("text/markdown") && markdown != null -> markdown
        else -> throw UnsupportedFlavorException(flavor)
    }
}

private class DesktopRichClipboard : RichClipboard {

    override fun copy(plain: String, markdown: String?, html: String): Boolean =
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(ClipboardTransferable(plain, markdown, html), null)
        }.isSuccess
}

private val markdownFlavor = DataFlavor("text/markdown;class=java.lang.String")

private val isWindows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)

/** Word and other Windows consumers read `HTML Format` as a CF_HTML payload with byte offsets. */
private fun cfHtml(fragment: String): String {
    val prefix = "<html><body><!--StartFragment-->"
    val suffix = "<!--EndFragment--></body></html>"
    val template = "Version:0.9\r\nStartHTML:%010d\r\nEndHTML:%010d\r\n" +
        "StartFragment:%010d\r\nEndFragment:%010d\r\n"
    val headerLength = String.format(Locale.ROOT, template, 0, 0, 0, 0)
        .toByteArray(StandardCharsets.UTF_8).size
    val fragmentStart = headerLength + prefix.toByteArray(StandardCharsets.UTF_8).size
    val fragmentEnd = fragmentStart + fragment.toByteArray(StandardCharsets.UTF_8).size
    val endHtml = fragmentEnd + suffix.toByteArray(StandardCharsets.UTF_8).size
    val header = String.format(Locale.ROOT, template, headerLength, endHtml, fragmentStart, fragmentEnd)
    return header + prefix + fragment + suffix
}
