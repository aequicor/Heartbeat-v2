package io.github.aequicor.heartbeat.features.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.settings.api.SettingsPageDescriptor
import io.github.aequicor.heartbeat.features.settings.api.SettingsPageId
import io.github.aequicor.heartbeat.features.settings.component.SettingsComponent
import io.github.aequicor.heartbeat.navigation.compose.ComposeSettingsPageProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest {
    @Test
    fun compactPageUsesAllRemainingSpaceAndPreservesTheDraftAcrossResizes() = runDesktopComposeUiTest(1280, 640) {
        val settings = Settings()
        val provider = Page()
        var width by mutableIntStateOf(1280)
        setContent {
            HbTheme(appearance = HbAppearance.Dark, density = HbDensity.Touch, textScale = 1.25f) {
                SettingsScreen(settings, setOf(provider), Modifier.width(width.dp))
            }
        }

        onNodeWithText("Найти настройку").assertIsDisplayed()
        onNodeWithContentDescription("Название").performTextInput("Черновик")
        for (narrow in listOf(767, 320, 264)) {
            runOnIdle { width = narrow }
            onNodeWithTag("page").assertWidthIsEqualTo(narrow.dp)
            onNodeWithContentDescription("Название").assertTextContains("Черновик")
            onNodeWithContentDescription("Найти настройку").assertIsDisplayed()
            onNodeWithContentDescription("Разделы настроек").assertIsDisplayed()
        }
        runOnIdle { width = 768 }
        onNodeWithText("Найти настройку").assertIsDisplayed()
        onNodeWithContentDescription("Название").assertTextContains("Черновик")
        runOnIdle { assertEquals(1, settings.parameterReads) }
    }

    @Test
    fun compactDrawerRespectsTheProvidersLeaveDecision() = runDesktopComposeUiTest(320, 640) {
        val settings = Settings()
        val provider = Page()
        setContent {
            HbTheme(appearance = HbAppearance.Light) { SettingsScreen(settings, setOf(provider)) }
        }
        onNodeWithContentDescription("Разделы настроек").performClick()
        onNodeWithText("Движки").performClick()
        runOnIdle {
            assertEquals(1, provider.requests)
            assertEquals("studio", settings.selectedPageId.value?.value)
            provider.canLeave = true
        }
        onNodeWithContentDescription("Разделы настроек").performClick()
        onNodeWithText("Движки").performClick()
        onNodeWithText("Страница engines").assertIsDisplayed()
        onNodeWithContentDescription("Назад в чат").performClick()
        runOnIdle {
            assertEquals(3, provider.requests)
            assertEquals(1, settings.returns)
        }
    }

    @Test
    fun onePageKeepsSearchAndReturnWithoutAnEmptyMenu() = runDesktopComposeUiTest(264, 550) {
        val settings = Settings(single = true)
        val provider = Page().apply { canLeave = true }
        setContent { HbTheme(density = HbDensity.Touch) { SettingsScreen(settings, setOf(provider)) } }
        onNodeWithContentDescription("Разделы настроек").assertDoesNotExist()
        onNodeWithTag("page").assertWidthIsEqualTo(264.dp)
        onNodeWithContentDescription("Найти настройку").performClick()
        onNodeWithContentDescription("Закрыть поиск").performClick()
        onNodeWithContentDescription("Назад в чат").performClick()
        runOnIdle { assertEquals(1, settings.returns) }
    }

    private class Settings(single: Boolean = false) :
        SettingsComponent, ComponentContext by DefaultComponentContext(LifecycleRegistry()) {

        override val pages = buildList {
            add(SettingsPageDescriptor(SettingsPageId("studio"), "ИИ-студия"))
            if (!single) add(SettingsPageDescriptor(SettingsPageId("engines"), "Движки"))
        }
        override val selectedPageId = MutableStateFlow<SettingsPageId?>(pages.first().id)
        override val query = MutableStateFlow("")
        var returns = 0
        var parameterReads = 0

        override fun select(pageId: SettingsPageId) {
            selectedPageId.value = pageId
        }

        override fun consumePageParameters(pageId: SettingsPageId): Map<String, String> {
            parameterReads++
            return mapOf()
        }

        override fun search(query: String) {
            this.query.value = query
        }

        override fun back() {
            returns++
        }
    }

    private class Page : ComposeSettingsPageProvider {
        override val pageIds = setOf("studio", "engines")
        var requests = 0
        var canLeave = false

        override suspend fun requestLeave(pageId: String, context: ComponentContext, leave: () -> Unit) {
            requests++
            if (canLeave) leave()
        }

        @Composable
        override fun Content(pageId: String, context: ComponentContext) {
            var draft by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().testTag("page")) {
                HbText("Страница $pageId")
                HbTextField(draft, { draft = it }, label = "Название")
            }
        }
    }
}
