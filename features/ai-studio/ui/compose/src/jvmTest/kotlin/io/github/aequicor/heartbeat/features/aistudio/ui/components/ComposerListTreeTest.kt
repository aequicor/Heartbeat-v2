package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerListTreeTest : ComposerListFixture() {
    @Test
    fun insertingAChildContinuesTheReceivingStyle() {
        val cases = listOf(
            "1. А\n   1. Б\n   2. В\n2. Г|\n3. Д" to "1. А\n   1. Б\n   2. В\n   3. Г|\n2. Д",
            "1. А\n   A) Б\n   B) В\n2. Г|" to "1. А\n   A) Б\n   B) В\n   C) Г|",
            "1. А\n   а) Б\n   б) В|" to "1. А\n   а) Б\n      i. В|",
            "1. А|\n2. Б" to "1. А|\n2. Б",
            "1. А\n2. Б|\n3. В\n10. Г" to "1. А\n   а) Б|\n2. В\n10. Г",
            "- [x] А\n- [ ] |" to "- [x] А\n  - [ ] |",
        )
        for ((before, after) in cases) checkCommand(before, after, Key.Tab)
    }

    @Test
    fun raisingItemsRecalculatesBothRuns() {
        checkCommand(
            "1. А\n   1. Б\n   2. В|\n2. Г", "1. А\n   1. Б\n2. В|\n3. Г", Key.Tab, Key.ShiftLeft,
        )
        checkCommand(
            "1. А\n   а) Б\n   б) |\n2. Г", "1. А\n   а) Б\n2. |\n3. Г", Key.Enter, Key.ShiftLeft,
        )
        checkCommand(
            "1. А\n   1.1. Б\n   1.2. В|\n2. Г", "1. А\n   1.1. Б\n2. В|\n3. Г", Key.Tab, Key.ShiftLeft,
        )
        checkCommand("1. А\n   а) |Б", "1. А\n2. |Б", Key.Backspace)
        checkCommand("1. А\n2. Б|\n   а) В", "1. А\n2. Б|\n   а) В", Key.Tab, Key.ShiftLeft)
    }

    @Test
    fun pathsAndWidthsFollowTheirParent() {
        checkCommand(
            "1. А|\n2. Б\n   2.1. В\n3. Г", "1. А\n2. |\n3. Б\n   3.1. В\n4. Г", Key.Enter, Key.ShiftLeft,
        )
        checkCommand(
            "1. А\n   1.1. Б\n   1.2. В|", "1. А\n   1.1. Б\n        1.1.1. В|", Key.Tab,
        )
        checkCommand("IV. ле|во", "IV. ле\nV. |во", Key.Enter, Key.ShiftLeft)
        checkCommand("i. А\nii. |", "i. А\n|", Key.Enter, Key.ShiftLeft)
        checkCommand("IV|. текст", "I|. текст", Key.Backspace)
    }

    @Test
    fun fullAndPartialDeletionLeaveTheOtherLevelsIntact() {
        for ((before, removed, after) in listOf(
            Triple("a) А\nb) Б\nc) В", "b) Б", "a) А\nb) В"),
            Triple("I. А\nII. Б\nIII. В", "Б", "I. А\nII. \nIII. В"),
            Triple("1. А\n   а) Б\n   б) В\n   в) Г\n2. Д", "   б) В", "1. А\n   а) Б\n   б) Г\n2. Д"),
        )) {
            withList(before) { field, state ->
                val start = before.indexOf(removed)
                val backwards = TextRange(start + removed.length, start)
                state.edit { selection = backwards }
                field.key(Key.Delete)
                assertEquals(after, state.text.toString())
                field.key(Key.Z, Key.MetaLeft)
                assertEquals(before, state.text.toString())
                assertEquals(backwards, state.selection)
            }
        }
    }

    @Test
    fun decimalModeStartsNewRowsFromOne() {
        val source = "1. А\n2. Б\n3. В\n4. Г\n5. Д\n6. "
        withList(source) { _, state ->
            val editor = ComposerListEditing(state)
            assertTrue(checkNotNull(editor.formatAt(0)).change(ComposerListStyle.Decimal))
            val document = ComposerListDocument(source)
            val root = document.items[1]
            state.edit { selection = TextRange(root.line, document.items[3].line) }
            state.edit { ComposerListMove(document, root, selection).indent(this, editor.preferred(document, root)) }
            val moved = ComposerListDocument(state.text.toString())
            state.edit { selection = TextRange(length) }
            val last = moved.items.last()
            state.edit { ComposerListMove(moved, last, selection).indent(this, editor.preferred(moved, last)) }
            assertEquals("1. А\n   1. Б\n   2. В\n2. Г\n3. Д\n   1. ", state.text.toString())
            assertEquals(TextRange(state.text.length), state.selection)
        }
    }

    @Test
    fun romanStartsRejectNonCanonicalNumbersAndKeepHistory() = withList("i. А\nii. Б") { field, state ->
        val before = state.text.toString()
        val menu = checkNotNull(ComposerListEditing(state).formatAt(0))
        assertFalse(menu.setStart("IIV"))
        assertEquals(before, state.text.toString())
        assertTrue(menu.setStart("viii"))
        assertEquals("viii. А\nix. Б", state.text.toString())
        field.key(Key.Z, Key.MetaLeft)
        assertEquals(before, state.text.toString())
        field.key(Key.Z, Key.MetaLeft, Key.ShiftLeft)
        assertEquals("viii. А\nix. Б", state.text.toString())
    }

    @Test
    fun bulletLevelsAndExtendedLabelsAreIdenticalInBubbleAndComposer() {
        val source = "- А\n  - Б\n    - В"
        val prepared = runBlocking {
            parseComposerMarkdown(source).prepareRichDocument(FontFamily.Monospace, userMarkdown = source)
        }.blocks.single()
        assertEquals(listOf("•"), prepared.listLabels)
        val nested = prepared.children.single().last()
        assertEquals(listOf("◦"), nested.listLabels)
        assertEquals(listOf("▪"), nested.children.single().last().listLabels)
        withList(source) { field, state ->
            assertEquals("• А\n  ◦ Б\n    ▪ В", field.layout().renderedLines())
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun codeAndNumberPathsStayDistinct() {
        for (marker in listOf("i. ", "а) ", "1.2. ")) {
            val code = "```text\n${marker}пример"
            withList(code) { field, state ->
                field.key(Key.Enter, Key.ShiftLeft)
                assertEquals("$code\n", state.text.toString())
                assertEquals(null, ComposerListEditing(state).formatAt(code.indexOf(marker)))
            }
        }
        withList("1. А\n   iv. **тест** далее", 4) { field, state ->
            field.key(Key.DirectionRight, Key.MetaLeft, Key.ShiftLeft)
            assertEquals(TextRange(4, state.text.indexOf(" далее")), state.selection)
        }
    }

    @Test
    fun continueThenUndoAcrossRomanWidthChanges() {
        val source = "viii. А\nix. Б\nx. В\nxx. Г"
        withList(source, source.indexOf('\n')) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals("viii. А\nix. \nx. Б\nxi. В\nxx. Г", state.text.toString())
            field.key(Key.Backspace)
            assertEquals("viii. А\n\nix. Б\nx. В\nxx. Г", state.text.toString())
        }
    }

    @Test
    fun movingAGroupCarriesContinuationsAndDescendantsAndRestoresDirection() {
        val before = "1. А\n2. Б\n   ещё\n   1. В\n3. Г\n4. Д"
        val after = "1. А\n   а) Б\n      ещё\n      1. В\n   б) Г\n2. Д"
        val range = TextRange(before.indexOf("Г") + 1, before.indexOf("Б"))
        withList(before) { field, state ->
            state.edit { selection = range }
            field.key(Key.Tab)
            assertEquals(after, state.text.toString())
            val reversed = TextRange(after.indexOf("Г") + 1, after.indexOf("Б"))
            assertEquals(reversed, state.selection)
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(before, state.text.toString())
            assertEquals(range, state.selection)
            field.key(Key.Z, Key.CtrlLeft, Key.ShiftLeft)
            assertEquals(after, state.text.toString())
            assertEquals(reversed, state.selection)
        }
    }

    @Test
    fun pathsAndRomanMarkersShareTheContinuationColumn() {
        for (prefix in listOf("VIII. ", "2.3.4. ")) {
            val source = prefix + "пункт"
            withList(source) { field, state ->
                val x = field.layout().getCursorRect(prefix.length).left
                field.key(Key.Enter, Key.AltLeft)
                val blank = field.layout()
                assertEquals(x, blank.getCursorRect(blank.layoutInput.text.length).left, 1f)
                field.key(Key.DirectionLeft)
                assertEquals(TextRange(source.length), state.selection)
                field.key(Key.DirectionRight)
                field.performTextInput("В")
                assertEquals("$source\n" + " ".repeat(prefix.length) + "В", state.text.toString())
            }
        }
    }

    @Test
    fun widthAndNumberingAreLocalToTheParent() {
        val source = "1. А\n   i. один\n   ii. два\n   viii. восемь\n2. Б\n   а) коротко"
        withList(source) { field, state ->
            val layout = field.layout()
            fun x(label: String) = layout.getCursorRect(source.indexOf(label)).left
            assertEquals(x("один"), x("два"), 1f)
            assertEquals(x("один"), x("восемь"), 1f)
            assertTrue(x("один") > x("коротко"))
            assertEquals(source, state.text.toString())
        }
    }

    @Test
    fun explicitStartUsesCanonicalLettersAndNoRomanOverflow() {
        for ((before, next) in listOf("z)" to "aa)", "Z." to "AA.", "я)" to "аа)", "е)" to "ё)")) {
            checkCommand("$before А|", "$before А\n$next |", Key.Enter, Key.CtrlLeft)
        }
        checkCommand("MMMCMXCIX. А|", "MMMCMXCIX. А|", Key.Enter, Key.ShiftLeft)
    }

    private fun checkCommand(before: String, after: String, command: Key, modifier: Key? = null) {
        withList(before.replace("|", ""), before.indexOf('|')) { field, state ->
            field.key(command, modifier)
            assertEquals(after.replace("|", ""), state.text.toString(), before)
            assertEquals(TextRange(after.indexOf('|')), state.selection, before)
            if (before != after) {
                field.key(Key.Z, Key.CtrlLeft)
                assertEquals(before.replace("|", ""), state.text.toString())
                assertEquals(TextRange(before.indexOf('|')), state.selection)
            }
        }
    }
}
