package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ContextMeterTest {

    @Test
    fun percentageRoundsButOnlyTheDisplayedRangeIsClamped() = runDesktopComposeUiTest(540, 280) {
        var used by mutableStateOf(2)
        var selected by mutableStateOf(false)
        var clicks = 0
        setContent {
            HbTheme {
                ContextMeter(
                    label = "Контекст",
                    usedTokens = used,
                    limitTokens = 3,
                    selected = selected,
                    onClick = { clicks++ },
                )
            }
        }

        onNodeWithText("67%").assertIsDisplayed()
        onNode(hasStateDescription("67 процентов контекста использовано")).performClick()
        assertEquals(1, clicks)
        val range = SemanticsProperties.ProgressBarRangeInfo
        onNodeWithContentDescription("2 из 3 токенов", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(range, ProgressBarRangeInfo(2f / 3f, 0f..1f)))
        runOnIdle { used = 5 }
        onNodeWithText("100%").assertIsDisplayed()
        onNodeWithContentDescription("5 из 3 токенов", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(range, ProgressBarRangeInfo(1f, 0f..1f)))
        runOnIdle { selected = true }
        onNodeWithText("Контекст").assertIsSelected()
        onNodeWithText("Выбрано").assertIsDisplayed()
        onNodeWithText("100%").assertDoesNotExist()
    }

    @Test
    fun missingWindowLoadingAndErrorAreDistinctFromZeroUsage() = runDesktopComposeUiTest(540, 280) {
        var limit by mutableStateOf(0)
        var loading by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
        setContent {
            HbTheme(motion = HbMotionPreference.Reduced) {
                ContextMeter("Окно", 0, limit, loading = loading, errorMessage = error)
            }
        }

        val range = SemanticsProperties.ProgressBarRangeInfo
        val anyProgress = onNode(SemanticsMatcher.keyIsDefined(range), useUnmergedTree = true)
        onNodeWithText("Окно").assertIsNotEnabled()
        onNodeWithText("Контекст ещё не создан").assertIsDisplayed()
        anyProgress.assertDoesNotExist()
        runOnIdle { loading = true }
        anyProgress.assert(SemanticsMatcher.expectValue(range, ProgressBarRangeInfo.Indeterminate))
        runOnIdle {
            loading = false
            error = "Лимит неизвестен"
        }
        onNodeWithText("Лимит неизвестен").assertIsDisplayed()
        anyProgress.assertDoesNotExist()
        runOnIdle {
            error = null
            limit = 128
        }
        onNodeWithText("0%").assertIsDisplayed()
        anyProgress.assert(SemanticsMatcher.expectValue(range, ProgressBarRangeInfo(0f, 0f..1f)))
    }
}
