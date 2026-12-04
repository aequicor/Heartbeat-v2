package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

internal class ComposerMarkdownPasteTest {

    @Test
    fun fencedLineCopiedWithWindowsLineEndingBecomesInlineAtTheSelection() {
        val field = TextFieldValue("До X после", TextRange(3, 4))
        val clipboard = ClipboardTransferable(
            plain = "  val n = 1  \r\n",
            markdown = "```kt\r\n  val n = 1  \r\n\r\n```\r\n",
            html = "<p>резервный формат</p>",
        )
        val result = assertNotNull(field.pasteFromClipboard(clipboard, plain = false))

        val inline = "`   val n = 1   `"
        assertEquals("До $inline после", result.text)
        assertEquals(TextRange(3 + inline.length), result.selection)
    }

    @Test
    fun multilineCodeKeepsIndentationAndBlankLines() {
        val markdown = "```kt\r\n  val a = 1\r\n\r\n  val b = 2\r\n```"

        assertEquals(markdown.replace("\r\n", "\n"), TextFieldValue().insertPasted(markdown).text)
    }

    @Test
    fun pastedInlineCodeInsideAnExistingFenceInsertsItsLiteralContents() {
        val field = TextFieldValue("```kt\nvalue\n```", TextRange(6, 11))
        val result = field.insertPasted("`` `name` ``")

        assertEquals("```kt\n`name`\n```", result.text)
        assertEquals(TextRange(12), result.selection)
    }

    @Test
    fun codeCopiedFromTheOpeningLineCanBePastedInsideOrOutsideAnotherBlock() {
        val markdown = "```val n = compute()\r\n```"
        val inside = TextFieldValue("```kt\nX\n```", TextRange(6, 7))

        assertEquals("`val n = compute()`", TextFieldValue().insertPasted(markdown).text)
        assertEquals("```kt\nval n = compute()\n```", inside.insertPasted(markdown).text)
    }
}
