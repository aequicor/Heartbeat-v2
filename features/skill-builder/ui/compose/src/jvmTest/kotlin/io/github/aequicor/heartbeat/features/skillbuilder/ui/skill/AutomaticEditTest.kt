package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class AutomaticEditTest {

    private val dispatchers = SkillDispatchers(Dispatchers.IO, Dispatchers.Default)
    private val parent = Hypothesis(
        "Правила карточки", "Исходный промпт", description = "Предыдущая процедура",
        files = mapOf("AGENTS.md" to "До доработки"), version = 2, throughRepeatLimit = 4,
    )
    private val feedback = "Проверь потерянные действия"
    private val proposal = parent.copy(
        name = "Уточнение действий", description = "Сохраняем все действия", version = 4, parentVersion = 2,
        files = mapOf("AGENTS.md" to "После доработки"),
        conversation = listOf(Hypothesis.Exchange(feedback, "Сохраняем все действия")),
    )
    private val input = Experiment(
        "project", prompt = parent.prompt, hypotheses = listOf(parent),
        drafts = mapOf(parent.id to parent.copy(name = "Несохранённый черновик")),
    )
    private val state = SkillState(
        current = input, busy = "Доработка", step = SkillState.Step.Hypotheses,
        automaticEdit = AutomaticEdit(parent, feedback), before = mapOf("AGENTS.md" to "Текст проекта"),
    )

    @Test
    fun editorHasOnlyOneLiveStatusAndCanStopTheRun() = runDesktopComposeUiTest(1200, 820) {
        val actions = mutableListOf<SkillAction>()
        val title = "Доработка гипотезы · версия 2"
        setContent {
            HbTheme {
                SkillScreen(state.copy(busy = title, runningStage = SkillState.Stage.Generation), dispatchers) {
                    actions += it
                }
            }
        }
        onAllNodesWithText(title).assertCountEquals(1)
        onAllNodesWithText("Журнал").assertCountEquals(1)
        onAllNodesWithText("Остановить").assertCountEquals(1)
        onNodeWithText("Остановить").performClick()
        waitForIdle()
        assertEquals(1, actions.count { it == SkillAction.Stop })
    }

    @Test
    fun liveProposalUsesParentAndDoesNotOfferOrDispatchEdits() = runDesktopComposeUiTest(1024, 720) {
        var active by mutableStateOf(state)
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { Hypotheses(active, input, dispatchers) { actions += it } } }

        onNodeWithText("Правила карточки · Версия 2").assertExists()
        onNodeWithText(parent.description).assertExists()
        onNodeWithText(feedback).assertExists()
        onNodeWithText("Несохранённый черновик").assertDoesNotExist()
        onNodeWithText("После доработки").assertDoesNotExist()
        onNodeWithContentDescription("Закрыть").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
        active = state.copy(automaticEdit = AutomaticEdit(parent, feedback, proposal))
        waitForIdle()

        onNodeWithText("Уточнение действий · Версия 4").assertExists()
        onAllNodesWithText(feedback).assertCountEquals(1)
        onAllNodesWithText(proposal.description).assertCountEquals(1)
        onNodeWithText("До доработки").assertExists()
        onNodeWithText("После доработки").assertExists()
        onNodeWithText("Текст проекта").assertDoesNotExist()
        onNodeWithText("Сохранить").assertDoesNotExist()
        onNodeWithText("Доработать с агентом").assertDoesNotExist()
        onNodeWithText("Сквозная гипотеза").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithContentDescription("Свернуть AGENTS.md").performClick()
        onNodeWithText("После доработки").assertDoesNotExist()
        assertTrue(actions.isEmpty())
    }

    @Test
    fun promptOnlyRefinementShowsTheNewTextAgainstItsParent() = runDesktopComposeUiTest(1100, 720) {
        val revised = proposal.copy(prompt = "Уточни действия карточки", files = parent.files)
        val next = state.copy(automaticEdit = AutomaticEdit(parent, feedback, revised))
        setContent { HbTheme { Hypotheses(next, input, dispatchers) {} } }
        onNodeWithText(revised.prompt).assertExists()
        onNodeWithText("В файлах нет изменений").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun compactEditorShowsRestoredFileWhenProposalDropsAnOverride() = runDesktopComposeUiTest(420, 720) {
        val original = ExecutionResult.Artifacts(configurationBefore = mapOf("AGENTS.md" to "Сохранённый исходник"))
        val row = ExecutionResult("result", parent.id, 1, variant = parent, restored = true, artifacts = original)
        val snapshot = ExecutionSnapshot(input, "hash", results = listOf(row))
        val next = state.copy(
            automaticEdit = AutomaticEdit(parent, feedback, proposal.copy(files = mapOf())),
            run = snapshot,
        )
        setContent { HbTheme { Hypotheses(next, input, dispatchers) { error("Редактирование недоступно") } } }
        onNodeWithText("До доработки").assertExists()
        onNodeWithText("Сохранённый исходник").assertExists()
        onNodeWithText("Текст проекта").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun identicalProposalShowsNoFakeChange() = runDesktopComposeUiTest(860, 630) {
        val next = state.copy(automaticEdit = AutomaticEdit(parent, feedback, proposal.copy(files = parent.files)))
        setContent { HbTheme { Hypotheses(next, input, dispatchers) { error("Редактирование недоступно") } } }
        onNodeWithText("В файлах нет изменений").assertExists()
        onNodeWithContentDescription("Свернуть AGENTS.md").assertDoesNotExist()
    }
}
