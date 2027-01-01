package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class HostedTouchHeaderTest {
    @Test
    fun defaultNamesFitAndProjectSelectionRemainsReachableAtPhoneWidth() = runDesktopComposeUiTest(300, 580) {
        val chat = Screen.Chat("new", "Новый диалог", "Без проекта")
        val bootstrap = Screen.SessionBootstrapState(Screen.SessionBootstrapState.Project.Ungrouped, id = chat.id)
        val actions = mutableListOf<AiStudioAction>()
        val state = Screen(chat = chat, sessionBootstrap = bootstrap)
        setContent {
            HbTheme(density = HbDensity.Touch) {
                AuroraHeader(state, touch = true, showNavigation = true, onAction = { actions += it })
            }
        }
        for (name in listOf("Новый диалог", "Без проекта")) {
            val results = mutableListOf<TextLayoutResult>()
            onNodeWithText(name, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
            val layout = results.single()
            val extent = layout.multiParagraph.width to layout.multiParagraph.height
            assertFalse(layout.hasVisualOverflow, "$name $extent in ${layout.size}, ${layout.lineCount} lines")
            assertFalse(layout.isLineEllipsized(layout.lineCount - 1), name)
        }
        onNodeWithContentDescription("Изменить проект, Без проекта").performClick()
        runOnIdle { assertEquals(1, actions.count { it == AiStudioAction.LoadBootstrapProjects }) }
    }
}
