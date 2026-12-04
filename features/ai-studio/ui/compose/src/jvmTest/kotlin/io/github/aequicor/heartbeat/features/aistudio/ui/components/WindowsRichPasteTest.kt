package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowsRichPasteTest {

    @Test
    fun cfHtmlInsertsOneLineInlineDespiteExtraHtmlBreaks() {
        val transfer = windowsHtml(
            "<pre><code class=\"language-kotlin\">\tval путь = `код`  <br><br>\r\n</code></pre>",
            "\tval путь = `код`  \r\n",
        )
        val draft = TextFieldValue("before selection after", selection = TextRange(7, 16))
        val pasted = draft.pasteFromClipboard(transfer, plain = false)
        val prefix = "before ``\tval путь = `код`  ``"

        assertEquals(TextFieldValue("$prefix after", selection = TextRange(prefix.length)), pasted)
    }

    @Test
    fun decodedEditorHtmlInsertsOneWordInline() {
        val transfer = htmlSelection(
            "<div style=\"font-family: Consolas, monospace;white-space: pre;\"><div><span>result</span></div></div>",
            "result\r\n",
        )

        assertEquals("`result`", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    @Test
    fun decodedEditorHtmlPreservesTabsAndBlankLinesFromUnicodeText() {
        val transfer = htmlSelection(
            "<div style=\"font-family: Consolas, monospace;white-space: pre;\">" +
                "<div><span>&#160; &#160; val n = 1  </span></div><div><br></div>" +
                "<div><span> &#160; return n  </span></div><br></div>",
            "\tval n = 1  \r\n\r\n \treturn n  \r\n",
        )

        assertEquals(
            "```\n\tval n = 1  \n\n \treturn n  \n```",
            emptyDraft.pasteFromClipboard(transfer, plain = false)?.text,
        )
    }

    @Test
    fun htmlOnlyCodePreservesGenuineLineBreaksAndLanguage() {
        val transfer = windowsHtml("<pre><code class=\"language-py\">one<br><br>  two  \r\n</code></pre>")

        assertEquals("```py\none\n\n  two  \n```", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    @Test
    fun htmlOnlyCodeWithSeveralTrailingBreaksStaysInline() {
        val transfer = windowsHtml("<pre>value<br><br>\r\n</pre>")

        assertEquals("`value`", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    @Test
    fun unicodeTextCannotOverrideDifferentHtmlContent() {
        val transfer = windowsHtml("<pre>value</pre>", "not the same value\r\n")

        assertEquals("`value`", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    @Test
    fun unicodeTextCannotOverrideLiteralSpacesInOrdinaryHtmlCode() {
        val transfer = windowsHtml("<pre>val x = &quot;a  b&quot;</pre>", "val x = \"a b\"\r\n")

        assertEquals("`val x = \"a  b\"`", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    @Test
    fun explicitPlainPasteInsertsUnicodeTextVerbatimAndPlainOnlyFallsBackToCompose() {
        val source = "  value\t\r\n"
        val mixed = windowsHtml("<pre>value</pre>", source)

        assertEquals(source, emptyDraft.pasteFromClipboard(mixed, plain = true)?.text)
        assertNull(emptyDraft.pasteFromClipboard(StringSelection(source), plain = false))
    }

    @Test
    fun ordinaryRichTextRetainsFormatting() {
        val transfer = htmlSelection("<p><strong>обычный</strong> текст</p>", "обычный текст")

        assertEquals("**обычный** текст", emptyDraft.pasteFromClipboard(transfer, plain = false)?.text)
    }

    private val emptyDraft = TextFieldValue()

    private fun htmlSelection(html: String, plain: String?): Transferable =
        transferable(DataFlavor.selectionHtmlFlavor, { html }, plain)

    private fun windowsHtml(html: String, plain: String? = null): Transferable {
        val header = "Version:1.0\r\nStartHTML:%010d\r\nEndHTML:%010d\r\n" +
            "StartFragment:%010d\r\nEndFragment:%010d\r\n"
        val before = "<html><body><p>Контекст</p><!--StartFragment-->"
        val after = "<!--EndFragment--></body></html>"
        val htmlStart = header.format(Locale.ROOT, 0, 0, 0, 0).encodeToByteArray().size
        val fragmentStart = htmlStart + before.encodeToByteArray().size
        val fragmentEnd = fragmentStart + html.encodeToByteArray().size
        val htmlEnd = fragmentEnd + after.encodeToByteArray().size
        val payload = header.format(Locale.ROOT, htmlStart, htmlEnd, fragmentStart, fragmentEnd) + before + html + after
        val flavor = DataFlavor("text/html;document=all;charset=UTF-8;class=java.io.InputStream")
        return transferable(flavor, { ByteArrayInputStream(payload.encodeToByteArray()) }, plain)
    }

    private fun transferable(htmlFlavor: DataFlavor, html: () -> Any, plain: String?): Transferable =
        object : Transferable {
            override fun getTransferDataFlavors(): Array<DataFlavor> =
                if (plain == null) arrayOf(htmlFlavor) else arrayOf(htmlFlavor, DataFlavor.stringFlavor)

            override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor in transferDataFlavors

            override fun getTransferData(flavor: DataFlavor): Any = when {
                flavor == htmlFlavor -> html()
                flavor == DataFlavor.stringFlavor && plain != null -> plain
                else -> throw UnsupportedFlavorException(flavor)
            }
        }
}
