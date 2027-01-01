package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Failure
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ReplyStatus
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.UserMessage
import ru.aequicor.uikit.chat.WorkStatus

internal class SkillWorkTest {
    @Test
    fun multilineCommandRemainsSelectableSeparatelyFromDiagnostics() {
        val script = "rg \"token\" src\n" + "x".repeat(380) + "\nGet-ChildItem"
        val receipt = "$ " + script.replace("\n", "\n> ") + "\nКод выхода · 0"
        val activity = Activity("run", "Агент эксперимента", "tool", "Выполнил", receipt)
        val event = listOf(activity).skillReply("answer").steps.single().events.single()
        val console = assertIs<ToolContent.Console>(event.content.single())
        assertEquals(script, console.command)
        assertEquals("Код выхода · 0", console.output)
    }

    @Test
    fun assistantStartsWithAnUnnamedStageAndKeepsItsIdentityWhenToolsArrive() {
        val waiting = SkillState.AssistantChat(running = true)
        fun SkillState.AssistantChat.step() =
            assertIs<AgentMessage>(hostedMessages(emptyList(), emptySet()).single()).steps.single()
        val first = waiting.step()
        assertEquals(WorkStatus.Running, first.status)
        assertTrue(first.title.isBlank())
        assertTrue(first.events.isEmpty())
        val search = waiting.copy(activity = listOf(events[2])).step()
        assertEquals(first.id, search.id)
        assertEquals("Поиск по проекту", search.title)
        assertTrue(search.events.single().content.isNotEmpty())
    }

    private val events = listOf(
        Activity("prep", "Исполнение", "message", "Проверю исходники"),
        Activity("read", "Исполнение", "tool", "Прочитал SKILL.md", "Порядок действий", files = listOf("SKILL.md")),
        Activity("search", "Исполнение", "tool", "Завершил поиск «dropdown»"),
        Activity("summary", "Исполнение", "message", "Нашёл меню"),
        Activity("reason", "Исполнение", "reasoning", "Проверяю **состояния**"),
        Activity("run", "Исполнение", "tool", "Проверка", "$ ./gradlew test\nOK"),
        Activity("response", "Исполнение", "message", "Готово"),
    )
    private val feed = ProgressFeed(
        "Опиши меню", "Промпт", events, "Исполнение задачи", live = true, awaitingReply = false,
        stageTabs = true, conversation = "run/baseline/1",
    )
    private val ChatSnapshot.answer: AgentMessage get() = messages.filterIsInstance<AgentMessage>().single()

    @Test
    fun executionIsOneLiveReplyWhoseTrailingTextBecomesTheAnswerOnCompletion() {
        val active = feed.progressTranscript(WorkStage.Execution)
        assertEquals(2, active.messages.size)
        assertEquals("Опиши меню", assertIs<UserMessage>(active.messages.first()).text)
        assertEquals(active.messages.first().id, active.turn?.userId)
        assertEquals(active.answer.id, active.turn?.replyId)
        assertEquals(ReplyStatus.Running, active.answer.status)
        assertEquals("", active.answer.text)
        assertEquals("Проверю исходники", active.answer.interim)
        val steps = active.answer.steps
        assertEquals(listOf("Нашёл меню", "Готово"), steps.map { it.summary })
        assertEquals(listOf(WorkStatus.Completed, WorkStatus.Running), steps.map { it.status })
        assertEquals(listOf(ToolKind.Read, ToolKind.Search, ToolKind.Think, ToolKind.Execute),
            steps.flatMap { it.events }.map { it.kind })
        assertEquals("Файл: SKILL.md", steps.first().events.first().detailLabel)
        val shell = assertIs<ToolContent.Console>(steps.last().events.last().content.single())
        assertEquals("./gradlew test", shell.command)
        assertEquals("OK", shell.output)
        val saved = ExecutionResult("snapshot", "baseline", 1, response = "Готово", restored = true)
        val final = feed.copy(live = false, result = saved).progressTranscript(WorkStage.Execution)
        assertEquals(active.chatId, final.chatId)
        assertEquals(active.messages.map { it.id }, final.messages.map { it.id })
        assertEquals(steps.map { it.id }, final.answer.steps.map { it.id })
        assertEquals("Готово", final.answer.text)
        assertNull(final.answer.steps.last().summary)
        assertNull(final.turn)
        assertEquals(ReplyStatus.Completed, final.answer.status)
    }

