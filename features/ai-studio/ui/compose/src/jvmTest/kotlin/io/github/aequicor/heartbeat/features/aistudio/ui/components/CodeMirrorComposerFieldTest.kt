package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Complement the command comparison with real key routing, default handling and history. */
@OptIn(ExperimentalTestApi::class)
@RunWith(Parameterized::class)
internal class CodeMirrorComposerFieldTest(private val example: CodeMirrorMarkdownCommandTest.Example) {

    @Test
    fun shortcutInChat() = runDesktopComposeUiTest(760, 520) {
        val input = example.input
        val state = TextFieldState(input.replace("|", ""), TextRange(input.indexOf('|')))
        setContent {
            HbTheme {
                AuroraMarkdownField(
                    state, { error("Editing a list must not send a message") }, touch = false,
                    canSend = true, maxTextHeight = 440.dp, focused = true, referenceDraftId = "audit",
                    referenceProjectId = null, references = null, onAction = {}, modifier = Modifier.width(660.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val enter = example.key == Key.Enter
        field.press(example.key, if (enter) Key.ShiftLeft else null)
        val actual = example.marked(state)
        example.record("field", actual)
        assertNotEquals(input, actual, "The field should either apply the command or use native editing")
        field.press(Key.Z, Key.CtrlLeft)
        assertEquals(input, example.marked(state), "Undo must restore the cursor as well as the text")
        if (enter) {
            field.press(Key.Enter, Key.CtrlLeft)
            assertEquals(actual, example.marked(state), "Ctrl+Enter and Shift+Enter should agree")
        }
        val expected = expectedInField()
        if (expected != null) assertEquals(expected, actual, example.id)
    }

    private fun SemanticsNodeInteraction.press(key: Key, modifier: Key?) {
        performKeyInput {
            if (modifier != null) keyDown(modifier)
            pressKey(key)
            if (modifier != null) keyUp(modifier)
        }
    }

    private fun expectedInField(): String? = when (example.id) {
        "CM43", "CM130", "CM136" -> example.input.replace("|", "\n|")
        "CM175" -> "on|"
        "CM178" -> "one|"
        "CM214" -> null
        "CM217" -> "- \na|b"
        else -> example.chatCommand ?: gapExpectation()
    }

    private fun gapExpectation(): String? {
        return when (example.id) {
            "CM94", "CM103", "CM106", "CM109", "CM112", "CM190", "CM202", "CM220" ->
                example.input.substringBeforeLast('\n', "").let { if (it.isEmpty()) "|" else "$it\n|" }
            "CM142" -> example.reference
            "CM150", "CM151" -> example.input.replace("|", "\n|")
            else -> null
        }
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun singleCaretExamples() = CodeMirrorMarkdownCommandTest.examples().filter { sample ->
            sample.input.count { it == '|' } == 1
        }
    }
}
