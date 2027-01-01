package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class HbFocusIndicationTest {
    @Test
    fun aWindowWithoutTheDesktopObserverTracksItsOwnInputMode() = runComposeUiTest {
        var mode by mutableStateOf(InputMode.Touch)
        val manager = object : InputModeManager {
            override val inputMode: InputMode get() = mode
            override fun requestInputMode(inputMode: InputMode): Boolean {
                mode = inputMode
                return true
            }
        }
        var visible = true
        setContent {
            CompositionLocalProvider(LocalInputModeManager provides manager) {
                val showKeyboardFocus = HbFocusIndication.keyboardNavigation
                SideEffect { visible = showKeyboardFocus }
            }
        }
        runOnIdle {
            assertFalse(visible)
            manager.requestInputMode(InputMode.Keyboard)
        }
        runOnIdle {
            assertTrue(visible)
            manager.requestInputMode(InputMode.Touch)
        }
        runOnIdle { assertFalse(visible) }
    }
}
