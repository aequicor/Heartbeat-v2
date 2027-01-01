package io.github.aequicor.heartbeat.shell.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.WorkspaceRegistration
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class WorkspaceLayoutTest {
    private val spaces = listOf(
        WorkspaceRegistration(AppRoute("chat"), "Чат", HbIconGlyph.ChatWorkspace, 1),
        WorkspaceRegistration(AppRoute("settings"), "Настройки", HbIconGlyph.SettingsWorkspace, 2, inFooter = true),
    )

    @Test
    fun phoneGetsFullWidthAndRotatingPreservesTheMountedEditor() = runDesktopComposeUiTest(1280, 720) {
        var width by mutableIntStateOf(320)
        var density by mutableStateOf(HbDensity.Touch)
        var selected by mutableStateOf("chat")
        val opened = mutableListOf<String>()
        setContent {
            HbTheme(appearance = HbAppearance.Dark, density = density) {
                WorkspaceLayout(
                    workspaces = spaces,
                    activeFeature = selected,
                    showPanelShadow = false,
                    onOpen = {
                        selected = it.featureId
                        opened += selected
                    },
                    modifier = Modifier.width(width.dp),
                ) {
                    var text by remember { mutableStateOf("") }
                    Box(Modifier.fillMaxSize().testTag("page")) {
                        HbTextField(text, { text = it }, label = "Черновик")
                    }
                }
            }
        }

        val page = onNodeWithTag("page")
        val field = onNodeWithContentDescription("Черновик")
        page.assertWidthIsEqualTo(320.dp)
        onNodeWithText("Мастер скилов").assertIsDisplayed()
        onNodeWithText("Чат").assertIsSelected()
        field.performTextInput("Проверка")
        runOnIdle { width = 640 }
        page.assertWidthIsEqualTo(584.dp)
        field.assertTextContains("Проверка")
        runOnIdle { width = 639 }
        page.assertWidthIsEqualTo(639.dp)
        runOnIdle { width = 320 }
        onNodeWithText("Настройки").performClick().assertIsSelected()
        runOnIdle {
            assertEquals(listOf("settings"), opened)
            density = HbDensity.Dense
        }
        page.assertWidthIsEqualTo(264.dp)
        field.assertTextContains("Проверка")
    }
}
