package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
class AssistantProfileTest {

    private val agent = EngineProfile("deep", "flash", "high", mode = "read-only")
    private val generation = EngineProfile("codex", "mini", "medium", mode = "read-only")
    private val input = Experiment(
        "project", name = "Продажи по регионам", prompt = "Составь отчёт о продажах по регионам.",
        generation = generation, engine = "codex", model = "standard", effort = "medium",
        executionMode = "read-only",
    ).withAssistantProfile(agent)
    private val choices = Stage.entries.associateWith { stage ->
        SkillState.Choices(
            profile = stage.profile(input),
            models = if (stage == Stage.Assistant) {
                mapOf("flash" to "DeepSeek V4.1 Flash", "pro" to "DeepSeek V4.1 Pro")
            } else mapOf("mini" to "Mini", "standard" to "Standard"),
            efforts = mapOf("medium" to "Среднее", "high" to "Высокое"),
            modes = mapOf("read-only" to "Только чтение"),
            supportsMode = true,
        )
    }
    private val state = SkillState(
        projects = listOf(SkillState.Project("project", "Проект", "/example")),
        current = input, experiments = listOf(input), choices = choices, assistantOpen = true,
        engines = mapOf("codex" to "Codex", "deep" to "DeepSeek Harness"),
    )

    @Test
    fun assistantProfileDoesNotReplaceTheIdleWizardStage() = runDesktopComposeUiTest(1024, 850) {
        val dispatchers = testSkillDispatchers()
        val actions = mutableListOf<SkillAction>()
        var current by mutableStateOf(state)
        val settings = "Параметры агентов · Гипотезы · Codex · Mini · Среднее"
        val running = "Параметры агентов · Агент эксперимента · DeepSeek Harness · DeepSeek V4.1 Flash · Высокое"
        setContent { HbTheme { SkillScreen(current, dispatchers) { actions += it } } }
        onNodeWithText("DeepSeek V4.1 Flash").assertExists()
        onNodeWithContentDescription(settings).assertIsEnabled().performClick()
        runOnIdle {
            assertEquals(SkillAction.OpenSettings, actions.last())
            current = state.copy(assistant = state.assistant.copy(running = true))
        }
        onNodeWithContentDescription(running).assertIsNotEnabled()
        onNodeWithContentDescription(settings).assertDoesNotExist()
        onNodeWithText("Расширенные настройки").performScrollTo().performClick()
        onNodeWithText("Параметры агентов").performScrollTo().assertIsNotEnabled()
        runOnIdle { current = state }
        onNodeWithContentDescription(settings).assertIsEnabled()
        onNodeWithText("Параметры агентов").assertIsEnabled()
    }

    @Test
    fun sameModelUnderAnotherProviderHasItsOwnRoute() = runDesktopComposeUiTest(950, 700) {
        val first = """["account","flash"]"""
        val second = """["gateway","flash"]"""
        val profile = agent.copy(model = first)
        val grouped = choices.getValue(Stage.Assistant).copy(
            profile = profile, models = mapOf(first to "Flash", second to "Flash"),
            modelProviders = mapOf(first to "Account", second to "Gateway"),
        )
        val current = state.copy(choices = choices + (Stage.Assistant to grouped))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme { EngineSelectors(current, input, Stage.Assistant) { actions += it } }
        }
        onNodeWithText("Account · Flash").assertIsDisplayed()
        onNodeWithContentDescription("Агент эксперимента · Модель").performClick()
        onNodeWithText("Account").assertIsDisplayed()
        onNodeWithText("Gateway").assertIsDisplayed()
        onAllNodesWithText("Flash")[1].performClick()
        runOnIdle {
            val next = profile.copy(model = second, effort = "")
            assertEquals(SkillAction.Configure(Stage.Assistant, next), actions.single())
        }
    }

    @Test
    fun keyboardSkipsProviderHeadings() = runDesktopComposeUiTest(480, 700) {
        val grouped = choices.getValue(Stage.Assistant).copy(
            models = mapOf("flash" to "Flash", "pro" to "Pro", "external" to "Other"),
            modelProviders = mapOf("flash" to "Account", "pro" to "Account", "external" to "Gateway"),
        )
        val current = state.copy(choices = choices + (Stage.Assistant to grouped))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme { EngineSelectors(current, input, Stage.Assistant) { actions += it } }
        }
        onNodeWithContentDescription("Агент эксперимента · Модель").performClick()
        onNodeWithText("Account").assertIsDisplayed()
        onNodeWithText("Flash").performKeyInput { pressKey(Key.DirectionDown) }
        onNodeWithText("Pro").performKeyInput { pressKey(Key.DirectionDown) }
        onNodeWithText("Other").performKeyInput { pressKey(Key.Enter) }
        runOnIdle {
            val next = agent.copy(model = "external", effort = "")
            assertEquals(SkillAction.Configure(Stage.Assistant, next), actions.single())
        }
    }

    @Test
    fun narrowDialogSendsModelChangesOnlyToTheAssistant() = runDesktopComposeUiTest(480, 740) {
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                AgentSettingsDialog(state.copy(settingsOpen = true), input) { actions += it }
            }
        }
        val engine = onNodeWithContentDescription("Агент эксперимента · Движок").fetchSemanticsNode().boundsInRoot
        val model = onNodeWithContentDescription("Агент эксперимента · Модель")
        assertTrue(model.fetchSemanticsNode().boundsInRoot.top >= engine.bottom)
        model.performScrollTo().performClick()
        onNodeWithText("DeepSeek V4.1 Pro").performClick()
        runOnIdle {
            val next = agent.copy(model = "pro", effort = "")
            assertEquals(SkillAction.Configure(Stage.Assistant, next), actions.single())
        }
        onNodeWithContentDescription("Гипотезы · Модель").performScrollTo().assertIsEnabled()
        onNodeWithText("Сохранить").assertIsEnabled().performClick()
        runOnIdle { assertEquals(SkillAction.SaveSettings, actions.last()) }
    }

    @Test
    fun settingsShowOneSelectorGroupForEachRole() = runDesktopComposeUiTest(1240, 1560) {
        setContent {
            HbTheme(fontFamily = HbAuroraFont()) {
                AgentSettingsDialog(state.copy(settingsOpen = true), input) {}
            }
        }
        for (stage in Stage.entries) {
            onNodeWithText(stage.label).assertExists()
            for (field in listOf("Движок", "Модель", "Усилие", "Режим безопасности")) {
                onNodeWithContentDescription("${stage.label} · $field").assertIsEnabled()
            }
        }
        val output = System.getenv("HEARTBEAT_ASSISTANT_CAPTURE_DIR")?.takeIf { it.isNotBlank() }
        if (output != null) {
            val file = File(output, "assistant-settings.png")
            file.parentFile.mkdirs()
            Image.makeFromBitmap(onNode(isDialog()).captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { data -> file.writeBytes(data.bytes) }
            }
        }
    }
}
