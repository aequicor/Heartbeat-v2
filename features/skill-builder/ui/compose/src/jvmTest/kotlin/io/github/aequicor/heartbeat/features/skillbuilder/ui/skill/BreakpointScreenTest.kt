package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
internal class BreakpointScreenTest {

    private val card = Hypothesis("Ревью", "Проверь")
    private val input = Experiment("p", hypotheses = listOf(card), repeats = 2)
    private val row = ExecutionResult("run", card.id, 1, review = ExecutionResult.Review.Waiting)
    private val run = ExecutionSnapshot(input, "fingerprint", results = listOf(row))
    private val state = SkillState(current = input, run = run, step = SkillState.Step.Queue, blocked = true)

    @Test
    fun toggleOneAndAllBeforeRun() = runDesktopComposeUiTest(640, 800) {
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    ExecutionQueue(state.copy(run = null, blocked = false), input, { actions += it }, {})
                }
            }
        }
        onNodeWithContentDescription("Брейкпоинт · Ревью · Повтор 2").performScrollTo().performClick()
        onAllNodesWithContentDescription("Действия повтора 2", useUnmergedTree = true)
            .onLast().performScrollTo().performClick()
        onNodeWithText("Поставить на всю серию").performClick()
        assertEquals(listOf<SkillAction>(
            SkillAction.Breakpoint(input.id, card.id, 2, true),
            SkillAction.Breakpoint(input.id, enabled = true),
        ), actions)
    }

    @Test
    fun pausedQueueFitsDesktopAndNarrowWindow() {
        for (width in listOf(1426, 736, 640, 360)) {
            runDesktopComposeUiTest(width, 893) {
                val dispatchers = testSkillDispatchers()
                val first = card.copy(
                    name = "Восстановление логического масштаба по независимым ориентирам",
                    throughRepeatLimit = 1, files = mapOf("AGENTS.md" to "A", "skills/scale/SKILL.md" to "B"),
                )
                val second = Hypothesis("Повторная визуальная сверка по областям интерфейса", "Проверь",
                    throughRepeatLimit = 1)
                val armed = input.copy(
                    name = "beUI Dropdown · меню целиком", breakpoints = mapOf(card.id to setOf(1)),
                    skipBaseline = true, repeats = 1, hypotheses = listOf(first, second), prompt = first.prompt,
                    engine = "local", model = "gpt-6.3-astra", effort = "xhigh",
                )
                val artifacts = ExecutionResult.Artifacts(changedFiles = listOf(
                    "AuroraDropdownMenu.kt", "DropdownMenuPanel.kt", "DropdownMenuState.kt", "ComponentSnippets.kt",
                    "DropdownMenuDemo.kt", "DropdownMenuBehaviorTest.kt", "DropdownMenuVisualTest.kt",
                ))
                val pending = row.copy(variant = first, elapsedMillis = 976000L, artifacts = artifacts)
                val view = state.copy(
                    current = armed, experiments = listOf(armed), engines = mapOf("local" to "Codex"),
                    run = run.copy(inputs = armed, results = listOf(pending)),
                    projects = listOf(SkillState.Project("p", "aurora_compose_uikit", "project")),
                )
                setContent {
                    HbTheme(fontFamily = HbAuroraFont()) {
                        ComposeWindowOverlayHost { SkillScreen(view, dispatchers) {} }
                    }
                }
                onNodeWithText("Продолжить исполнение").assertIsDisplayed()
                onNodeWithText("На брейкпоинте").assertIsDisplayed()
                onNodeWithText("Гипотеза 1").assertIsDisplayed()
                onNodeWithText("В папке aurora_compose_uikit").assertIsDisplayed()
                onNodeWithText("2 файла гипотезы").assertDoesNotExist()
                onNodeWithText("Оставить изменения и завершить").assertDoesNotExist()
                onNodeWithText("Ручная проверка").assertIsDisplayed()
                val output = System.getenv("HEARTBEAT_BREAKPOINT_CAPTURE_DIR")
                if (!output.isNullOrBlank()) {
                    val file = File(output, "review-$width.png")
                    file.parentFile.mkdirs()
                    Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                        checkNotNull(image.encodeToData()).use { file.writeBytes(it.bytes) }
                    }
                }
                val trigger = onAllNodesWithText("Повтор 1").onFirst()
                val before = onNodeWithText("Продолжить исполнение").fetchSemanticsNode().boundsInRoot
                trigger.performClick()
                onNodeWithText("Ручная проверка").assertDoesNotExist()
                assertEquals(before, onNodeWithText("Продолжить исполнение").fetchSemanticsNode().boundsInRoot)
                onNodeWithText("Изменено 9 файлов").performClick()
                onNodeWithText("2 файла гипотезы").assertExists()
                onNodeWithText("7 файлов исполнителя").assertExists()
                onNodeWithText("DropdownMenuPanel.kt").performScrollTo().assertIsDisplayed()
                onNodeWithText("Изменено 9 файлов").performScrollTo().performClick()
                onNodeWithContentDescription("Брейкпоинт · ${second.name} · Повтор 1").performScrollTo()
                    .assertIsDisplayed()
            }
        }
    }

    @Test
    fun opensRevisionChatWithStepsDiffAndFileCompletion() = runDesktopComposeUiTest(1426, 893) {
        val reply = revisionChatExchange()
        val draft = card.copy(
            version = 2, parentVersion = 1, conversation = listOf(reply),
            files = mapOf("AGENTS.md" to "Проверь сохранение выбранной вкладки при возврате."),
        )
        val base = card.copy(files = mapOf("AGENTS.md" to "Проверь переход между вкладками."))
        val current = input.copy(hypotheses = listOf(base), drafts = mapOf(card.id to draft))
        val result = row.copy(review = ExecutionResult.Review.Editing, restored = true, feedback = "Проверить возврат")
        val view = state.copy(
            current = current, experiments = listOf(current), reviewEditor = draft, blocked = false,
            step = SkillState.Step.Hypotheses, run = run.copy(inputs = current, results = listOf(result)),
            projectFiles = listOf("src/Navigation.kt"),
        )
        val actions = mutableListOf<SkillAction>()
        val dispatchers = testSkillDispatchers()
        var appearance by mutableStateOf(HbAppearance.System)
        setContent {
            HbTheme(appearance = appearance, fontFamily = HbAuroraFont()) {
                ComposeWindowOverlayHost { SkillScreen(view, dispatchers) { actions += it } }
            }
        }
        onNodeWithTag("message-exchange-0-agent").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(850)
        onNodeWithTag("toggle-work-exchange-0-agent").performClick()
        onNodeWithText("Сверяю сценарий возврата с результатом проверки.").assertIsDisplayed()
        onNodeWithTag("toggle-work-exchange-0-agent").performClick()
        onNodeWithText("Сверяю сценарий возврата с результатом проверки.").assertDoesNotExist()
        onNodeWithTag("toggle-work-exchange-0-agent").performClick()
        onAllNodesWithText("Diff").onLast().assertIsDisplayed()
        onNodeWithText("Сохранить и перезапустить").assertIsDisplayed()
        onNodeWithText("Контекст проверки").assertIsDisplayed()
        val field = onNodeWithContentDescription("Что ещё изменить?")
        field.performTextInput("/срав")
        onNodeWithText("/сравнить").performClick()
        field.performTextInput("@nav")
        onNodeWithText("@src/Navigation.kt").assertIsDisplayed()
        field.performKeyInput { pressKey(Key.Enter) }
        assertTrue(actions.none { it is SkillAction.SendDraft })
        val output = System.getenv("HEARTBEAT_BREAKPOINT_CAPTURE_DIR")
        if (!output.isNullOrBlank()) {
            val file = File(output, "revision-chat.png")
            fun capture(target: File) {
                Image.makeFromBitmap(onNode(isDialog()).captureToImage().asSkiaBitmap()).use { image ->
                    checkNotNull(image.encodeToData()).use { target.writeBytes(it.bytes) }
                }
            }
            capture(file)
            for (mode in listOf(HbAppearance.Light, HbAppearance.Dark)) {
                runOnIdle { appearance = mode }
                waitForIdle()
                capture(File(output, "revision-chat-${mode.name.lowercase()}.png"))
            }
            runOnIdle { appearance = HbAppearance.System }
        }
        field.performKeyInput { pressKey(Key.Enter) }
        val sent = actions.filterIsInstance<SkillAction.SendDraft>().single().value
        assertTrue(sent.draft.orEmpty().startsWith("Сравни"))
        assertTrue("@src/Navigation.kt" in sent.draft.orEmpty())
    }

    @Test
    fun keyboardControlsOnlyTheFocusedRepeatAndMenuReturnsFocus() = runDesktopComposeUiTest(720, 850) {
        val current = input.copy(repeats = 1, skipBaseline = true)
        val active = state.copy(current = current, run = run.copy(inputs = current))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(active, current, { actions += it }, {}) } } }
        val point = onNodeWithContentDescription("Брейкпоинт · Ревью · Повтор 1")
        val row = onNodeWithText("Повтор 1")
        point.requestFocus().performKeyInput { pressKey(Key.Tab) }
        row.assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Ручная проверка").assertDoesNotExist()
        onNodeWithText("Продолжить исполнение").assertIsDisplayed()
        row.performKeyInput {
            keyDown(Key.ShiftLeft)
            pressKey(Key.Tab)
            keyUp(Key.ShiftLeft)
        }
        point.assertIsFocused()
        val menu = onNodeWithContentDescription("Действия повтора 1")
        menu.requestFocus().performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Пропустить оценку").assertIsDisplayed().performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        menu.assertIsFocused()
        assertTrue(actions.isEmpty())
        menu.performClick()
        onNodeWithText("Пропустить оценку").performClick()
        assertEquals(listOf<SkillAction>(Review("run", Review.Decision.Skip)), actions)
    }

    @Test
    fun editingDoesNotShowPhantomRepeat() = runDesktopComposeUiTest(900, 850) {
        val through = card.copy(throughRepeatLimit = 1)
        val current = input.copy(hypotheses = listOf(through), repeats = 1, skipBaseline = true)
        val result = row.copy(variant = through, review = ExecutionResult.Review.Editing, restored = true,
            response = "Готово", artifacts = ExecutionResult.Artifacts())
        val after = state.copy(current = current, blocked = false,
            run = run.copy(inputs = current, results = listOf(result)))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(after, current, { actions += it }, {}) } } }
        onNodeWithText("Повтор 2").assertDoesNotExist()
        onNodeWithText("Можно продолжить").assertIsDisplayed()
        onNodeWithText("Повтор 1").assertIsDisplayed()
        onNodeWithText("Запустить исправленную версию").assertDoesNotExist()
        onNodeWithText("Доработать гипотезу").assertIsDisplayed()
        onNodeWithText("Продолжить исполнение").performClick()
        assertEquals(SkillAction.ResumeEvaluation, actions.single())
    }

    @Test
    fun reportBelongsToTheCompletedRepeatAndDisclosureOnlyShowsPhases() = runDesktopComposeUiTest(920, 800) {
        val rubric = Rubric(listOf(Criterion(title = "Цвет"), Criterion(title = "Размер")))
        val current = input.copy(
            skipBaseline = true, repeats = 1, rubric = rubric, engine = "local", prompt = card.prompt,
        )
        val result = row.copy(
            review = null, restored = true, variant = card, scores = listOf(1.0, 0.5),
            artifacts = ExecutionResult.Artifacts(changedFiles = listOf("sample.kt")),
        )
        val view = state.copy(
            current = current, blocked = false, engines = mapOf("local" to "Codex"),
            projects = listOf(SkillState.Project("p", "aurora_compose_uikit", "project")),
            run = run.copy(inputs = current, results = listOf(result), rubric = rubric),
        )
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { ComposeWindowOverlayHost { ExecutionQueue(view, current, { actions += it }, {}) } } }
        onNodeWithText("Отчёт сохранён").assertIsDisplayed()
        onNodeWithText("Оценено 2 из 2 критериев.").assertIsDisplayed()
        onNodeWithText("Изменён 1 файл").assertDoesNotExist()
        onNodeWithText("Ручная проверка").assertDoesNotExist()
        onNodeWithText("Повтор 1").performClick()
        onNodeWithText("Ручная проверка").assertIsDisplayed()
        onNodeWithText("Оценка").assertIsDisplayed()
        onNodeWithText("Отчёт сохранён").assertIsDisplayed()
        onNodeWithText("Открыть отчёт").performClick()
        assertEquals(SkillAction.Navigate(SkillState.Step.Comparison, result.id), actions.single())
    }

    @Test
    fun reviewAsksBeforeDiscardingEdits() = runDesktopComposeUiTest(900, 850) {
        val changes = mapOf("panel.kt" to "-old\n+new")
        val actions = mutableListOf<SkillAction>()
        val dispatchers = testSkillDispatchers()
        setContent {
            HbTheme {
                ComposeWindowOverlayHost {
                    SkillScreen(state.copy(manualChanges = changes), dispatchers) { actions += it }
                }
            }
        }
        onNodeWithText("Разблокировать").assertDoesNotExist()
        onNodeWithText("Пропустить оценку").assertDoesNotExist()
        onNodeWithContentDescription("Замечание для доработки гипотезы").assertDoesNotExist()
        onNodeWithText("panel.kt").performClick()
        onNodeWithText("Доработать гипотезу").performClick()
        assertTrue(actions.none { it is Review })
        onNodeWithText("Восстановить и продолжить").performClick()
        assertEquals(Review(row.id, Review.Decision.Edit, changes.keys, changes),
            actions.filterIsInstance<Review>().single())
    }
}

private fun revisionChatExchange(): Hypothesis.Exchange {
    val event = ExecutionResult.Activity(
        "reason", "Обсуждение гипотезы", "reasoning", "Сверяю сценарий возврата с результатом проверки.",
    )
    return Hypothesis.Exchange(
        "После нажатия «Назад» пропадает выбранная вкладка.",
        "Добавил проверку сохранения состояния при возврате. Проверьте изменение в инструкции.",
        listOf(event),
    )
}
