package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RunSettingsTest {

    @Test
    fun transactionalToggleEnablesWholeFolderRestore() = runComposeUiTest {
        var input by mutableStateOf(Experiment("project"))

        setContent {
            HbTheme {
                RunSettings(input) { input = it }
            }
        }

        onNode(hasText("Восстанавливать папку после прогона") and hasClickAction()).performClick()

        assertTrue(input.transactional)
        onNodeWithText("Все изменения в папке за время серии будут отменены", substring = true)
            .assertIsDisplayed()
    }
}
