/*
 * Kotlin port of the Markdown command fixtures, lines 43–220, from
 * https://github.com/codemirror/lang-markdown/blob/8f73fd5013a1aaa3d3319f9165fff3100d159124/test/test-commands.ts
 *
 * MIT License
 *
 * Copyright (C) 2018-2021 by Marijn Haverbeke <marijn@haverbeke.berlin> and others
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.TextRange
import org.junit.Assume
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Exercise the structural command alone, before the field's normal Enter / Backspace fallback. */
@OptIn(ExperimentalFoundationApi::class, InternalComposeUiApi::class)
@RunWith(Parameterized::class)
internal class CodeMirrorMarkdownCommandTest(private val example: Example) {

    @Test
    fun commandRoundTripAndReference() {
        val input = example.input
        Assume.assumeTrue("Multiple carets require more than one TextRange", input.count { it == '|' } == 1)
        val state = TextFieldState(input.replace("|", ""), TextRange(input.indexOf('|')))
        val event = KeyEvent(example.key, KeyEventType.KeyDown, isShiftPressed = example.key == Key.Enter)
        val handled = ComposerListEditing(state).onKey(event)
        val actual = example.marked(state)
        example.record("command", actual)
        if (!handled) assertEquals(input, actual, "Unconsumed commands must leave the buffer intact")
        if (actual != input) {
            state.undoState.undo()
            assertEquals(input, example.marked(state), "Undo")
            state.undoState.redo()
            assertEquals(actual, example.marked(state), "Redo")
        }
        // Unspecified syntax still exercises undo, redo and the no-op invariant.
        val expected = if (System.getenv("HB_PREVIEW_COMPARE_CM6") == "1") example.reference else example.chatCommand
        if (expected != null) assertEquals(expected, actual, "${example.id} input=$input")
    }

    class Example(val id: String, val key: Key, val input: String, val reference: String) {
        val chatCommand: String?
            get() = when (id) {
                // Approved chat rules Q2, Q9 and Q15 override the upstream command.
                "CM115" -> "> 1. one\n> |"
                "CM133" -> "- a\n  b\n- |"
                "CM205" -> "1. one\n|"
                // The reference also covers quotes, HTML, whitespace and tab policies.
                "CM46", "CM49", "CM52", "CM55", "CM58", "CM61", "CM88", "CM91", "CM97", "CM118",
                "CM136", "CM145", "CM146", "CM181", "CM184", "CM187", "CM193", "CM196", "CM199" -> null
                // The mandatory field tests check these after native key fallback.
                "CM94", "CM103", "CM106", "CM109", "CM112", "CM142", "CM150", "CM151",
                "CM190", "CM202", "CM220" -> null
                else -> reference
            }

        fun marked(state: TextFieldState): String {
            assertTrue(state.selection.collapsed, "$id unexpected selection ${state.selection}")
            return StringBuilder(state.text).insert(state.selection.end, '|').toString()
        }

        fun record(layer: String, result: String) {
            if (System.getenv("HB_PREVIEW_COMPARE_CM6") == "1") {
                println("$id $layer " + result.replace("\n", "\\n").replace("\t", "\\t"))
            }
        }

        override fun toString(): String = id
    }

