package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ConflictPolicyTest {

    @Test
    fun selectingContinueAndRestoreUpdatesTheExperiment() = runComposeUiTest {
        var input by mutableStateOf(Experiment("project"))

        setContent {
            HbTheme {
                RunSettings(input) { input = it }
            }
        }

        onNode(hasText("Остановить и показать выбор") and hasClickAction()).performClick()
        onNode(hasText("Продолжить, затем восстановить папку") and hasClickAction()).performClick()
        waitForIdle()

        assertEquals(ConflictPolicy.ContinueAndRestore, input.conflictPolicy)
    }
}
