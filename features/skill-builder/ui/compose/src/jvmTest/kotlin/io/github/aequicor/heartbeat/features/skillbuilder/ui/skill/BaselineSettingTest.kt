package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BaselineSettingTest {

    @Test
    fun uncheckingSkipsTheBaselineRun() = runComposeUiTest {
        var input by mutableStateOf(
            Experiment("project", hypotheses = listOf(Hypothesis(name = "H", prompt = "task"))),
        )

        setContent {
            HbTheme {
                RunSettings(input) { input = it }
            }
        }

        val control = onNode(hasText("Прогон исходного окружения") and hasClickAction())
        control.assertIsOn().performClick()
        waitForIdle()
        assertTrue(input.skipBaseline)
        control.assertIsOff().performClick()
        waitForIdle()
        assertFalse(input.skipBaseline)
    }
}