    companion object {
        // CM identifiers are source line numbers at the pinned commit. Tabs stay literal in the buffer.
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun examples(): List<Example> = newlines() + deletions()

        private fun newlines() = listOf(
            Example("CM43", Key.Enter, "one|", "one|"),
            Example("CM46", Key.Enter, "- <div|>", "- <div|>"),
            Example("CM49", Key.Enter, "> one|", "> one\n> |"),
            Example("CM52", Key.Enter, "> one\n>\n> |", "> one\n\n|"),
            Example("CM55", Key.Enter, "> > one\n> >\n> > |", "> > one\n> \n> |"),
            Example("CM58", Key.Enter, "> > one|", "> > one\n> > |"),
            Example("CM61", Key.Enter, ">>one|", ">>one\n>>|"),
            Example("CM64", Key.Enter, " - one|", " - one\n - |"),
            Example("CM67", Key.Enter, " *  one|", " *  one\n *  |"),
            Example("CM70", Key.Enter, "+ one|", "+ one\n+ |"),
            Example("CM73", Key.Enter, " 1. one|", " 1. one\n 2. |"),
            Example("CM76", Key.Enter, "2)  one|", "2)  one\n3)  |"),
            Example("CM79", Key.Enter, "> - one|", "> - one\n> - |"),
            Example("CM82", Key.Enter, "> one|\n\n- two|", "> one\n> |\n\n- two\n- |"),
            Example("CM85", Key.Enter, " - one\n    1. two|", " - one\n    1. two\n    2. |"),
            Example("CM88", Key.Enter, " - one\n   > quoted|", " - one\n   > quoted\n   > |"),
            Example("CM91", Key.Enter, ">  |", ">\n> |"),
            Example("CM94", Key.Enter, " - one\n - |", " - one\n\n - |"),
            Example("CM97", Key.Enter, " - one\n\n - two|", " - one\n\n - two\n\n - |"),
            Example("CM100", Key.Enter, " - one\n - two|", " - one\n - two\n - |"),
            Example("CM103", Key.Enter, " - one\n - two\n - |", " - one\n - two\n|"),
            Example("CM106", Key.Enter, " - one\n\n - |", " - one\n\n|"),
            Example("CM109", Key.Enter, " - |", "|"),
            Example("CM112", Key.Enter, " 1. one\n 2. |", " 1. one\n\n 2. |"),
            Example("CM115", Key.Enter, "> 1. one\n> 2. |", "> 1. one\n>\n> 2. |"),
            Example("CM118", Key.Enter, "> 1. one\n>\n> 2. two|", "> 1. one\n>\n> 2. two\n>\n> 3. |"),
            Example("CM121", Key.Enter, "1. one|\n2. two", "1. one\n2. |\n3. two"),
            Example("CM124", Key.Enter, "1. one\n\n2. |\n\n3. three", "1. one\n\n|\n\n2. three"),
            Example(
                "CM127", Key.Enter,
                "1. one|\n2. two\n3. three\n1. four",
                "1. one\n2. |\n3. two\n4. three\n1. four",
            ),
            Example("CM130", Key.Enter, "- a\n|bc", "- a\n|bc"),
            Example("CM133", Key.Enter, "- a\n  b|", "- a\n  b\n  |"),
            Example("CM136", Key.Enter, "- hello\nhello|", "- hello\nhello\n|"),
            Example("CM139", Key.Enter, "1. a\n\n   1. b\n\n   2. |", "1. a\n\n   1. b\n\n2. |"),
            Example("CM142", Key.Enter, "1. a\n\n   1. b\n\n   2. |\n\n2. d", "1. a\n\n   1. b\n\n2. |\n\n3. d"),
            Example("CM145", Key.Enter, "1. |x\n2. y", "1.\n2. |x\n3. y"),
            Example("CM146", Key.Enter, "1. x\n2. |y", "1. x\n2.\n3. |y"),
            Example("CM150", Key.Enter, "- ```foo|", "- ```foo|"),
            Example("CM151", Key.Enter, "> - ```foo|", "> - ```foo|"),
            Example("CM155", Key.Enter, "- [ ] item 1\n  - [ ] item 1.1|", "- [ ] item 1\n  - [ ] item 1.1\n  - [ ] |"),
            Example(
                "CM160", Key.Enter,
                "- [ ] item 1\n  - [ ] item 1.1\n    - [ ] item 1.1.1|",
                "- [ ] item 1\n  - [ ] item 1.1\n    - [ ] item 1.1.1\n    - [ ] |",
            ),
            Example("CM165", Key.Enter, " - one\n\t- two|", " - one\n\t- two\n\t- |"),
        )

        private fun deletions() = listOf(
            Example("CM175", Key.Backspace, "one|", "one|"),
            Example("CM178", Key.Backspace, "one\n|", "one\n|"),
            Example("CM181", Key.Backspace, "> |", "|"),
            Example("CM184", Key.Backspace, "> > |", "> |"),
            Example("CM187", Key.Backspace, ">   |", "> |"),
            Example("CM190", Key.Backspace, " - one\n - |", " - one\n   |"),
            Example("CM193", Key.Backspace, "> - one\n> -    |", "> - one\n> - |"),
            Example("CM196", Key.Backspace, " - one\n   |", " - one\n|"),
            Example("CM199", Key.Backspace, "- one\n    - two\n      |", "- one\n    - two\n  |"),
            Example("CM202", Key.Backspace, " - |", "|"),
            Example("CM205", Key.Backspace, "1. one\n2. |", "1. one\n   |"),
            Example("CM208", Key.Backspace, " > - |", " > |"),
            Example("CM211", Key.Backspace, "> |\n> |\n> |", "|\n|\n|"),
            Example("CM214", Key.Backspace, "- Foo\n-\n  |Welcome", "- Foo\n-\n  |Welcome"),
            Example("CM217", Key.Backspace, "- \na |b", "- \na |b"),
            Example("CM220", Key.Backspace, "  - one\n  - |", "  - one\n\t|"),
        )
    }
}
