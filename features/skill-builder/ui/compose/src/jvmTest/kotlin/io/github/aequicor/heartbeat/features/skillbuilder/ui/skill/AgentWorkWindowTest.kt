package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbProvideWindowCaption
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AgentWorkWindowTest {

    private val variant = Hypothesis("Анализ", "Задача", files = mapOf("AGENTS.md" to "a"))
    private val input = Experiment(
        "project", prompt = "Задача", hypotheses = listOf(variant), skipBaseline = true,
        rubric = Rubric(listOf(Criterion(title = "Критерий"))),
    )
    private val result = ExecutionResult(
        "run", variant.id, 1, restored = true, variant = variant,
        activity = listOf(
            ExecutionResult.Activity("out:1", "Исполнение", "message", "Работа завершена", status = "done"),
        ),
    )
    private val run = ExecutionSnapshot(
        input, "hash", results = listOf(result), rubric = input.rubric, usesVariantPrompt = true,
    )
    private val reportAction = "Открыть отчёт"

    @Test
    fun blockedFolderStillAllowsOpeningExecutionAndReadingTheSavedReply() = runDesktopComposeUiTest(1120, 800) {
        val dispatchers = testSkillDispatchers()
        val interrupted = result.copy(
            restored = false,
            failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Execute, message = "ACP request timed out"),
        )
        var state by mutableStateOf(SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run.copy(results = listOf(interrupted)),
            blocked = true, step = Step.Inputs,
            failure = ExecutionResult.Failure(
                ExecutionResult.Failure.Stage.Restore, message = "Мастер уже работает с этой папкой.",
            ),
        ))
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    SkillScreen(state, dispatchers) { action ->
                        if (action is SkillAction.Navigate) state = state.copy(step = action.step)
                    }
                }
            }
        }

        onNodeWithText("Исполнение").performClick()
        onNodeWithText("Повтор 1").assertExists()
        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithText("Работа завершена").assertExists()
    }

    @Test
    fun agentWorkOpensAboveTheWholeWorkspaceAndClosesOnButton() = runDesktopComposeUiTest(900, 700) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithText(reportAction).assertExists()
        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithText("Анализ · Повтор 1").assertExists()
        onNodeWithText("Работа завершена").assertExists()
        onNodeWithText(reportAction).assertDoesNotExist()

        onNodeWithContentDescription("Закрыть").performClick()
        onNodeWithText("Анализ · Повтор 1").assertDoesNotExist()
        onNodeWithText(reportAction).assertExists()
    }

    @Test
    fun headerOpensLiveWorkDirectlyAndEscapeKeepsTheCurrentStep() = runDesktopComposeUiTest(1160, 800) {
        val actions = mutableListOf<SkillAction>()
        val state = SkillState(
            current = input, experiments = listOf(input), step = Step.Criteria,
            runningStage = SkillState.Stage.Generation, busy = "Создание гипотез", log = listOf("Чтение проекта"),
        )
        val dispatchers = testSkillDispatchers()
        setContent {
            HbTheme {
                ComposeWindowOverlayHost { SkillScreen(state, dispatchers) { actions += it } }
            }
        }
        onNodeWithContentDescription("Журнал").performClick()
        val handle = onNodeWithContentDescription("Правая граница окна «Работа агента»")
        handle.assertExists()
        onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }
        handle.assertDoesNotExist()
        onNodeWithText("Добавить критерий").assertExists()
        assertTrue(actions.none { it == SkillAction.Stop || it is SkillAction.Navigate })
    }

    @Test
    fun agentWorkClosesOnEscape() = runDesktopComposeUiTest(900, 700) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithText("Работа завершена").assertExists()
        onNode(isFocused()).performKeyInput { pressKey(Key.Escape) }

        onNodeWithText("Анализ · Повтор 1").assertDoesNotExist()
        onNodeWithText(reportAction).assertExists()
    }

    @Test
    fun titleBarKeepsHeaderButtonsBelowWindowControls() = runDesktopComposeUiTest(900, 700) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent {
            HbTheme {
                HbProvideWindowCaption(HbWindowCaption(rightInset = 120.dp, height = 32.dp) { _, _ -> }) {
                    ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) }
                }
            }
        }

        onNodeWithContentDescription("Работа агента").performClick()
        val brandBottom = onNodeWithText("Heartbeat Lab").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot.top > brandBottom)
        assertTrue(onNodeWithContentDescription("Развернуть").fetchSemanticsNode().boundsInRoot.top > brandBottom)
        assertTrue(onNodeWithContentDescription("Закрыть").fetchSemanticsNode().boundsInRoot.top > brandBottom)
    }

    @Test
    fun expandOpensConstrainedDialogWithResizableChatAndChanges() = runDesktopComposeUiTest(2200, 1000) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        val title = onNodeWithText("Анализ · Повтор 1")
        val collapsedLeft = title.fetchSemanticsNode().boundsInRoot.left
        val collapsedTop = title.fetchSemanticsNode().boundsInRoot.top

        onNodeWithContentDescription("Развернуть").performClick()
        onNodeWithContentDescription("Свернуть").assertExists()
        val expandedTitle = onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot
        assertTrue(expandedTitle.left > collapsedLeft + 200f)
        assertTrue(expandedTitle.top > collapsedTop + 16f)
        onNodeWithText("Работа завершена").assertExists()
        onNodeWithText("Изменения").assertExists()

        val splitter = onNodeWithContentDescription("Изменить ширину чата")
        val before = splitter.fetchSemanticsNode().boundsInRoot.left
        splitter.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        splitter.performKeyInput { pressKey(Key.DirectionLeft) }
        val after = onNodeWithContentDescription("Изменить ширину чата").fetchSemanticsNode().boundsInRoot.left
        assertTrue(after < before)
    }

    @Test
    fun collapsingExpandedDialogReturnsToWorkLayer() = runDesktopComposeUiTest(1200, 800) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        onNodeWithContentDescription("Свернуть").performClick()

        onNodeWithContentDescription("Развернуть").assertExists()
        onNodeWithText("Анализ · Повтор 1").assertExists()
        onNodeWithText("Работа завершена").assertExists()
    }

    @Test
    fun clickingScrimOutsideExpandedPanelClosesFullscreenOverlay() = runDesktopComposeUiTest(2200, 1000) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        onNodeWithContentDescription("Свернуть").assertExists()

        onRoot().performMouseInput { click(Offset(100f, 500f)) }
        waitForIdle()

        onNodeWithContentDescription("Свернуть").assertDoesNotExist()
        onNodeWithContentDescription("Развернуть").assertExists()
        onNodeWithText("Работа завершена").assertExists()
    }

    @Test
    fun expandedWidthResizesHorizontallyAndIsSavedOnClose() = runDesktopComposeUiTest(2200, 1000) {
        val actions = mutableListOf<SkillAction>()
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent {
            HbTheme {
                ComposeWindowOverlayHost { ExecutionQueue(state, input, { actions += it }, {}) }
            }
        }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        val beforeLeft = onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot.left
        val handle = onNodeWithContentDescription("Правая граница окна «Работа агента»")
        handle.performSemanticsAction(SemanticsActions.SetProgress) { it(1900f) }
        waitForIdle()
        val afterLeft = onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot.left
        assertTrue(afterLeft < beforeLeft - 100f)

        onNodeWithContentDescription("Закрыть").performClick()
        waitForIdle()
        val saved = actions.filterIsInstance<SkillAction.SaveAgentWorkLayout>().lastOrNull()
        assertNotNull(saved)
        assertEquals(1900f, saved.expandedWidthDp)
        assertEquals(0.60f, saved.chatFraction)
    }

    @Test
    fun workLayerBlocksPointerEventsFromReachingBackground() = runDesktopComposeUiTest(1200, 800) {
        var backgroundClicks = 0
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    Box(Modifier.fillMaxSize().clickable { backgroundClicks++ })
                    AgentWorkWindow(
                        "Работа агента", SkillState.AgentWorkLayout(), {}, {},
                        listOf(), WorkStage.Execution,
                    ) { _, _, _ ->
                        Box(Modifier.fillMaxSize().background(Color.White))
                    }
                }
            }
        }

        onRoot().performMouseInput { click(Offset(600f, 400f)) }
        waitForIdle()

        assertEquals(0, backgroundClicks)
    }

    @Test
    fun stageTabsSitInTitleBarRightOfRepeatLabel() = runDesktopComposeUiTest(1400, 800) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        val title = onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot
        val executionTab = onNodeWithText("Исполнение").fetchSemanticsNode().boundsInRoot
        val assessmentTab = onNodeWithText("Оценка").fetchSemanticsNode().boundsInRoot
        assertTrue(executionTab.left > title.right)
        assertTrue(executionTab.top < title.bottom && executionTab.bottom > title.top)
        assertTrue(assessmentTab.left > executionTab.right)
    }

    @Test
    fun unrestoredRepeatDoesNotShowRestorationStatusInWorkWindow() = runDesktopComposeUiTest(900, 700) {
        val unrestored = result.copy(restored = false)
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input),
            run = run.copy(results = listOf(unrestored)), step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithText("Восстановление не подтверждено").assertDoesNotExist()
    }

    @Test
    fun draggedRightBorderFollowsCursorWhileWorkspaceStaysCentered() = runDesktopComposeUiTest(2200, 1000) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        val beforeRight = onNodeWithContentDescription("Правая граница окна «Работа агента»")
            .fetchSemanticsNode().boundsInRoot
        val beforeLeft = onNodeWithContentDescription("Левая граница окна «Работа агента»")
            .fetchSemanticsNode().boundsInRoot
        onRoot().performMouseInput {
            moveTo(Offset(beforeRight.right - 2f, beforeRight.center.y))
            press()
            moveTo(Offset(beforeRight.right + 98f, beforeRight.center.y), delayMillis = 0)
            moveTo(Offset(beforeRight.right + 198f, beforeRight.center.y), delayMillis = 0)
            release()
        }
        waitForIdle()
        val afterRight = onNodeWithContentDescription("Правая граница окна «Работа агента»")
            .fetchSemanticsNode().boundsInRoot
        val afterLeft = onNodeWithContentDescription("Левая граница окна «Работа агента»")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(afterRight.left - beforeRight.left > 180f)
        assertTrue(beforeLeft.left - afterLeft.left > 180f)
    }

    @Test
    fun switchingStageInFullscreenDoesNotSwitchStageInAppWindow() = runDesktopComposeUiTest(1400, 900) {
        val bothStages = result.copy(
            activity = listOf(
                ExecutionResult.Activity("exec:1", "Исполнение", "message", "Вывод исполнителя тест", status = "done"),
                ExecutionResult.Activity("eval:1", "Оценка", "message", "Вывод оценщика тест", status = "done"),
            ),
        )
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input),
            run = run.copy(results = listOf(bothStages)), step = Step.Queue,
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }
        val assessmentTab = hasText("Оценка") and isSelectable()
        val executionTab = hasText("Исполнение") and isSelectable()

        onNodeWithContentDescription("Работа агента").performClick()
        onNode(assessmentTab).performClick()
        onNodeWithText("Вывод оценщика тест").assertExists()

        onNodeWithContentDescription("Развернуть").performClick()
        onNodeWithText("Вывод оценщика тест").assertExists()
        onNode(executionTab).performClick()
        onNodeWithText("Вывод исполнителя тест").assertExists()
        onNodeWithText("Вывод оценщика тест").assertDoesNotExist()

        onNodeWithContentDescription("Свернуть").performClick()
        onNodeWithText("Вывод оценщика тест").assertExists()
        onNodeWithText("Вывод исполнителя тест").assertDoesNotExist()
    }

    @Test
    fun layoutPersistsBetweenWorkDialogReopens() = runDesktopComposeUiTest(2200, 1000) {
        var state by mutableStateOf(
            SkillState(
                projects = listOf(SkillState.Project("project", "Проект", "/example")),
                current = input, experiments = listOf(input), run = run, step = Step.Queue,
            ),
        )
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    ExecutionQueue(state, input, { action ->
                        if (action is SkillAction.SaveAgentWorkLayout) {
                            state = state.copy(
                                agentWorkLayout = SkillState.AgentWorkLayout(
                                    action.expandedWidthDp, action.chatFraction,
                                ),
                            )
                        }
                    }, {})
                }
            }
        }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        onNodeWithContentDescription("Правая граница окна «Работа агента»")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1900f) }
        val splitterDefault = onNodeWithContentDescription("Изменить ширину чата")
            .fetchSemanticsNode().boundsInRoot.left
        val splitter = onNodeWithContentDescription("Изменить ширину чата")
        splitter.performSemanticsAction(SemanticsActions.RequestFocus).assertIsFocused()
        splitter.performKeyInput { pressKey(Key.DirectionLeft) }
        waitForIdle()
        val splitterBefore = onNodeWithContentDescription("Изменить ширину чата")
            .fetchSemanticsNode().boundsInRoot.left
        assertTrue(kotlin.math.abs(splitterBefore - splitterDefault) > 5f)

        onNodeWithContentDescription("Закрыть").performClick()
        waitForIdle()
        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        assertTrue(onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot.left < 250f)
        val splitterAfter = onNodeWithContentDescription("Изменить ширину чата")
            .fetchSemanticsNode().boundsInRoot.left
        assertTrue(kotlin.math.abs(splitterAfter - splitterBefore) < 1f)
    }

    @Test
    fun savedLayoutIsAppliedWhenExpandedDialogOpens() = runDesktopComposeUiTest(2200, 1000) {
        val state = SkillState(
            projects = listOf(SkillState.Project("project", "Проект", "/example")),
            current = input, experiments = listOf(input), run = run, step = Step.Queue,
            agentWorkLayout = SkillState.AgentWorkLayout(expandedWidthDp = 1900f, chatFraction = 0.40f),
        )
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(state, input, {}, {}) } } }

        onNodeWithContentDescription("Работа агента").performClick()
        onNodeWithContentDescription("Развернуть").performClick()
        val titleLeft = onNodeWithText("Анализ · Повтор 1").fetchSemanticsNode().boundsInRoot.left
        val splitterLeft =
            onNodeWithContentDescription("Изменить ширину чата").fetchSemanticsNode().boundsInRoot.left
        assertTrue(titleLeft < 250f)
        assertTrue(splitterLeft < 1100f)
    }
}
