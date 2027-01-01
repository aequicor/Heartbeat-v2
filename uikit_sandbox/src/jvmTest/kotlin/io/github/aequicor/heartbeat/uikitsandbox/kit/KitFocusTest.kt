package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class KitFocusTest {

    @Test
    fun keyboardIndicationIsSeparateFromRestingAndPointerBorders() = runDesktopComposeUiTest(700, 900) {
        var indicator = 0
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                val focus = HbTheme.colors.focus.toArgb()
                SideEffect { indicator = focus }
                Column {
                    ToolCallCard("Поиск", "grep", Modifier.testTag("tool"), onExpandedChange = {})
                    ApprovalCard("Запись", "file", Modifier.testTag("approval"), onApprove = {})
                    ContextMeter("Контекст", 10, 30, Modifier.testTag("meter"), onClick = {})
                    CommandPalette("", {}, emptyList(), Modifier.testTag("palette"))
                }
            }
        }

        val controls = mapOf(
            "tool" to onNodeWithText("Поиск"),
            "approval" to onNodeWithText("Разрешить"),
            "meter" to onNodeWithText("Контекст"),
            "palette" to onNode(hasSetTextAction()),
        )
        fun edge(tag: String): List<Int> {
            val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
            return (0..2).map { y -> pixels[pixels.width / 2, y].toArgb() }
        }

        val resting = controls.keys.associateWith { edge(it) }
        for ((tag, target) in controls) {
            target.requestFocus().assertIsFocused()
            // Aurora draws a keyboard indicator inside directly clickable surfaces only.
            val expected = resting.getValue(tag).toMutableList()
            if (tag == "tool" || tag == "meter") expected[1] = indicator
            assertEquals(expected, edge(tag), tag)
        }
        for ((tag, target) in controls) {
            target.performMouseInput { moveTo(center); press() }
            val pressed = edge(tag)
            assertEquals(resting.getValue(tag)[0], pressed[0], tag)
            assertEquals(pressed[2], pressed[1], "Extra border on press: $tag")
            target.performMouseInput { release() }
            val released = edge(tag)
            assertEquals(resting.getValue(tag)[0], released[0], tag)
            assertEquals(released[2], released[1], "Extra border on release: $tag")
        }
    }
}
