package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.InstructionAgent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WizardAgentProtocolTest {

    private val protocol = WizardAgentProtocol
    private val source = "Подсчитай сумму"
    private val file = "skills/sales/SKILL.md"
    private val original = Experiment(
        project = "project", id = "exp", revision = 8, prompt = source, expected = "Общий итог",
        engine = "engine", model = "original",
        hypotheses = listOf(
            Hypothesis("A", "Посчитай все строки", id = "a"),
            Hypothesis("B", source, id = "b", files = mapOf(file to "Count rows")),
            Hypothesis("C", "Посчитай по группам", id = "c", files = mapOf("AGENTS.md" to "Use the skill")),
        ),
        rubric = Rubric(listOf(Criterion("c1", "Понятность", levels = listOf("Нет", "Частично", "Да")))),
        taskChecks = listOf(TaskCheck("Итог", "total.txt", "100", 1)),
    )

    @Test
    fun breakpointEditsCheckIdsAndKeepDormantPositionsUnlessTheHypothesisIsRemoved() {
        val input = original.copy(repeats = 3, breakpoints = mapOf("a" to setOf(1, 3), "b" to setOf(2)))
        fun patch(changes: String) = protocol.parse(
            """{"kind":"Proposal","message":"Паузы","changes":$changes}""", input,
        )
        assertTrue(patch("""{"breakpoints":{"a":[4]}}""").isFailure)
        assertTrue(patch("""{"breakpoints":{"unknown":[1]}}""").isFailure)
        assertTrue(patch("""{"breakpoints":{"a":[1,1]}}""").isFailure)
        val result = patch("""{"repeats":1,"hypotheses":[{"id":"b","remove":true}]}""").getOrThrow()
        assertEquals(mapOf("a" to setOf(1, 3)), result.draft.breakpoints)
        assertEquals(mapOf("b" to setOf(2)), patch("""{"breakpoints":{"a":[]}}""").getOrThrow().draft.breakpoints)
    }

    @Test
    fun oneRequestCanPrepareAnEmptyExperimentFromAnAttachment() {
        val file = PromptAttachment("f", "data.csv", managedPath = "skill-builder/p/f/data.csv")
        val empty = Experiment("project")
        val criteria = (1..5).joinToString(",") {
            """{"title":"Проверка $it","levels":["Нет","Частично","Да"]}"""
        }
        val request = """
            {"kind":"Proposal","message":"Сравнить способы расчёта","run":"Start","changes":{
              "prompt":"Сверь отчёт","expected":"Корректные суммы","attachments":{"prompt":["f"]},
              "limit":3,"repeats":3,"criteriaLimit":5,"criteria":[$criteria],"hypotheses":[
                {"name":"A","prompt":"Сверь сумму каждой группы"},
                {"name":"B","files":{"AGENTS.md":"Compare row totals."}},
                {"name":"C","prompt":"Найди дубликаты","files":{"AGENTS.md":"Check the source column."}}
              ]}}
        """
        val plan = protocol.parse(request, empty, listOf(file)).getOrThrow()
        assertEquals(3, plan.draft.repeats)
        assertEquals(5, plan.draft.rubric.criteria.size)
        assertEquals(3, plan.draft.selected.size)
        assertEquals(plan.draft.prompt, plan.draft.selected[1].prompt)
        assertEquals(listOf(file), plan.draft.promptDetails.files)
        assertEquals(WizardRun.Start, plan.run)
        assertFalse(plan.skipPromptOnly)
        assertTrue(empty.promptDetails.files.isEmpty())
        assertTrue(empty.hypotheses.isEmpty())
    }

    @Test
    fun relatedCriterionAndRestartRemainADraftWithoutChangingSourceOrSelection() {
        val reply = protocol.parse(
            """
            {
              "kind":"Proposal", "message":"В отчёте не учтены возвраты.",
              "changes":{"expected":"Сумма строк минус возвраты","criteria":[
                {"title":"Сверка итогов","levels":["Ошибка","Часть строк","Совпадает"],"weight":2,"gate":3}
              ]},
              "skipPromptOnly":true, "run":"Start",
              "reasons":{"criteria":"Без критерия нельзя оценить сверку."}
            }
            """, original,
        ).getOrThrow()
        assertEquals(WizardRun.Start, reply.run)
        assertTrue(reply.skipPromptOnly)
        assertEquals(original.hypotheses, reply.draft.hypotheses)
        assertEquals(source, reply.draft.prompt)
        assertEquals("Сумма строк минус возвраты", reply.draft.expected)
        assertEquals("Сверка итогов", reply.draft.rubric.criteria.last().title)
        assertEquals(3, reply.draft.rubric.criteria.last().gate)
        assertEquals(2, reply.draft.rubric.version)
        assertTrue(reply.draft.taskChecks.isEmpty())
        assertEquals(8L, reply.draft.revision)
        assertEquals(1, original.rubric.criteria.size)
        assertEquals(1, original.taskChecks.size)
        assertEquals("Общий итог", original.expected)
    }

    @Test
    fun instructionsAreEditedPerAgentAndResetTaskChecks() {
        val request = """
            {"kind":"Proposal","message":"Уточню гипотезы",
             "changes":{"instructions":{"hypotheses":"Изучу архитектуру проекта"}}}
        """
        val draft = protocol.parse(request, original).getOrThrow().draft
        assertEquals(AgentInstructions(hypotheses = "Изучу архитектуру проекта"), draft.instructions)
        assertTrue(draft.taskChecks.isEmpty())
        assertEquals(AgentInstructions(), original.instructions)
        // The agents the reply omits keep their instructions.
        val kept = draft.copy(instructions = draft.instructions.with(InstructionAgent.Evaluation, "Проверь сборку"))
        assertEquals(kept.instructions, protocol.parse(request, kept).getOrThrow().draft.instructions)
        listOf(
            """{"instructions":"Всем агентам"}""",
            """{"instructions":{"executor":"Изучи проект"}}""",
            """{"instructions":{"hypotheses":3}}""",
            """{"examples":"Устаревшее поле"}""",
        ).forEach { changes ->
            val text = """{"kind":"Proposal","message":"Обновить","changes":$changes}"""
            assertTrue(protocol.parse(text, original).isFailure, changes)
        }
    }

    @Test
    fun followUpUpdatesOneVariantAndRetainsPriorDraftFields() {
        val first = protocol.parse(
            """{"kind":"GenerateCriteria","message":"Сверю условия","append":true,"changes":{"repeats":3}}""",
            original,
        ).getOrThrow()
        assertTrue(first.append)
        val second = protocol.parse(
            """
            {"kind":"Trial","message":"Проверю вариант B","changes":{
               "hypotheses":[{"id":"b","files":{"skills/sales/SKILL.md":"Subtract returns"}}],
               "criteria":[{"id":"c1","weight":1.25}],"throughHypothesesEnabled":false}}
            """, first.draft,
        ).getOrThrow()
        assertEquals(WizardKind.Trial, second.kind)
        assertEquals(WizardRun.None, second.run)
        assertEquals(3, second.draft.repeats)
        assertEquals("Subtract returns", second.draft.hypotheses[1].files[file])
        assertEquals("Count rows", original.hypotheses[1].files[file])
        assertEquals(1.25, second.draft.rubric.criteria.single().weight)
        assertEquals(original.hypotheses.last(), second.draft.hypotheses.last())
    }

    @Test
    fun assistantEditsNestedFilesWithPortablePaths() {
        val reply = protocol.parse(
            """
            {"kind":"Proposal","message":"Добавлю проверку","changes":{"hypotheses":[
                {"id":"b","files":{".agents\\skills\\sales\\scripts\\check.py":"print(1)"}}
            ]}}
            """, original,
        ).getOrThrow()
        val files = reply.draft.hypotheses[1].files
        assertEquals("print(1)", files[".agents/skills/sales/scripts/check.py"])
        assertEquals("Count rows", files[file])
    }

    @Test
    fun choosingAnExecutionProfilePreservesOtherInheritedAgents() {
        val reply = protocol.parse(
            """
            {"kind":"Proposal","message":"Предлагаю сменить исполнителя","changes":{
              "profiles":{"execution":{"engine":"new","model":"large","mode":"workspace-write"}},
              "templates":{"evaluation":"Compare totals"},"conflictPolicy":"ContinueAndRestore"
            }}
            """, original,
        ).getOrThrow()
        assertEquals(EngineProfile("new", "large", mode = "workspace-write"), reply.draft.executionProfile)
        assertTrue(reply.draft.writeInProject)
        assertEquals(original.generationProfile, reply.draft.generationProfile)
        assertEquals(original.assessmentProfile, reply.draft.assessmentProfile)
        assertEquals("Compare totals", reply.draft.prompts.evaluation)
        assertEquals(original.prompts.criteria, reply.draft.prompts.criteria)
        assertEquals(ConflictPolicy.ContinueAndRestore, reply.draft.conflictPolicy)
    }

    @Test
    fun onlyCurrentAttachmentAndTransferIdsCanBeResolved() {
        val attachment = PromptAttachment("ref", "rows.csv", managedPath = "skill-builder/p/ref/rows.csv")
        val other = original.copy(id = "other", prompt = "Другая задача")
        val message = """
            {"kind":"Proposal","message":"Подготовил входные данные",
             "changes":{"attachments":{"prompt":["ref"]},"transferId":"other"}}
        """
        assertTrue(protocol.parse(message, original, transfers = listOf(other)).isFailure)
        assertTrue(protocol.parse(message, original, listOf(attachment), listOf(other.copy(project = "x"))).isFailure)
        val draft = protocol.parse(message, original, listOf(attachment), listOf(other)).getOrThrow().draft
        assertEquals(listOf(attachment), draft.promptDetails.files)
        assertEquals(other.revision, draft.transferRevision)
        assertTrue(protocol.validate(original, draft, listOf(attachment), listOf(other.copy(revision = 9))).isFailure)
    }

    @Test
    fun questionsAndAnswersCannotRunToolsOrChangeFields() {
        val question = protocol.parse(
            """{"kind":"Question","message":"Как сверять?","options":["По строкам","По регионам"]}""", original,
        ).getOrThrow()
        assertEquals(listOf("По строкам", "По регионам"), question.options)
        val answer = protocol.parse("""{"kind":"Answer","message":"Данные {проверены}."}""", original).getOrThrow()
        assertEquals(original, answer.draft)
        assertEquals(WizardRun.None, answer.run)
        assertNull(answer.applyResult)
        assertTrue(protocol.parse("""{"kind":"Answer","message":"Да","run":"Start"}""", original).isFailure)
        assertTrue(protocol.parse("""{"kind":"Question","message":"Да","changes":{}}""", original).isFailure)
    }

    @Test
    fun publishIsOnlyAProposedActionAndRejectsUnexpectedExecutionFields() {
        val wrapped = """{"kind":"Proposal","message":"Готово","run":"Publish","applyResult":"trial-1"}"""
        val reply = protocol.parse(wrapped, original).getOrThrow()
        assertEquals(WizardRun.Publish, reply.run)
        assertEquals("trial-1", reply.applyResult)
        listOf(
            "Предлагаю $wrapped",
            "$wrapped $wrapped",
            wrapped.replace("Publish", "Start"),
            wrapped.replace("Publish", "Approve"),
            wrapped.replace("Proposal", "Trial"),
            wrapped.replace("Proposal", "Apply"),
            wrapped.replace("Proposal", "Proposal\",\"run\":\"None"),
            wrapped.replace("Proposal", "Proposal\",\"r\\u0075n\":\"Stop"),
            wrapped.replace("Proposal", "Proposal\",\"approved\":true,\"reason\":\""),
        ).forEach { assertTrue(protocol.parse(it, original).isFailure, it) }
    }

    @Test
    fun installFromMainReportRequiresAnApplicableRepeatAndUnchangedInputs() {
        val reply = """{"kind":"Proposal","message":"Применить B","run":"None","applyResult":"tested"}"""
        val result = ExecutionResult(
            id = "tested", environment = "b", number = 1, restored = true,
            artifacts = ExecutionResult.Artifacts(configurationBefore = mapOf(file to null)),
        )
        val report = ExecutionSnapshot(original, "tree", results = listOf(result))
        val accepted = protocol.parse(reply, original, report = report).getOrThrow()
        assertEquals("tested", accepted.applyResult)
        assertEquals(WizardRun.None, accepted.run)
        assertEquals(original, accepted.draft)
        assertTrue(protocol.parse(reply, original).isFailure)
        assertTrue(protocol.parse(reply, original.copy(revision = 9), report = report).isFailure)
        assertTrue(protocol.parse(reply.replace("tested", "unknown"), original, report = report).isFailure)
        val changed = reply.dropLast(1) + ""","changes":{"repeats":3}}"""
        assertTrue(protocol.parse(changed, original, report = report).isFailure)
        val interrupted = report.copy(results = listOf(result.copy(restored = false)))
        assertTrue(protocol.parse(reply, original, report = interrupted).isFailure)
        val installed = report.copy(applied = listOf("b"))
        assertTrue(protocol.parse(reply, original, report = installed).isFailure)
        val noFiles = report.copy(results = listOf(result.copy(environment = "a")))
        assertTrue(protocol.parse(reply, original, report = noFiles).isFailure)
    }

    @Test
    fun invalidOrOutOfScopeEditsFailAsAWhole() {
        listOf(
            """{"id":"other"}""",
            """{"project":"another"}""",
            """{"revision":10}""",
            """{"restoreSelection":["a"]}""",
            """{"expected":"ok","repeats":"3"}""",
            """{"expected":"ok","repeats":0}""",
            """{"expected":"ok","limit":1,"limit":2}""",
            """{"skipBaseline":"false"}""",
            """{"criteria":[{"id":"missing","remove":true}]}""",
            """{"criteria":[{"id":"c1","gate":4}]}""",
            """{"criteria":[{"id":"c1","weight":0.1}]}""",
            """{"criteria":[{"title":"Нет шкалы"}]}""",
            """{"hypotheses":[{"id":"b","files":{"../outside":"x"}}]}""",
            """{"hypotheses":[{"id":"b","conversation":[]}]}""",
            """{"hypotheses":[{"id":"a","selected":true},{"id":"a","selected":false}]}""",
            """{"profiles":{"generation":{"writeInProject":true}}}""",
        ).forEach { changes ->
            val text = """{"kind":"Proposal","message":"Обновить","changes":$changes}"""
            assertTrue(protocol.parse(text, original).isFailure, changes)
        }
        assertTrue(protocol.validate(original, original.copy(project = "other")).isFailure)
        val open = original.copy(drafts = mapOf("a" to original.hypotheses.first()))
        assertTrue(protocol.validate(open, original.copy(hypotheses = original.hypotheses.drop(1))).isFailure)
    }

    @Test
    fun sameSettingsDoNotCreateHiddenOverridesAndNoOperationApprovesChanges() {
        val response = """
            {"kind":"Proposal","message":"Проверю настройки","changes":{
              "templates":{},"profiles":{"assessment":{"model":"original"},"criteria":{}}
            }}
        """
        assertEquals(original, protocol.parse(response, original).getOrThrow().draft)
        assertTrue(protocol.parse("""{"kind":"Approve","message":"Выполнить"}""", original).isFailure)
        assertTrue(protocol.parse("""{"kind":"Trial","message":"Проба","run":"Start"}""", original).isFailure)
    }

    @Test
    fun filteredTrialDistinguishesAnOmittedSelectionFromChangedConditions() {
        val tested = original.copy(
            hypotheses = original.hypotheses.map { if (it.id == "a") it.copy(selected = false) else it },
        )
        val trial = ExecutionSnapshot(tested, "tree", usesVariantPrompt = true)
        val same = protocol.prompt(original, null, "Исключи A", trial = trial)
        val changed = protocol.prompt(original.copy(repeats = 2), null, "Исключи A", trial = trial)
        assertTrue("\"omittedSelections\":[\"a\"]" in same.body)
        assertTrue("\"matchesExceptOmittedSelections\":true" in same.body)
        assertTrue("\"matchesExceptOmittedSelections\":false" in changed.body)
    }

    @Test
    fun earlierResponsesAndScoresAreVisibleWhenComparingSeries() {
        val answer = "42".repeat(200)
        val result = ExecutionResult("v1-result", "b", 1, response = answer, weightedScore = 50.0)
        val first = ExecutionSnapshot(original, "base", results = listOf(result), usesVariantPrompt = true)
        val latest = ExecutionSnapshot(original, "base", results = listOf(result.copy(id = "v2", response = "SUM=42")))
        val other = first.copy(inputs = original.copy(id = "foreign"), results = listOf(result.copy(id = "unrelated")))
        val prompt = protocol.prompt(original, latest, "Сравни", earlier = listOf(first, other)).body
        assertTrue(first.id in prompt && result.id in prompt && "50.0" in prompt && "SUM=42" in prompt)
        assertTrue(answer.take(100) in prompt && answer !in prompt)
        assertFalse("unrelated" in prompt)
        val read = WizardReply(WizardKind.Read, "Ответ", original, target = result.id)
        assertTrue(answer in protocol.read(read, original, latest, earlier = listOf(first)))
        assertTrue("\"seriesCount\":2" in prompt && "\"executionCount\":2" in prompt)
        assertTrue("\"requiredForAdmission\":false" in prompt)
        val rubric = Rubric(listOf(Criterion(title = "Optional"), Criterion(title = "Required", gate = 2)))
        val page = protocol.read(read, original, latest, earlier = listOf(first.copy(rubric = rubric)))
        assertTrue("""\"requiredLevels\":[null,2]""" in page)
    }

    @Test
    fun contextOmitsDiscardedTurnsManagedPathsAndOtherExperiments() {
        val attachment = PromptAttachment("ref", "rows.csv", managedPath = "skill-builder/p/ref/rows.csv")
        val prior = original.hypotheses.first()
        val draft = prior.copy(conversation = listOf(Hypothesis.Exchange("discarded instruction", "discarded answer")))
        val input = original.copy(drafts = mapOf(prior.id to draft), proposals = mapOf(prior.id to draft))
        val result = ExecutionResult("result-1", "b", 1, reportMarkdown = "Пропущены возвраты")
        val snapshot = ExecutionSnapshot(input, "base", results = listOf(result), usesVariantPrompt = true)
        val other = snapshot.copy(
            inputs = input.copy(id = "other"), results = listOf(result.copy(reportMarkdown = "foreign result")),
        )
        val prompt = protocol.prompt(input, snapshot, "Сверь", trial = other, files = listOf(attachment))
        assertEquals(listOf(attachment), prompt.attachedFiles)
        assertTrue("Пропущены возвраты" in prompt.body)
        assertFalse("discarded" in prompt.body)
        assertFalse(attachment.managedPath in prompt.body)
        assertFalse("foreign result" in prompt.body)
        val command = WizardReply(WizardKind.Read, "Отчёт", input, target = result.id)
        val read = protocol.read(command, input, snapshot)
        assertTrue("Пропущены возвраты" in read)
        assertFalse("discarded" in read)
        assertFalse("Пропущены возвраты" in protocol.read(command, input, other))
    }
}