    @Test
    fun noPlaceholderOrLeakedExecutorPromptInAnInactiveAssessment() {
        val pending = feed.progressTranscript(WorkStage.Assessment)
        assertTrue(pending.messages.isEmpty())
        assertNull(pending.turn)
        val assessor = feed.copy(evaluating = true, events = events + listOf(
            Activity("prompt", "Оценка", "prompt", "Промпт оценщика", "Проверь критерии"),
            Activity("thought", "Оценка", "reasoning", "Сверяю"),
            Activity("json", "Оценка", "message", """{"rows":[{"score":1}]}"""),
        ))
        val assessment = assessor.progressTranscript(WorkStage.Assessment)
        val execution = assessor.progressTranscript(WorkStage.Execution)
        assertNotEquals(execution.chatId, assessment.chatId)
        assertEquals("Проверь критерии", assessment.messages.first().text)
        assertEquals("thought", assessment.answer.steps.single().events.single().id)
        assertNull(assessment.answer.steps.single().summary)
        assertEquals(ReplyStatus.Running, assessment.answer.status)
        assertEquals("Готово", execution.answer.text)
        assertEquals(ReplyStatus.Completed, execution.answer.status)
        assertNull(execution.turn)
    }

    @Test
    fun loadedAnswerWithoutEventsAndSeparateFailureAreNotLost() {
        val result = ExecutionResult("r", "baseline", 1, response = "Сохранённый ответ")
        val error = Failure(Failure.Stage.Evaluate, Failure.Kind.Error, "Нет отчёта")
        val saved = feed.copy(live = false, events = listOf(), result = result, failure = error)
        val response = saved.progressTranscript(WorkStage.Execution)
        assertEquals("Сохранённый ответ", response.answer.text)
        assertEquals(ReplyStatus.Completed, response.answer.status)
        assertNull(saved.failureFor(WorkStage.Execution))
        assertEquals(error, saved.failureFor(WorkStage.Assessment))
        val stopped = feed.copy(live = false, failure = Failure(Failure.Stage.Execute, Failure.Kind.Cancelled))
        assertEquals(ReplyStatus.Stopped, stopped.progressTranscript(WorkStage.Execution).answer.status)
    }

    @Test
    fun stableTurnIdsAreScopedByRunRepeatAndHypothesis() {
        val experiment = Experiment("project", prompt = "Задача")
        val snapshot = ExecutionSnapshot(experiment, "hash", usesOriginalPrompt = true)
        val state = SkillState(current = experiment, run = snapshot, busy = "Работа",
            activeRepeat = 1, activeEnvironment = "baseline", activity = events)
        val first = state.repeatFeed("baseline", 1).progressTranscript(WorkStage.Execution)
        val second = state.repeatFeed("baseline", 2).progressTranscript(WorkStage.Execution)
        val saved = ExecutionResult("saved", "baseline", 1, response = "Готово", restored = true, activity = events)
        val finished = state.copy(busy = null, run = snapshot.copy(results = listOf(saved)))
        assertEquals(first.chatId, finished.repeatFeed("baseline", 1).progressTranscript(WorkStage.Execution).chatId)
        assertNotEquals(first.chatId, second.chatId)
        val next = hypothesisTranscript("h", listOf(), SkillState.DraftChat("p", "Задача", events = events))
        val after = hypothesisTranscript("h", listOf(Hypothesis.Exchange("Задача", "Готово", events)), null)
        assertEquals(after.messages.map { it.id }, next.messages.map { it.id })
        assertEquals(first.answer.steps.map { it.id }, after.answer.steps.map { it.id })
        assertTrue(after.capabilities.reply && after.capabilities.quotes)
        assertFalse(first.capabilities.reply || first.capabilities.quotes)
    }

    @Test
    fun toolsOnTheSameStageKeepTheirOwnStatusAndSubagentNavigation() {
        val child = Subagent("agent", "Проверка", events = events, activity = Subagent.Activity.Idle)
        val activity = listOf(
            Activity("failed", "Исполнение", "read", "Ошибка", status = "failed"),
            Activity("sub", "Исполнение", "subagent", "Проверка", subagent = child),
        )
        val snapshot = feed.copy(live = false, events = activity).progressTranscript(WorkStage.Execution)
        assertEquals(WorkStatus.Failed, snapshot.answer.steps.single().status)
        val target = snapshot.answer.steps.single().events.last().subagentId
        val attached = snapshot.subagents.single()
        assertEquals(attached.id, target)
        val nested = assertIs<AgentMessage>(attached.history?.single())
        assertEquals("Готово", nested.text)
        assertEquals(2, nested.steps.size)
    }
}
