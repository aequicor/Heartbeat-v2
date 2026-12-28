package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
internal class ComposerCatalogLayoutTest : ComposerListFixture() {
    @Test
    fun resizeThemeAndTabKeepTheLogicalSelection() = runDesktopComposeUiTest(880, 640) {
        val source = "До [ссылка](https://example.org/" + "abc".repeat(30) + ")\n```kt\nval x = 1\n```\nПосле"
        val offset = source.indexOf("example") + 3
        val state = TextFieldState(source, TextRange(offset))
        val width = mutableStateOf(620.dp)
        val theme = mutableStateOf(HbAppearance.Light)
        setContent {
            CompositionLocalProvider(LocalCursorBlinkEnabled provides false) {
                HbTheme(appearance = theme.value, fontFamily = HbAuroraFont(), motion = HbMotionPreference.Reduced) {
                    Column {
                        Box(Modifier.size(32.dp).testTag("prev").focusable())
                        AuroraMarkdownField(
                            state, {}, touch = false, canSend = true, maxTextHeight = 490.dp, focused = true,
                            referenceDraftId = "layout", referenceProjectId = null, references = null, onAction = {},
                            modifier = Modifier.width(width.value),
                        )
                        Box(Modifier.size(32.dp).testTag("next").focusable())
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        val previousLines = field.layout().lineCount
        width.value = 225.dp
        assertTrue(field.layout().lineCount > previousLines)
        assertEquals(TextRange(offset), state.selection)
        assertEquals(source, state.text.toString())
        field.performTextInput("X")
        assertEquals(source.replace("example", "exaXmple"), state.text.toString())
        width.value = 620.dp
        val backward = TextRange(state.text.indexOf("После") + 3, state.text.indexOf("val"))
        state.edit { selection = backward }
        val initial = field.layout()
        for (appearance in listOf(HbAppearance.Dark, HbAppearance.Light)) {
            theme.value = appearance
            val layout = field.layout()
            assertEquals(initial.layoutInput.text.text, layout.layoutInput.text.text)
            assertEquals(initial.size, layout.size)
            assertEquals(backward, state.selection)
            val pixels = field.captureToImage().toPixelMap()
            assertTrue(pixels.height > 0)
        }
        state.edit { selection = TextRange(length) }
        field.key(Key.Tab)
        onNodeWithTag("next").assertIsFocused()
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        field.key(Key.Tab, Key.ShiftLeft)
        onNodeWithTag("prev").assertIsFocused()
    }

    @Test
    fun scalingPreservesLetterHitAndVerticalGoal() {
        for (scale in listOf(1f, 1.25f, 2f)) {
            runDesktopComposeUiTest(920, 560) {
                val long = "0123456789012345"
                val source = "**слово**\n$long\nX\n$long"
                val state = TextFieldState(source)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                        HbTheme(fontFamily = HbAuroraFont()) {
                            AuroraMarkdownField(
                                state, {}, touch = false, canSend = true, maxTextHeight = 450.dp, focused = true,
                                referenceDraftId = "scale", referenceProjectId = null, references = null, onAction = {},
                                modifier = Modifier.width(810.dp),
                            )
                        }
                    }
                }
                val field = onNodeWithContentDescription("Сообщение")
                field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
                val bounds = field.layout().getBoundingBox(4)
                field.performMouseInput { click(bounds.center.copy(x = bounds.right - 1f)) }
                field.performTextInput("!")
                assertEquals(source.replace("слово", "слово!"), state.text.toString())
                state.edit { selection = TextRange(state.text.indexOf(long) + 8) }
                repeat(2) { field.key(Key.DirectionDown) }
                assertEquals(TextRange(state.text.lastIndexOf(long) + 8), state.selection)
            }
        }
    }

    @Test
    fun paragraphNavigationAndHeaderClickPreserveTextMetrics() {
        val modifier = if (System.getProperty("os.name").startsWith("Mac")) Key.AltLeft else Key.CtrlLeft
        withList("До\nдлинная строка\nПосле") { field, state ->
            field.key(Key.DirectionUp, modifier)
            assertEquals(TextRange(state.text.indexOf("После")), state.selection)
            field.key(Key.DirectionUp, modifier)
            assertEquals(TextRange(3), state.selection)
        }
        val source = "## Заголовок\nТекст"
        withList(source) { field, state ->
            val first = field.layout().getBoundingBox(2)
            field.performMouseInput { click(first.center) }
            val active = field.layout()
            assertTrue(active.layoutInput.text.text.startsWith("## "))
            assertEquals(first.height, active.getBoundingBox(5).height, 1f)
            val body = active.getBoundingBox(active.layoutInput.text.text.indexOf("Текст") + 2)
            field.performMouseInput { advanceEventTime(700); click(body.center) }
            assertTrue(!field.layout().layoutInput.text.text.startsWith("## "))
            assertEquals(source, state.text.toString())
        }
    }
}
