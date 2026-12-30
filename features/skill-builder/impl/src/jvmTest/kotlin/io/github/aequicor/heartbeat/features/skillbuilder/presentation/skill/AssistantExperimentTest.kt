package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

internal class AssistantExperimentTest : ExperimentFixture() {

    private fun image(name: String) = PromptAttachment(
        name = name, managedPath = "skill-builder/assistant/$name", mimeType = "image/png",
    )

    @Test
    fun failedImageCanBeRemovedBeforeContinuingTheConversation() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val id = assertNotNull(wizard.state.value.current).id
        agent.draftReply = """{"kind":"Answer","message":"Принято"}"""
        wizard.dispatch(SkillAction.Assistant.Send(id, "Сохрани контекст"))
        val history = wizard.state.value.assistant.messages
        val file = image("unsupported.png")
        agent.onAssistantPrompt = { _, _, prompt ->
            require(prompt.attachedFiles.isEmpty()) { "Агент не поддерживает встроенные вложения." }
        }
        wizard.dispatch(SkillAction.Assistant.Send(id, "Проверь снимок", listOf(file)))
        val failed = wizard.state.value.assistant
        assertNotNull(failed.error)
        assertEquals(history, failed.messages)
        assertEquals(listOf(file), failed.unsent?.files)
        assertEquals("Проверь снимок", failed.unsent?.text)
        wizard.dispatch(SkillAction.Assistant.Send(id, "Продолжай без снимка"))
        val sent = wizard.state.value.assistant
        assertNull(sent.error)
        assertNull(sent.unsent)
        assertEquals(history, sent.messages.take(history.size))
        assertEquals(history.size + 2, sent.messages.size)
        assertTrue("Сохрани контекст" in agent.lastDraftPrompt)
        assertFalse("Проверь снимок" in agent.lastDraftPrompt)
        assertFalse(file.name in agent.lastDraftPrompt)
    }

    @Test
    fun oldUnansweredImagesAndFollowupTextBecomeOneEditableDraft() = withAssistant { connection, dao, agent, _ ->
        val input = dao.list().single()
        val files = listOf(image("11.png"), image("12.png"))
        val history = listOf(AssistantMessage(text = "Изменения применены."))
        val messages = history + files.map { AssistantMessage(text = "", user = true, files = listOf(it)) } +
            AssistantMessage(text = "продолжай", user = true)
        dao.saveAssistant(input.id, Json.encodeToString(AssistantThread(messages)))
        repeat(2) {
            val opened = store(connection, dao, agent)
            opened.dispatch(SkillAction.Load)
            val chat = opened.state.value.assistant
            assertEquals(history, chat.messages)
            assertEquals(files, chat.unsent?.files)
            assertEquals("продолжай", chat.unsent?.text)
        }
        val corrected = files.last().copy(deferred = true)
        agent.onAssistantPrompt = { _, _, prompt -> assertEquals(listOf(corrected), prompt.attachedFiles) }
        agent.draftReply = """{"kind":"Answer","message":"Принято"}"""
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        reopened.dispatch(SkillAction.Assistant.Send(input.id, "продолжай", listOf(corrected)))
        assertNull(reopened.state.value.assistant.error)
        val result = store(connection, dao, agent)
        result.dispatch(SkillAction.Load)
        val saved = result.state.value.assistant
        assertNull(saved.unsent)
        assertEquals(listOf(corrected), saved.messages.flatMap { it.files })
        assertEquals(3, saved.messages.size)
        assertEquals("Принято", saved.messages.last().text)
    }

    @Test
    fun assistantEditAndRejectionDoNotRunAnythingAndApprovalExecutesOnlyTheReviewedDiff() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            initial.dispatch(SkillAction.Assistant.Toggle)
            assertTrue(initial.state.value.assistantOpen)
            val input = assertNotNull(initial.state.value.current)
            agent.draftReply = """
                {"kind":"Proposal","message":"Изменю цель","changes":{"expected":"Уточнение"},"run":"Start"}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Уточни цель и проверь"))
            val first = initial.proposal()
            assertEquals("Уточнение", first.changes.single { it.id == "expected" }.after)
            assertTrue(first.changes.single { it.id == "run" }.action)
            initial.dispatch(SkillAction.Assistant.Edit(first.id, mapOf("expected" to "Не сохранять"), setOf("run")))
            val edited = initial.proposal()
            assertEquals("Не сохранять", edited.changes.single().after)
            assertTrue(edited.id != first.id)
            initial.dispatch(SkillAction.Assistant.Approve(first.id))
            assertEquals(edited, initial.proposal())
            initial.dispatch(SkillAction.Assistant.Reject(edited.id))
            assertNull(initial.state.value.assistant.proposal)
            assertTrue(initial.state.value.assistant.messages.any { it.rejected })
            assertEquals(input, dao.list().single())
            assertNull(dao.currentRun(input.id))
            assertEquals(0, agent.workers)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertNull(reopened.state.value.assistant.proposal)
            reopened.dispatch(SkillAction.Assistant.Send(input.id, "Проверь новый вариант"))
            assertFalse("Не сохранять" in agent.lastDraftPrompt)
            val next = reopened.proposal()
            reopened.dispatch(SkillAction.Assistant.Edit(next.id, mapOf("expected" to "Итоговая цель"), setOf()))
            val review = reopened.proposal()
            assertEquals(input, dao.list().single())
            assertEquals(0, agent.workers)
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(reopened.state.value.assistant.error)
            assertNull(reopened.state.value.assistant.proposal)
            assertEquals("Итоговая цель", reopened.state.value.current?.expected)
            assertEquals("Итоговая цель", dao.currentRun(input.id)?.inputs?.expected)
            assertEquals(Gate.Failed, reopened.state.value.run?.results?.single()?.gate)
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun assistantRejectDropsTheTrialAndCannotBeReplayed() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            val input = assertNotNull(initial.state.value.current)
            agent.assistantScript = {
                if (agent.workers == 0) """{"kind":"Trial","message":"Пробная серия"}"""
                else """{"kind":"Proposal","message":"Готово","run":"Publish"}"""
            }
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Сделай один пробный прогон"))
            val proposal = initial.proposal()
            assertNotNull(dao.trial(agent.lastSnapshot))
            assertNull(dao.currentRun(input.id))
            initial.dispatch(SkillAction.Assistant.Reject(proposal.id))
            assertNull(initial.state.value.assistant.error)
            assertNull(dao.snapshot(agent.lastSnapshot))
            val afterRestart = store(connection, dao, agent)
            afterRestart.dispatch(SkillAction.Load)
            afterRestart.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(afterRestart.state.value.assistant.proposal)
            assertNull(afterRestart.state.value.run)
            assertEquals(input, dao.list().single())
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        }

    @Test
    fun assistantTrialPublishesTheSameReportAndFilesOnceAcrossRestarts() =
        withAssistant(installRules = true) { connection, dao, agent, project ->
            val input = dao.list().single()
            val previous = ExecutionSnapshot(input, "original", rubric = input.rubric)
            val saved = ExecutionResult("old", input.selected.single().id, 1, response = "старый отчёт")
            dao.begin(previous, project.toString(), "old-journal")
            dao.start(previous.id, saved)
            dao.record(saved)
            dao.verified(saved.id)
            dao.release(previous.id)
            agent.assistantScript = {
                if (agent.workers == 0) {
                    """{"kind":"Trial","message":"Проверяю","changes":{"expected":"Проверенная цель"}}"""
                } else {
                    """{"kind":"Proposal","message":"Готово","run":"Publish","applyResult":"${agent.lastExecution}"}"""
                }
            }
            val initial = store(connection, dao, agent)
            initial.dispatch(SkillAction.Load)
            initial.dispatch(SkillAction.Assistant.Send(input.id, "Проверь и предложи установить правила"))
            val review = initial.proposal()
            assertEquals(setOf("expected", "run", "apply"), review.changes.map { it.id }.toSet())
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
            assertEquals(input, dao.list().single())
            assertEquals(previous.id, initial.state.value.run?.id)
            assertEquals("старый отчёт", dao.currentRun(input.id)?.results?.single()?.response)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            val pending = assertNotNull(dao.readAssistant(input.id))

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(review, reopened.proposal())
            reopened.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(reopened.state.value.assistant.error)
            assertNull(reopened.state.value.assistant.proposal)
            val published = assertNotNull(dao.currentRun(input.id))
            assertEquals("Проверенная цель", dao.list().single().expected)
            assertEquals(agent.lastExecution, published.results.single().id)
            assertEquals(listOf(agent.lastExecution), published.appliedResults)
            assertEquals("Keep useful actions.", Files.readString(project.resolve("AGENTS.md")))
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
            assertNull(dao.guardFor(project.toString()))

            // Recreate a stop between committing the receipt and marking the chat proposal as accepted.
            dao.saveAssistant(input.id, pending)
            val restarted = store(connection, dao, agent)
            restarted.dispatch(SkillAction.Load)
            assertNull(restarted.state.value.assistant.proposal)
            restarted.dispatch(SkillAction.Assistant.Approve(review.id))
            assertEquals(published, dao.currentRun(input.id))
            assertEquals(1, agent.workers)
            assertEquals(1, agent.assessments)
        }

    @Test
    fun assistantReadKeepsTheOriginalReportAfterApprovedRerunAndRestart() =
        withAssistant { connection, dao, agent, _ ->
            val previousAgent = RecordedAgent(dao, rewrite = false)
            previousAgent.report = "## Старая проверка\\n\\n**Архивный вывод** для первого запуска."
            val previous = store(connection, dao, previousAgent)
            previous.dispatch(SkillAction.Load)
            val initial = assertNotNull(previous.state.value.current)
            previous.dispatch(SkillAction.Edit(initial.copy(conflictPolicy = ConflictPolicy.ContinueAndRestore)))
            previous.dispatch(SkillAction.RunExperiment)
            val old = assertNotNull(previous.state.value.run, previous.state.value.failure.toString())
            val row = old.results.single()
            assertTrue("Архивный вывод" in row.reportMarkdown)
            assertTrue(row.evidence.isNotEmpty())
            assertNotNull(row.quality)

            val active = store(connection, dao, agent)
            active.dispatch(SkillAction.Load)
            var calls = 0
            agent.assistantScript = {
                if (calls++ == 0) """{"kind":"Read","message":"Открываю отчёт","target":"${row.id}"}"""
                else """{"kind":"Proposal","message":"Предлагаю повторить проверку","run":"Start"}"""
            }
            active.dispatch(SkillAction.Assistant.Send(initial.id, "Прочитай прошлый отчёт и повтори проверку"))
            val proposal = active.proposal()
            assertEquals(2, calls)
            assertEquals(0, agent.workers)
            val message = active.state.value.assistant.messages.single { row.id in it.reportIds }
            assertFalse(message.user)
            active.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(active.state.value.assistant.error)
            assertEquals(1, agent.workers)
            assertNotNull(dao.snapshot(old.id))
            val current = assertNotNull(dao.currentRun(initial.id))
            assertTrue(current.results.single().id != row.id)
            assertFalse("Архивный вывод" in current.results.single().reportMarkdown)
            assertEquals(row.reportMarkdown, active.state.value.assistant.reports[row.id]?.markdown)

            val reloaded = store(connection, dao, agent)
            reloaded.dispatch(SkillAction.Load)
            val chat = reloaded.state.value.assistant
            assertEquals(listOf(row.id), chat.messages.single { it.id == message.id }.reportIds)
            assertEquals(row.id, chat.messages.single { it.id == message.id }.reportId)
            val archive = assertNotNull(chat.reports[row.id])
            val activeResult = current.results.single()
            assertEquals(activeResult.id, chat.messages.last().reportId)
            assertEquals(activeResult.reportMarkdown, chat.reports[activeResult.id]?.markdown)
            assertEquals(row.id, archive.executionId)
            assertEquals(row.reportMarkdown, archive.markdown)
            assertEquals(old.inputs.selected.single().name, archive.label)
            assertEquals(row.number, archive.number)
            assertEquals(old.criteria, archive.criteria)
            assertEquals(row.evidence, archive.evidence)
            assertEquals(row.quality, archive.quality)
            assertEquals(current.id, reloaded.state.value.run?.id)
            assertEquals(1, agent.workers)
        }

    @Test
    fun assistantArchivesMultipleReadTargetsOnlyForTheirOwningExperiment() =
        withAssistant { connection, dao, agent, project ->
            val base = dao.list().single()
            val input = base.copy(repeats = 2, revision = base.revision + 1)
            dao.save(input)
            val previous = dao.previousReports(input, project)
            val rows = previous.results
            val owner = store(connection, dao, agent)
            owner.dispatch(SkillAction.Load)
            var step = 0
            agent.assistantScript = {
                when (step++) {
                    0 -> """{"kind":"Read","message":"Второй повтор","target":"${rows[1].id}"}"""
                    1 -> """{"kind":"Read","message":"Первый повтор","target":"${rows[0].id}"}"""
                    2 -> """{"kind":"Read","message":"Перечитываю","target":"${rows[1].id}@0"}"""
                    3 -> """{"kind":"Trial","message":"Один пробный запуск","changes":{"repeats":1}}"""
                    else -> """{"kind":"Proposal","message":"Сравнил оба повтора","run":"Publish"}"""
                }
            }
            owner.dispatch(SkillAction.Assistant.Send(input.id, "Сравни оба отчёта и подготовь один новый прогон"))
            val proposal = owner.proposal()
            assertEquals(previous.id, dao.currentRun(input.id)?.id)
            val targets = listOf(rows[1].id, rows[0].id)
            val linked = owner.state.value.assistant.messages.single { it.reportIds == targets }
            owner.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(owner.state.value.assistant.error)
            assertNotNull(dao.snapshot(previous.id))
            assertEquals(1, agent.workers)
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val chat = reopened.state.value.assistant
            assertEquals(targets, chat.messages.single { it.id == linked.id }.reportIds)
            for (row in rows) {
                val report = assertNotNull(chat.reports[row.id])
                assertEquals(row.id, report.executionId)
                assertEquals(row.reportMarkdown, report.markdown)
                assertEquals(row.number, report.number)
                assertEquals(row.evidence, report.evidence)
                assertEquals(row.quality, report.quality)
            }
            reopened.dispatch(SkillAction.Create(input.project))
            val other = assertNotNull(reopened.state.value.current)
            assertTrue(input.id != other.id)
            assertTrue(reopened.state.value.assistant.reports.isEmpty())
            var asked = false
            agent.assistantScript = {
                if (!asked) {
                    asked = true
                    """{"kind":"Read","message":"Проверяю доступ","target":"${rows.first().id}"}"""
                } else """{"kind":"Answer","message":"Отчёт недоступен"}"""
            }
            reopened.dispatch(SkillAction.Assistant.Send(other.id, "Проверь доступ к отчёту"))
            assertNull(reopened.state.value.assistant.error)
            assertFalse("Частный вывод" in agent.lastDraftPrompt)
            assertTrue(reopened.state.value.assistant.reports.isEmpty())
            assertTrue(reopened.state.value.assistant.messages.all { it.reportIds.isEmpty() && it.reportId == null })
            reopened.dispatch(SkillAction.Select(input.id))
            assertEquals(chat.reports, reopened.state.value.assistant.reports)
        }

    private suspend fun ExperimentDao.previousReports(input: Experiment, project: Path): ExecutionSnapshot {
        val previous = ExecutionSnapshot(input, "old", rubric = input.rubric, usesVariantPrompt = true)
        begin(previous, project.toString(), "old-journal")
        for (number in 1..input.repeats) {
            val id = "old-result-$number"
            val row = ExecutionResult(
                id, input.selected.single().id, number, reportMarkdown = "## Частный вывод $number\n\n*Итог*",
                evidence = listOf("Проверено $number"), weightedScore = 25.0 * number,
            )
            start(previous.id, row)
            access {
                bindSession(id, input.id, previous.id, id, "Оценка")
                sessionClosed(id)
                confirmClose(id)
            }
            record(row)
            verified(id)
        }
        release(previous.id)
        return assertNotNull(currentRun(input.id))
    }

    @Test
    fun assistantRejectionAlsoArchivesClarificationAcrossRestarts() =
        withAssistant { connection, dao, agent, _ ->
            val input = dao.list().single()
            val first = store(connection, dao, agent)
            first.dispatch(SkillAction.Load)
            agent.draftReply = """{"kind":"Question","message":"Выбрать расчёт?","options":["Быстрый","Точный"]}"""
            first.dispatch(SkillAction.Assistant.Send(input.id, "Исходная просьба"))
            assertEquals(listOf("Быстрый", "Точный"), first.state.value.assistant.messages.last().options)
            val next = store(connection, dao, agent)
            next.dispatch(SkillAction.Load)
            agent.draftReply = """{"kind":"Proposal","message":"Расчёт","changes":{"expected":"Правка из ветки"}}"""
            next.dispatch(SkillAction.Assistant.Send(input.id, "Точный"))
            next.dispatch(SkillAction.Assistant.Reject(next.proposal().id))
            agent.draftReply = """{"kind":"Answer","message":"Хорошо"}"""
            next.dispatch(SkillAction.Assistant.Send(input.id, "Предложи другой способ"))
            assertTrue("Исходная просьба" in agent.lastDraftPrompt)
            assertFalse("Выбрать расчёт?" in agent.lastDraftPrompt)
            assertFalse("Точный" in agent.lastDraftPrompt)
            assertFalse("Правка из ветки" in agent.lastDraftPrompt)
            assertEquals(input, dao.list().single())
        }

    @Test
    fun assistantSkipsOnlyPromptOnlyVariantsForOneRunAndPreservesMixedInstructions() =
        withAssistant(installRules = true) { connection, dao, agent, project ->
            val input = dao.list().single()
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val only = Hypothesis("Текст", "Изменена задача")
            val mixed = Hypothesis("Смешанная", "Другая задача", files = mapOf("AGENTS.md" to "Keep useful actions."))
            store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(only, mixed))))
            agent.draftReply = """
                {"kind":"Proposal","message":"Перезапуск","run":"Start","skipPromptOnly":true}
            """.trimIndent()
            store.dispatch(SkillAction.Assistant.Send(input.id, "Запусти без вариантов, меняющих только промпт"))
            val plan = store.proposal()
            assertTrue(plan.changes.single { it.id == "filter" }.after.contains(only.name))
            store.dispatch(SkillAction.Assistant.Approve(plan.id))
            assertNull(store.state.value.assistant.error)
            val saved = dao.list().single()
            val report = assertNotNull(dao.currentRun(input.id))
            assertEquals(listOf(only, mixed), saved.selected)
            assertTrue(report.inputs.sameInputs(saved))
            assertEquals(mixed.id, report.results.single().environment)
            assertEquals(mixed.prompt, report.executionPrompt(report.results.single()).body)
            assertEquals(1, agent.workers)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
        }

    @Test
    fun statusAfterReadRequestsAConclusionWithTheSameReport() = withAssistant { connection, dao, agent, project ->
        val input = dao.list().single()
        val run = dao.previousReports(input, project)
        val row = run.results.single()
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val prompts = mutableListOf<String>()
        agent.onAssistantPrompt = { _, _, prompt -> prompts.add(prompt.text) }
        agent.assistantScript = {
            when (prompts.size) {
                1 -> """{"kind":"Read","message":"Открою отчёт","target":"${row.id}"}"""
                2 -> """{"kind":"Answer","message":"Прочитаю полный отчёт первого исполнения FIFO v1, чтобы """ +
                    """дать разбор по критериям с его фактами."}"""
                else -> """{"kind":"Answer","message":"Первый повтор получил 25%."}"""
            }
        }
        wizard.dispatch(SkillAction.Assistant.Send(input.id, "Сравни результаты и объясни оценки"))
        val chat = wizard.state.value.assistant
        assertNull(chat.error)
        assertEquals(3, prompts.size)
        assertTrue(row.evidence.single() in prompts.last())
        assertTrue("progress update" in prompts.last())
        assertEquals("Первый повтор получил 25%.", chat.messages.last().text)
        assertTrue(chat.messages.none { "Прочитаю" in it.text })
        assertEquals(row.reportMarkdown, chat.reports[row.id]?.markdown)
        assertEquals(run, dao.currentRun(input.id))
        assertEquals(0, agent.workers + agent.assessments)
    }

    @Test
    fun repeatedProgressIsBoundedAndDoesNotPublishAPromise() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        var calls = 0
        agent.assistantScript = {
            calls++
            """{"kind":"Answer","message":"I will read the report."}"""
        }
        wizard.dispatch(SkillAction.Assistant.Send(dao.list().single().id, "Explain the evidence"))
        val chat = wizard.state.value.assistant
        assertEquals(2, calls)
        assertNotNull(chat.error)
        assertTrue(chat.messages.none { "I will read" in it.text })
    }

    @Test
    fun adviceCannotStartSpecialistsEvenWhenTheModelAsksForATrial() =
        withAssistant { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            var turn = 0
            agent.assistantScript = {
                if (turn++ == 0) {
                    """{"kind":"Trial","message":"Сравню прогоны","changes":{"expected":"Подмена"}}"""
                } else {
                    assertFalse("Подмена" in agent.lastDraftPrompt)
                    """{"kind":"Answer","message":"По описанию сильнее вторая гипотеза."}"""
                }
            }
            wizard.dispatch(SkillAction.Assistant.Send(input.id, "Какая гипотеза может иметь реальный успех?"))
            val chat = wizard.state.value.assistant
            assertNull(chat.error)
            assertEquals("По описанию сильнее вторая гипотеза.", chat.messages.last().text)
            assertEquals(0, agent.workers)
            assertEquals(0, agent.generations)
            assertNull(dao.currentRun(input.id))
            assertNull(dao.guardFor(project.toString()))
            assertEquals(input, dao.list().single())
        }

    @Test
    fun analyticalReadAndAnswerKeepTheConfirmedCurrentMode() =
        analyticalReadAndAnswer(modes = listOf("build", "read-only"))

    @Test
    fun analyticalReadAndAnswerRespectTheSelectedMode() {
        val modes = listOf("plan", "build", "yolo")
        analyticalReadAndAnswer(modes, "build")
        analyticalReadAndAnswer(modes, "plan")
    }

    @Test
    fun analyticalReadAndAnswerUseTheProjectWithoutAModeSelector() =
        analyticalReadAndAnswer(modes = listOf())

    private fun analyticalReadAndAnswer(modes: List<String>, mode: String = "") = withAssistant {
        connection, dao, agent, project ->
        val base = dao.list().single()
        val profile = EngineProfile("side", "assistant-model", "high", mode, mapOf("fast" to "true"))
        dao.saveAssistantProfile(base, profile)
        val configured = base.withAssistantProfile(profile)
        val previous = dao.previousReports(configured, project)
        val row = previous.results.single()
        val code = "fun projectOnlyExample() = 2468"
        val privateText = "private-fixture-value"
        Files.writeString(project.resolve("panel.kt"), code)
        Files.writeString(project.resolve(".env"), privateText)
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        assertEquals(previous, wizard.state.value.run)
        assertEquals(profile, wizard.state.value.current?.assistantProfile)
        val directories = mutableListOf<Path>()
        val prompts = mutableListOf<String>()
        agent.assistantModes = modes
        agent.onAssistantPrompt = { input, directory, prompt ->
            val path = Path.of(directory).toRealPath()
            assertEquals(project.toRealPath(), path)
            directories.add(path)
            prompts.add(prompt.text)
            assertFalse(code in prompt.text)
            assertFalse(privateText in prompt.text)
            assertTrue(prompt.attachedFiles.isEmpty())
            assertEquals(profile.engine, input.engine)
            assertEquals(profile.model, input.model)
            assertEquals(mode.ifBlank { modes.firstOrNull().orEmpty() }, input.executionMode)
            assertFalse("Never use shell" in prompt.text)
            assertFalse(input.writeInProject)
        }
        agent.assistantScript = {
            if (prompts.size == 1) """{"kind":"Read","message":"Открою отчёт","target":"${row.id}"}"""
            else """{"kind":"Answer","message":"В отчёте есть обоснование."}"""
        }
        wizard.dispatch(SkillAction.Assistant.Send(base.id, "В отчёте есть обоснование оценки?"))
        val chat = wizard.state.value.assistant
        assertNull(chat.error)
        assertNull(chat.proposal)
        assertEquals("В отчёте есть обоснование.", chat.messages.last().text)
        assertEquals(listOf("Изучаю отчёт"), chat.messages.last().activity.map { it.title })
        assertEquals(row.reportMarkdown, chat.reports[row.id]?.markdown)
        assertEquals(2, prompts.size)
        assertEquals(1, directories.distinct().size)
        assertTrue(row.evidence.single() in prompts.last())
        assertEquals(previous, wizard.state.value.run)
        assertEquals(previous, dao.currentRun(base.id))
        assertEquals(configured, wizard.state.value.current)
        assertEquals(configured, dao.list().single())
        assertEquals(code, Files.readString(project.resolve("panel.kt")))
        assertEquals(privateText, Files.readString(project.resolve(".env")))
        assertEquals(0, agent.workers + agent.assessments + agent.generations + agent.plans)
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun separateAssistantProfileSurvivesCancelRestartAndNewExperiment() =
        withAssistant { connection, dao, agent, _ ->
            val base = dao.list().single()
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val profile = EngineProfile("side", "assistant-model", "high", "read-only", mapOf("fast" to "true"))
            val configure = SkillAction.Configure(SkillState.Stage.Assistant, profile)
            wizard.dispatch(SkillAction.OpenSettings)
            assertTrue(wizard.state.value.canSaveProfiles)
            val savedChoice = wizard.state.value.choices.getValue(SkillState.Stage.Assistant)
            assertEquals(base.generationProfile, savedChoice.profile)
            wizard.dispatch(configure)
            assertEquals(profile, wizard.state.value.choices.getValue(SkillState.Stage.Assistant).profile)
            wizard.dispatch(SkillAction.CancelSettings)
            assertEquals(base, dao.list().single())
            wizard.dispatch(SkillAction.OpenSettings)
            wizard.dispatch(configure)
            wizard.dispatch(SkillAction.SaveSettings)
            assertNull(wizard.state.value.profileSaveError)
            val saved = base.withAssistantProfile(profile)
            assertEquals(saved, dao.list().single())
            assertEquals(saved, wizard.state.value.current)
            val next = store(connection, dao, agent)
            next.dispatch(SkillAction.Load)
            assertEquals(saved, next.state.value.current)
            agent.draftReply = """{"kind":"Answer","message":"Условия сохранены."}"""
            next.dispatch(SkillAction.Assistant.Send(base.id, "Сверь настройки"))
            assertNull(next.state.value.assistant.error)
            assertEquals(profile, agent.lastAssistantProfile)
            next.dispatch(SkillAction.Create(base.project))
            assertEquals(profile, next.state.value.current?.assistantProfile)
            assertEquals(base.generationProfile, next.state.value.current?.generationProfile)
        }

    @Test
    fun chatProfileChangeInDiffNeedsConfirmationAndDoesNotReplaceTheMainReport() =
        withAssistant { connection, dao, agent, project ->
            val base = dao.list().single()
            val previous = dao.previousReports(base, project)
            agent.catalog = { input ->
                val model = SessionSettings.Choice("chat-only", "Chat")
                SessionSettings(model = SessionSettings.Selector("model", input.model, listOf(model)))
            }
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            agent.draftReply = """
                {"kind":"Proposal","message":"Предлагаю поменять модель чата.",
                "changes":{"profiles":{"assistant":{"model":"chat-only"}}}}
            """.trimIndent()
            wizard.dispatch(SkillAction.Assistant.Send(base.id, "Поменяй модель чата"))
            val proposal = wizard.proposal()
            assertEquals("Агент эксперимента", proposal.changes.single().title)
            assertEquals(base, dao.list().single())
            wizard.dispatch(SkillAction.Assistant.Approve(proposal.id))
            assertNull(wizard.state.value.assistant.error)
            val saved = assertNotNull(wizard.state.value.current)
            assertEquals(base.withAssistantProfile(base.generationProfile.copy(model = "chat-only")), saved)
            assertEquals(previous.id, wizard.state.value.run?.id)
            assertTrue(previous.inputs.sameInputs(saved))
        }
}
