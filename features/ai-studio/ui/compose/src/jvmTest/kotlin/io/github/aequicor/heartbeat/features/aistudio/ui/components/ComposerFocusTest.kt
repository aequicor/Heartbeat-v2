package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerFocusTest {

    @Test
    fun temporaryFocusKeepsTheEditingPositionButAnOutsideClickShowsThePreview() =
        runDesktopComposeUiTest(800, 440) {
            val source = "До **слова** после"
            val caret = TextRange(source.indexOf("лов"))
            val state = TextFieldState(source, caret)
            setContent {
                HbTheme {
                    val focus = remember { ComposerFocus() }
                    var active by remember { mutableStateOf(false) }
                    Box(focus.observeChat(Modifier.fillMaxSize().testTag("chat"), LocalFocusManager.current)) {
                        AuroraMarkdownField(
                            state, {}, touch = false, canSend = true, maxTextHeight = 150.dp, focused = active,
                            referenceDraftId = "chat", referenceProjectId = null, references = null, onAction = {},
                            modifier = Modifier.width(620.dp).onFocusChanged { active = it.isFocused },
                            chatFocus = focus,
                        )
                        Box(Modifier.align(Alignment.BottomEnd).size(50.dp).testTag("menu").focusable())
                    }
                }
            }
            val field = onNodeWithContentDescription("Сообщение")
            field.focus()
            assertEquals(source, field.text())
            val selection = TextRange(9, 6)
            state.edit { this.selection = selection }
            onNodeWithTag("menu").focus()
            assertEquals(source, field.text())
            assertEquals(selection, state.selection)
            field.focus()
            assertEquals(selection, state.selection)
            state.edit { this.selection = caret }
            onNodeWithTag("chat").performMouseInput { click(center) }
            assertEquals("До слова после", field.text())
            field.focus()
            assertEquals(source, field.text())
            assertEquals(caret, state.selection)
            verifyInlineCodeFocus(field, state)
            val link = "[сайт](https://example.org)"
            val message = "$link\nДальше"
            state.edit {
                replace(0, length, message)
                this.selection = TextRange(link.length - 1)
            }
            field.performTextInput("/v2")
            val edited = state.selection
            onNodeWithTag("chat").performMouseInput { click(center) }
            assertEquals("сайт\nДальше", field.text())
            field.focus()
            assertEquals(edited, state.selection)
            assertTrue("/v2" in field.text())
            onNodeWithTag("chat").performMouseInput { click(center) }
            val layouts = mutableListOf<TextLayoutResult>()
            field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
            val layout = layouts.single()
            val point = layout.getCursorRect(layout.layoutInput.text.text.indexOf("Дальше") + 2).center
            field.performMouseInput { advanceEventTime(700); click(point) }
            field.performTextInput("X")
            assertEquals("[сайт](https://example.org/v2)\nДаXльше", state.text.toString())
        }

    @Test
    fun aScrolledCodeSpanSurvivesAMenuInLightAndDarkThemes() {
        for (appearance in listOf(HbAppearance.Light, HbAppearance.Dark)) {
            runDesktopComposeUiTest(800, 440) {
                val prefix = "Строка\n".repeat(25)
                val source = "$prefix\nДо `text` после"
                val caret = TextRange(source.indexOf("xt"))
                val state = TextFieldState(source, caret)
                setContent {
                    HbTheme(appearance = appearance) {
                        val focus = remember { ComposerFocus() }
                        var active by remember { mutableStateOf(false) }
                        Box(focus.observeChat(Modifier.fillMaxSize().testTag("chat"), LocalFocusManager.current)) {
                            AuroraMarkdownField(
                                state, {}, touch = false, canSend = true, maxTextHeight = 110.dp, focused = active,
                                referenceDraftId = "scroll", referenceProjectId = null, references = null,
                                onAction = {},
                                modifier = Modifier.width(520.dp).onFocusChanged { active = it.isFocused },
                                chatFocus = focus,
                            )
                            Box(Modifier.align(Alignment.BottomEnd).size(50.dp).testTag("menu").focusable())
                        }
                    }
                }
                val field = onNodeWithContentDescription("Сообщение")
                val bar = onNodeWithContentDescription("Прокрутка сообщения")
                fun progress() = bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
                field.focus()
                waitForIdle()
                val before = progress()
                assertTrue(before > 0f)
                assertTrue("`text`" in field.text())
                onNodeWithTag("menu").focus()
                assertTrue("`text`" in field.text())
                field.focus()
                waitForIdle()
                assertEquals(before, progress(), .01f)
                assertEquals(caret, state.selection)
                onNodeWithTag("chat").performMouseInput { click(center) }
                assertTrue("До text после" in field.text())
                assertEquals(source, state.text.toString())
            }
        }
    }

    private fun ComposeUiTest.verifyInlineCodeFocus(field: SemanticsNodeInteraction, state: TextFieldState) {
        val code = "До `text` после"
        val inside = TextRange(code.indexOf("xt"))
        state.edit {
            replace(0, length, code)
            this.selection = inside
        }
        assertEquals(code, field.text())
        onNodeWithTag("menu").focus()
        assertEquals(code, field.text())
        field.focus()
        assertEquals(inside, state.selection)
        onNodeWithTag("chat").performMouseInput { click(center) }
        assertEquals("До text после", field.text())
        field.focus()
        assertEquals(code, field.text())
    }

    private fun SemanticsNodeInteraction.focus() {
        performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
    }

    private fun SemanticsNodeInteraction.text(): String {
        val result = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(result)) }
        return result.single().layoutInput.text.text
    }
}
