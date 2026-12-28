package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerListDecisionsTest : ComposerListFixture() {
    @Test
    fun middleChildTransfersItsTailAndClosesBothNumberingRuns() {
        val source = "1. А\n   а) Б\n   б) В\n   в) Г\n   г) Д\n2. Е"
        val moved = "1. А\n   а) Б\n2. В\n   а) Г\n   б) Д\n3. Е"
        withList(source, source.indexOf('В')) { field, state ->
            field.key(Key.Tab, Key.ShiftLeft)
            assertEquals(moved, state.text.toString())
            val document = ComposerListDocument(moved)
            val tail = checkNotNull(document.at(moved.indexOf('Г')))
            assertEquals(moved.indexOf("2. В"), document.parentOf(tail)?.line)
            field.key(Key.Z, Key.MetaLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.indexOf('В')), state.selection)
            field.key(Key.Z, Key.MetaLeft, Key.ShiftLeft)
            assertEquals(moved, state.text.toString())
        }
    }

    @Test
    fun partialSelectionExcludesTheNextRowAndKeepsDescendantMarkers() {
        val source = "1. один\n2. два\n   - [x] внутри\n3. три\n4. четыре\n5. пять"
        val expected = "1. один\nа) два\n   - [x] внутри\nб) три\n4. четыре\n5. пять"
        for (end in listOf(source.lastIndexOf("три") + 1, source.indexOf("4."))) {
            withList(source) { field, state ->
                val selection = TextRange(end, source.indexOf("два") + 1)
                state.edit { this.selection = selection }
                val format = checkNotNull(ComposerListEditing(state).formatAt(source.indexOf("2.")))
                assertTrue(format.change(ComposerListStyle.Russian))
                assertEquals(expected, state.text.toString())
                assertEquals(selection, state.selection)
                field.key(Key.Z, Key.CtrlLeft)
                assertEquals(source, state.text.toString())
                assertEquals(selection, state.selection)
            }
        }
    }

    @Test
    fun overflowingSuffixCannotCreateADuplicate() {
        val source = "MMMCMXCVIII. до\nMMMCMXCIX. предел"
        withList(source, source.indexOf('\n')) { field, state ->
            field.key(Key.Enter, Key.ShiftLeft)
            assertEquals(source, state.text.toString())
            assertEquals(TextRange(source.indexOf('\n')), state.selection)
        }
    }

    @Test
    fun anExplicitLatinChoiceFollowsTheDraftButNotCopiedText() {
        var saved: String? = null
        val store = ComposerListChoiceStore({ saved }, { saved = it })
        val source = "i. пункт"
        val state = TextFieldState(source)
        val editor = ComposerListEditing(state, store)
        val menu = checkNotNull(editor.formatAt(0))
        assertEquals(ComposerListStyle.Roman, menu.style)
        assertTrue(menu.change(ComposerListStyle.Latin))
        assertEquals(source, state.text.toString())
        assertTrue(saved != null && "пункт" !in saved.orEmpty())
        val reopened = ComposerListEditing(TextFieldState(source), store)
        assertEquals("j. ", reopened.formatAt(0)?.row?.nextPrefix())
        val copy = ComposerListEditing(TextFieldState(source))
        assertEquals("ii. ", copy.formatAt(0)?.row?.nextPrefix())
        val shifted = "Введение\n$source"
        state.edit { replace(0, length, shifted) }
        editor.choices.update(shifted)
        val loaded = ComposerListEditing(TextFieldState(shifted), store)
        assertEquals("j. ", loaded.formatAt(shifted.indexOf("i."))?.row?.nextPrefix())
        editor.choices.update("")
        assertEquals(null, saved)
    }

    @Test
    fun raisingAMiddleBulletCannotDuplicateTheNextBullet() {
        val text = "- А\n  - Б\n  - В\n  - [x] Г\n  - [ ] Д"
        withList(text, text.indexOf('В')) { field, state ->
            field.key(Key.Tab, Key.ShiftLeft)
            assertEquals("- А\n  - Б\n- В\n  - [x] Г\n  - [ ] Д", state.text.toString())
            field.key(Key.Z, Key.CtrlLeft)
            assertEquals(text, state.text.toString())
        }
    }
}
