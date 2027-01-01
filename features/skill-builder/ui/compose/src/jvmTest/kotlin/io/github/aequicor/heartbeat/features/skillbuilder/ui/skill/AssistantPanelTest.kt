package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChange
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChat
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantMessage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantProposal
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantReport
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image
import ru.aequicor.uikit.tokens.GalleryLanguage
import ru.aequicor.uikit.tokens.LocalGalleryLanguage

@OptIn(ExperimentalTestApi::class)
class AssistantPanelTest {

    private val dispatchers = testSkillDispatchers()
    private val input = Experiment("project", prompt = "Построй таблицу", engine = "test")
    private val state = SkillState(
        current = input, experiments = listOf(input), assistantOpen = true,
        projects = listOf(SkillState.Project("project", "Проект", "/example")),
        engines = mapOf("test" to "Тестовый движок"),
    )
    private val proposal = AssistantProposal(
        id = "first",
        summary = "Предлагаю сверить итог",
        evidence = "Сверка пройдена",
        changes = listOf(
            AssistantChange("expected", "Цель", "Итог", "Сумма", editable = true),
            AssistantChange("run", "Перезапуск", "", "Новая серия", action = true),
        ),
    )

    @Test
    fun headerOpensChatAndKeepsUnsentTextAcrossClose() = runDesktopComposeUiTest(1240, 900) {
        var current by mutableStateOf(state.copy(assistantOpen = false))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                SkillScreen(current, dispatchers) { action ->
                    if (action == Assistant.Toggle) current = current.copy(assistantOpen = !current.assistantOpen)
                    else actions.add(action)
                }
            }
        }
        onNodeWithContentDescription("Запросы агентов").assertExists()
        onNodeWithContentDescription("Агент эксперимента").performClick()
        onNodeWithContentDescription("Отправить").assertIsNotEnabled()
        onNodeWithContentDescription("Сообщение агенту").performTextInput("Изучи отчёт")
        onNodeWithContentDescription("Закрыть чат").performClick()
        onNodeWithContentDescription("Сообщение агенту").assertDoesNotExist()
        onNodeWithContentDescription("Агент эксперимента").performClick()
        onNodeWithContentDescription("Сообщение агенту").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(Assistant.Send(input.id, "Изучи отчёт"), actions.filterIsInstance<Assistant>().single())
        onNodeWithContentDescription("Отправить").assertIsNotEnabled()
    }

    @Test
    fun editsStayLocalUntilNewDiffAndOnlyNewProposalCanBeApproved() = runDesktopComposeUiTest(640, 840) {
        var chat by mutableStateOf(AssistantChat(proposal = proposal))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                AssistantLayout(state.copy(assistant = chat), dispatchers, { actions += it }, {}) {}
            }
        }
        onNodeWithText("Сверка пройдена").assertDoesNotExist()
        onNodeWithText("Результаты пробного прогона").performScrollTo().performClick()
        onNodeWithText("Сверка пройдена").assertExists()
        onNodeWithText("Править").performScrollTo().performClick()
        onNodeWithText("Подтвердить").assertDoesNotExist()
        onNodeWithContentDescription("Цель").performTextReplacement("Чистая сумма")
        onNodeWithText("Перезапуск").performScrollTo().performClick()
        onNodeWithText("Обновить diff").performScrollTo().performClick()
        waitForIdle()
        assertEquals(Assistant.Edit("first", mapOf("expected" to "Чистая сумма"), setOf("run")), actions.single())
        runOnIdle {
            val changes = listOf(proposal.changes.first().copy(after = "Чистая сумма"))
            chat = chat.copy(proposal = proposal.copy(id = "second", changes = changes))
        }
        onNodeWithText("Перезапуск").assertDoesNotExist()
        onNodeWithText("Чистая сумма").assertExists()
        onNodeWithText("Подтвердить").performScrollTo().performClick()
        waitForIdle()
        assertEquals(Assistant.Approve("second"), actions.last())
    }

    @Test
    fun structuredValueIsVisibleOnlyInTheEditor() = runDesktopComposeUiTest(1280, 860) {
        val item = AssistantChange("criteria/one", "Критерий", "", "Сверка", editable = true,
            editor = """{"title":"Сверка"}""")
        val chat = AssistantChat(proposal = proposal.copy(changes = listOf(item)))
        val actions = mutableListOf<SkillAction>()
        setContent { HbTheme { AssistantLayout(state.copy(assistant = chat), dispatchers, { actions += it }, {}) {} } }
        onNodeWithText(item.after).assertExists()
        onNodeWithText(item.editor).assertDoesNotExist()
        onNodeWithText("Править").performClick()
        onNodeWithText("Можно уточнить в сообщении или изменить JSON").assertExists()
        onNodeWithText(item.editor).assertExists()
        val changed = """{"title":"Возвраты"}"""
        onNodeWithContentDescription(item.title).performTextReplacement(changed)
        onNodeWithText("Обновить diff").performScrollTo().performClick()
        waitForIdle()
        assertEquals(Assistant.Edit("first", mapOf(item.id to changed), setOf()), actions.single())
    }

    @Test
    fun rejectionCollapsesTheBranchAndKeepsTheQuestion() = runDesktopComposeUiTest(940, 820) {
        val instruction = AssistantMessage(text = "Как улучшить итог?", user = true)
        val response = AssistantMessage(text = "Проверить цены")
        var chat by mutableStateOf(AssistantChat(messages = listOf(instruction, response), proposal = proposal))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                AssistantLayout(state.copy(assistant = chat), dispatchers, { actions += it }, {}) {}
            }
        }
        onNodeWithText("Отклонить").performScrollTo().performClick()
        runOnIdle {
            assertEquals(Assistant.Reject("first"), actions.single())
            chat = chat.copy(
                proposal = null,
                messages = listOf(instruction, response.copy(rejected = true),
                    AssistantMessage(text = "Прошлые действия", rejected = true)),
            )
        }
        onNodeWithText("Как улучшить итог?").assertExists()
        onNodeWithText("Проверить цены").assertDoesNotExist()
        onNodeWithText("Отклонено").performClick()
        onNodeWithText("Проверить цены").assertExists()
        onNodeWithText("Прошлые действия").assertExists()
        onNodeWithText("Подтвердить").assertDoesNotExist()
        onNodeWithText("Отклонено").performScrollTo().performClick()
        onNodeWithText("Проверить цены").assertDoesNotExist()
        onNodeWithText("Прошлые действия").assertDoesNotExist()
        onNodeWithText("Как улучшить итог?").assertExists()
        onNodeWithContentDescription("Сообщение агенту").performTextInput("Продолжим")
        onNodeWithContentDescription("Сообщение агенту").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(Assistant.Send(input.id, "Продолжим"), actions.last())
    }

    @Test
    fun optionsAndStreamingKeepTheComposerAndStopAvailable() = runDesktopComposeUiTest(640, 700) {
        val question = AssistantMessage(text = "Что проверить?", options = listOf("Суммы", "Скидки"))
        var chat by mutableStateOf(AssistantChat(messages = listOf(question)))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                AssistantLayout(state.copy(assistant = chat), dispatchers, { actions += it }, {}) {}
            }
        }
        onNodeWithText("Суммы").performClick()
        runOnIdle {
            assertEquals(Assistant.Send(input.id, "Суммы"), actions.single())
            chat = chat.copy(running = true, activity = listOf(Activity("live", "Чат", "message", "Читаю отчёт")))
        }
        onNodeWithText("Читаю отчёт").assertExists()
        onNodeWithContentDescription("Сообщение агенту").assertExists()
        onNodeWithContentDescription("Остановить").performClick()
        waitForIdle()
        assertEquals(Assistant.Stop, actions.last())
    }

    @Test
    fun activeStageAndLiveBadgeAtBothWidthsAndThemes() {
        val calls = listOf(
            Activity("shell", "Агент эксперимента", "tool", "Команда", "$ rg \"token\" src\n> git status"),
            Activity("search", "Агент эксперимента", "tool", "Завершил поиск", "Запрос · dropdown guidelines"),
        )
        val question = AssistantMessage(text = "Проверь компоненты", user = true)
        val waiting = AssistantChat(messages = listOf(question), running = true)
        for (width in listOf(320, 1280)) runDesktopComposeUiTest(width, 740) {
            var chat by mutableStateOf(waiting)
            var appearance by mutableStateOf(HbAppearance.Light)
            var language by mutableStateOf(GalleryLanguage.Russian)
            setContent {
                HbTheme(appearance = appearance) {
                    CompositionLocalProvider(LocalGalleryLanguage provides language) {
                        AssistantLayout(state.copy(assistant = chat), dispatchers, {}, {}) {}
                    }
                }
            }
            for (mode in listOf(HbAppearance.Light, HbAppearance.Dark)) {
                runOnIdle { appearance = mode }
                for (locale in GalleryLanguage.entries) {
                    runOnIdle { language = locale }
                    onNodeWithTag("request-dots", useUnmergedTree = true).assertExists()
                    onNodeWithText("Готовлю ответ…").assertDoesNotExist()
                }
                runOnIdle { language = GalleryLanguage.Russian; chat = waiting.copy(activity = calls) }
                onNodeWithTag("tool-search").performClick()
                onNodeWithTag("tool-shell").performClick()
                onNodeWithText("Запрос · dropdown guidelines").assertExists()
                onNodeWithText("rg \"token\" src\ngit status", useUnmergedTree = true).assertExists()
                onNodeWithTag("tool-search").performMouseInput { moveTo(center) }
                mainClock.advanceTimeBy(1100)
                waitForIdle()
                onNodeWithTag("message-menu-live-assistant").assertExists()
                System.getenv("HEARTBEAT_ASSISTANT_CAPTURE_DIR")?.let { dir ->
                    val file = File(dir, "live-$width-$mode.png")
                    file.parentFile.mkdirs()
                    Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                        checkNotNull(image.encodeToData()).use { data -> file.writeBytes(data.bytes) }
                    }
                }
                onNodeWithTag("tool-search").performClick()
                onNodeWithTag("tool-shell").performClick()
                runOnIdle { chat = waiting }
            }
        }
    }

    @Test
    fun hoveringOverLiveToolsOpensTheBadgeAndExpandsTheSearch() = runDesktopComposeUiTest(660, 1400) {
        val calls = List(10) { index ->
            Activity("q$index", "Агент эксперимента", "tool", "Завершил поиск", "Запрос номер $index")
        }
        val chat = AssistantChat(running = true, activity = calls)
        setContent { HbTheme { AssistantLayout(state.copy(assistant = chat), dispatchers, {}, {}) {} } }
        onNodeWithTag("tool-q3").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        onNodeWithTag("message-menu-live-assistant").performClick()
        onNodeWithText("Развернуть полностью").performClick()
        onNodeWithText("Запрос номер 3").assertExists()
        onNodeWithTag("tool-q3").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(1000)
        onNodeWithTag("message-menu-live-assistant").performClick()
        onNodeWithText("Свернуть полностью").performClick()
        mainClock.advanceTimeBy(800)
        onNodeWithText("Запрос номер 3").assertDoesNotExist()
        onNodeWithTag("tool-q3").assertExists()
    }

    @Test
    fun liveWorkShowsTheLatestThoughtAndTheWorkersSteps() = runDesktopComposeUiTest(640, 700) {
        val thought = Activity(
            "thought", "Агент эксперимента", "reasoning", "Сверяю вторую гипотезу с отчётом", status = "running",
        )
        val step = Activity(
            "worker-step", "Субагент эксперимента", "tool",
            "Сверить отчёт оценщика · Читает report.md", status = "running",
        )
        var chat by mutableStateOf(AssistantChat(running = true, status = "Готовлю ответ…"))
        setContent { HbTheme { AssistantLayout(state.copy(assistant = chat), dispatchers, {}, {}) {} } }
        fun capture(name: String) {
            val output = System.getenv("HEARTBEAT_ASSISTANT_CAPTURE_DIR")?.takeIf { it.isNotBlank() } ?: return
            val file = File(output, "assistant-work-$name.png")
            file.parentFile.mkdirs()
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { data -> file.writeBytes(data.bytes) }
            }
        }

        onNodeWithText("Готовлю ответ…").assertDoesNotExist()
        onNodeWithTag("request-dots", useUnmergedTree = true).assertExists()
        onNodeWithText("Ход работы").assertDoesNotExist()
        capture("idle")
        runOnIdle { chat = chat.copy(activity = listOf(thought)) }
        onNodeWithText(thought.title).assertExists()
        capture("thought")
        runOnIdle { chat = chat.copy(activity = listOf(thought, step)) }
        onNodeWithText(step.title).assertExists()
        onNodeWithText(thought.title).assertExists()
        capture("worker")
        onNodeWithTag("tool-preview-thought").performClick()
        onNodeWithText(thought.title).assertExists()
        onNodeWithText(step.title).assertExists()
        capture("expanded")
    }

    @Test
    fun assistantNeverReplaysWizardActivityWhileWaitingForItsOwnEvents() = runDesktopComposeUiTest(940, 780) {
        val previous = Activity("old", "Исполнение", "tool", "Выполнил CodexPrimaryRuntime", status = "done")
        val trial = Activity("trial", "Исполнение", "tool", "Сверяет таблицу", status = "running")
        val message = Activity("answer", "Чат", "message", "Нашёл расхождение", status = "running")
        val wizard = state.copy(activity = listOf(previous), busy = "Оценка другой серии", seriesRunning = true)
        var chat by mutableStateOf(AssistantChat(running = true, status = "Готовлю ответ…"))
        setContent { HbTheme { AssistantLayout(wizard.copy(assistant = chat), dispatchers, {}, {}) {} } }

        onNodeWithText("Готовлю ответ…").assertDoesNotExist()
        onNodeWithContentDescription("Остановить").assertIsEnabled()
        onNodeWithText(previous.title).assertDoesNotExist()
        onNodeWithText("Ход работы").assertDoesNotExist()

        runOnIdle { chat = chat.copy(activity = listOf(trial)) }
        onNodeWithText(trial.title).assertExists()
        runOnIdle { chat = chat.copy(activity = listOf(trial, message)) }
        onNodeWithText(message.title).assertExists()
        onNodeWithTag("tool-trial").performClick()
        onNodeWithText(trial.title).assertExists()
        onNodeWithText(previous.title).assertDoesNotExist()

        runOnIdle { chat = chat.copy(activity = listOf(), status = null) }
        onNodeWithText("Агент работает…").assertDoesNotExist()
        onNodeWithText("Оценка другой серии").assertDoesNotExist()
        onNodeWithText(previous.title).assertDoesNotExist()
        onNodeWithText("Ход работы").assertDoesNotExist()
    }

    @Test
    fun questionAfterScoringNeverDisplaysEvaluatorJsonInTheChat() = runDesktopComposeUiTest(414, 810) {
        val previous = Activity(
            "evaluation", "Оценка", "message",
            """{"rows":[{"id":1,"level":3,"evidence":"Левый край заголовка совпадает"}]}""",
            status = "done",
        )
        val question = AssistantMessage(text = "Почему такие низкие оценки?", user = true)
        val wizard = state.copy(activity = listOf(previous))
        var chat by mutableStateOf(AssistantChat(
            messages = listOf(question), running = true, status = "Готовлю ответ…",
        ))
        setContent { HbTheme { AssistantLayout(wizard.copy(assistant = chat), dispatchers, {}, {}) {} } }

        fun assertNoEvaluation() {
            onNodeWithText("rows", substring = true).assertDoesNotExist()
            onNodeWithText("Левый край заголовка", substring = true).assertDoesNotExist()
        }
        onNodeWithText(question.text).assertExists()
        onNodeWithText("Готовлю ответ…").assertDoesNotExist()
        assertNoEvaluation()
        onNodeWithText("Ход работы").assertDoesNotExist()
        val read = Activity("read", "Мастер", "tool", "Изучаю отчёт")
        runOnIdle { chat = chat.copy(activity = listOf(read)) }
        onNodeWithText(read.title).assertExists()
        onNodeWithTag("tool-read").performClick()
        assertNoEvaluation()
        val answer = AssistantMessage(text = "Нет правой колонки и пункта \"Profile\".", activity = listOf(read))
        runOnIdle { chat = AssistantChat(messages = listOf(question, answer)) }
        onNodeWithText(answer.text).assertExists()
        onNodeWithText("&quot;", substring = true).assertDoesNotExist()
        assertNoEvaluation()
        assertEquals(previous, wizard.activity.single())
    }

    @Test
    fun failedMessageCanBeEditedAndResentWithOnlyTheDeferredImage() = runDesktopComposeUiTest(1024, 840) {
        val data = Files.createTempDirectory("assistant-attachments-")
        val source = Files.createTempDirectory("assistant-images-")
        val store = SkillAttachmentFiles(data)
        val files = listOf("11.png", "12.png").map { name ->
            val file = source.resolve(name)
            check(ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", file.toFile()))
            store.import(file.toString(), "assistant")
        }
        val request = AssistantMessage(text = "Повтори", user = true, files = files)
        var current by mutableStateOf(state.copy(assistant = AssistantChat(unsent = request)))
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                CompositionLocalProvider(LocalSkillAttachmentFiles provides store) {
                    AssistantLayout(current, dispatchers, { action ->
                        if (action == Assistant.Toggle) current = current.copy(assistantOpen = false)
                        else actions += action
                    }, {}) {}
                }
            }
        }
        onNodeWithTag("draft-file-${files.first().id}").performClick()
        onNodeWithTag("remove-${files.first().id}").performClick()
        onNodeWithTag("draft-file-${files.last().id}").performClick()
        onNodeWithTag("file-deferred").performClick()
        onNodeWithTag("file-confirm").performClick()
        onNodeWithContentDescription("Закрыть чат").performClick()
        runOnIdle { current = current.copy(assistantOpen = true) }
        onNodeWithTag("draft-file-${files.first().id}").assertDoesNotExist()
        onNodeWithContentDescription("Отправить").performClick()
        val corrected = files.last().copy(deferred = true)
        assertEquals(Assistant.Send(input.id, "Повтори", listOf(corrected)), actions.single())
        data.toFile().deleteRecursively()
        source.toFile().deleteRecursively()
    }

    @Test
    fun attachmentOnlyMessageIsBoundToCurrentExperiment() = runDesktopComposeUiTest(426, 460) {
        val file = PromptAttachment(name = "report.md", managedPath = "skill-builder/a/report.md")
        val draft = AssistantDraft().apply { files = listOf(file) }
        val actions = mutableListOf<SkillAction>()
        setContent {
            HbTheme {
                AssistantComposer(state, dispatchers, draft, editing = false) { actions += it }
            }
        }
        onNodeWithContentDescription("Отправить сообщение").assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(Assistant.Send(input.id, "", listOf(file)), actions.single())
        onNodeWithContentDescription("Отправить сообщение").assertIsNotEnabled()
    }

    @Test
    fun staleReportCannotOpenAnUnrelatedRunAndBlockedReviewCanStillBeDismissed() =
        runDesktopComposeUiTest(900, 840) {
            val result = ExecutionResult("report-a", "baseline", 1, reportMarkdown = "Исходные суммы")
            val snapshot = ExecutionSnapshot(input, "fingerprint", results = listOf(result))
            val source = AssistantMessage(text = "Сверил итоги", reportId = result.id)
            val chat = AssistantChat(messages = listOf(source), proposal = proposal)
            var view by mutableStateOf(state.copy(assistant = chat, run = snapshot))
            val actions = mutableListOf<SkillAction>()
            setContent { HbTheme { AssistantLayout(view, dispatchers, { actions += it }, {}) {} } }
            onNodeWithText("Отчёт · Исходное окружение · №1").performClick()
            onNodeWithText("Исходные суммы").assertExists()
            onNodeWithContentDescription("Закрыть").performClick()
            runOnIdle { view = view.copy(run = null, blocked = true) }
            onNodeWithText("Источник · предыдущий отчёт недоступен").assertExists()
            onNodeWithText("Подтвердить").assertIsNotEnabled()
            onNodeWithText("Отклонить").performScrollTo().performClick()
            waitForIdle()
            assertEquals(Assistant.Reject("first"), actions.single())
        }

    @Test
    fun archivedCitationsOpenOnlyTheirOwnReportsAfterRunReplacementAndReopening() =
        runDesktopComposeUiTest(940, 840) {
            val old = AssistantReport(
                executionId = "old", label = "Вариант B", number = 2,
                criteria = listOf("Полнота"), evidence = listOf("Проверены все строки"),
                markdown = "# Архивный отчёт\n\n" + "Детали сверки.\n\n".repeat(40) + "**Итог старой серии**",
                quality = 92.5,
            )
            val latest = ExecutionResult("new", "baseline", 2, reportMarkdown = "Итог новой серии")
            val source = AssistantMessage(text = "Сравнение запусков", reportId = old.executionId,
                reportIds = listOf("old", "new", "old", "missing"))
            val chat = AssistantChat(messages = listOf(source), reports = mapOf(
                "old" to old,
                "new" to old.copy(executionId = "new", label = "Вариант C", markdown = "Неактуальные данные"),
                "missing" to old.copy(executionId = "foreign", label = "Посторонний отчёт"),
            ))
            var view by mutableStateOf(state.copy(assistant = chat, run = ExecutionSnapshot(
                input, "fingerprint", results = listOf(latest),
            )))
            setContent { HbTheme { AssistantLayout(view, dispatchers, {}, {}) {} } }
            val archived = "Предыдущий отчёт · Вариант B · №2"
            onNodeWithText(archived).assertExists()
            onNodeWithText("Источник · предыдущий отчёт недоступен").assertExists()
            onNodeWithText("Посторонний отчёт", substring = true).assertDoesNotExist()
            onNodeWithText("Отчёт · Исходное окружение · №2").performClick()
            onNodeWithText("Итог новой серии").assertExists()
            onNodeWithText("Неактуальные данные").assertDoesNotExist()
            onNodeWithContentDescription("Закрыть").performClick()
            runOnIdle { view = view.copy(assistantOpen = false, run = null) }
            onNodeWithText(archived).assertDoesNotExist()
            runOnIdle { view = view.copy(assistantOpen = true) }
            onNodeWithText(archived).performClick()
            onNodeWithText("Оценка · 92,5%").assertExists()
            onNodeWithText("Полнота").assertExists()
            onNodeWithText("Проверены все строки").assertExists()
            onNodeWithText("Архивный отчёт").assertExists()
            onNodeWithText("Итог старой серии").performScrollTo().assertExists()
            onNodeWithText("Итог новой серии").assertDoesNotExist()
        }

    @Test
    fun assistantFitsWideAndNarrowWindows() {
        for (width in listOf(1440, 1024, 640)) {
            runDesktopComposeUiTest(width, if (width == 640) 1040 else 940) {
                val current = salesExample()
                var appearance by mutableStateOf(HbAppearance.System)
                setContent {
                    HbTheme(appearance = appearance, fontFamily = HbAuroraFont()) {
                        SkillScreen(current, dispatchers) {}
                    }
                }
                val requests = onNodeWithContentDescription("Запросы агентов").fetchSemanticsNode().boundsInRoot
                val robot = onNodeWithContentDescription("Агент эксперимента").fetchSemanticsNode().boundsInRoot
                val send = onNodeWithContentDescription("Отправить").fetchSemanticsNode().boundsInRoot
                val inputBox = onNodeWithContentDescription("Сообщение агенту").fetchSemanticsNode().boundsInRoot
                assertTrue(robot.left >= requests.right && robot.width > 0)
                assertTrue(inputBox.right <= send.left && inputBox.width > 0 && send.height > 0)
                onNodeWithText("Результаты пробного прогона").performScrollTo().performClick()
                onNodeWithText("Подтвердить").performScrollTo().assertIsEnabled()
                val output = System.getenv("HEARTBEAT_ASSISTANT_CAPTURE_DIR")?.takeIf { it.isNotBlank() }
                if (output != null) {
                    val file = File(output, "assistant-$width.png")
                    file.parentFile.mkdirs()
                    fun capture(target: File) {
                        Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                            checkNotNull(image.encodeToData()).use { data -> target.writeBytes(data.bytes) }
                        }
                    }
                    capture(file)
                    for (mode in listOf(HbAppearance.Light, HbAppearance.Dark)) {
                        runOnIdle { appearance = mode }
                        waitForIdle()
                        capture(File(output, "assistant-$width-${mode.name.lowercase()}.png"))
                    }
                }
            }
        }
    }

    private fun salesExample(): SkillState {
        val task = input.copy(
            name = "Продажи по регионам", prompt = "Составь отчёт о продажах по регионам за май.",
            expected = "Таблица по регионам и общий итог.", model = "DeepSeek V4.1 Flash",
            hypotheses = listOf(Hypothesis("B", "Учти возвраты"), Hypothesis("C", "Сверь суммы по регионам")),
        )
        val chat = AssistantChat(
            messages = listOf(
                AssistantMessage(text = "Изучи отчёт, уточни ожидаемый результат с учётом возвратов и перезапусти.",
                    user = true),
                AssistantMessage(text = "В итог попали 600 ₽ возвратов. Должно быть **11 900 ₽** вместо 12 500 ₽.",
                    activity = listOf(Activity("read", "Проверка", "tool", "Сверил суммы по регионам"))),
            ),
            proposal = AssistantProposal(
                id = "sales", summary = "Исходный промпт останется прежним.",
                evidence = "Проверены B и C. Вариант **B** учёл возвраты, итог совпал с суммой строк.",
                changes = listOf(
                    AssistantChange("expected", "Ожидаемый результат", task.expected,
                        "В каждой строке вычти возвраты из продаж. Итог равен сумме строк.", editable = true),
                    AssistantChange("criteria", "Критерий · Сверка итогов", "",
                        "Итог равен сумме строк после вычета возвратов.", "В исходных критериях нет такой проверки."),
                    AssistantChange("run", "Действие", "",
                        "Сделать готовый отчёт основным без повторного запуска.", action = true),
                ),
            ),
        )
        return state.copy(current = task, experiments = listOf(task), assistant = chat,
            engines = mapOf(task.engine to "DeepSeek Harness"))
    }
}
