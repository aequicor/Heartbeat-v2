package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

internal class HypothesisBatchTest : ExperimentFixture() {

    @Test
    fun projectSettingsAndPreparationShareDirectoryPatterns() =
        withAssistant { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            wizard.dispatch(SkillAction.OpenProjectSettings)
            wizard.dispatch(SkillAction.AddProjectExclusion("../*/cache", SnapshotScope.Public))
            assertNotNull(wizard.state.value.projectSettingsError)
            wizard.dispatch(SkillAction.AddProjectExclusion("**/cache/", SnapshotScope.Private))
            assertNull(wizard.state.value.projectSettingsError)
            wizard.dispatch(SkillAction.SaveProjectSettings)
            wizard.dispatch(SkillAction.OpenProjectSettings)
            val rule = wizard.state.value.projectSettings.exclusions.single()
            assertEquals("**/cache", rule.path)
            assertEquals(SnapshotScope.Private, rule.scope)
            wizard.dispatch(SkillAction.CloseProjectSettings)
            Files.createDirectories(project.resolve("app/cache"))
            Files.createDirectories(project.resolve("app/out"))
            agent.preparationReply = """{"paths":["app/cache","*/out","../*/secret","skills/*"]}"""
            wizard.dispatch(SkillAction.Regenerate)
            assertEquals(listOf("*/out"), wizard.state.value.preparation?.candidates)
            wizard.dispatch(SkillAction.ConfirmPreparation)
            val public = Files.readString(project.resolve(".heartbeat/pub/skill-builder.json"))
            assertTrue("*/out" in public)
            assertFalse("cache" in public)
        }

    @Test
    fun preparationInProjectWaitsForConfirmationBeforeGeneratingWithoutAJournal() =
        withAssistant { connection, dao, agent, project ->
            Files.createDirectories(project.resolve("cache"))
            Files.createDirectories(project.resolve("output"))
            val initial = dao.list().single()
            agent.assistantModes = listOf("workspace-write", "read-only")
            val profile = EngineProfile("side", "model", "high", "workspace-write")
            dao.save(initial.copy(revision = initial.revision + 1, preparation = profile))
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val private = Files.createDirectories(project.resolve(".heartbeat/private"))
            Files.writeString(private.resolve("skill-builder.json"), """{"snapshotExcludes":["local/cache"]}""")
            agent.preparationReply = """{"paths":["cache","output"]}"""
            agent.onPreparation = { input, directory, prompt ->
                assertEquals(project.toString(), directory)
                assertEquals("read-only", input.executionMode)
                assertTrue("terminal for read-only commands" in prompt.contract)
                assertNull(dao.guardFor(directory))
                val command = if (System.getProperty("os.name").startsWith("Windows")) {
                    listOf("cmd.exe", "/d", "/c", "type", "panel.kt")
                } else listOf("cat", "panel.kt")
                val process = ProcessBuilder(command).directory(project.toFile()).start()
                assertEquals("initial", process.inputStream.bufferedReader().use { it.readText() })
                assertEquals(0, process.waitFor())
            }
            val config = project.resolve(".heartbeat/pub/skill-builder.json")
            wizard.dispatch(SkillAction.Regenerate)
            assertNotNull(wizard.state.value.preparation)
            assertEquals(0, agent.generations)
            wizard.dispatch(SkillAction.CancelPreparation)
            assertFalse(Files.exists(config))
            assertFalse(Files.exists(private.resolve(".gitignore")))
            assertEquals(initial.hypotheses, wizard.state.value.current?.hypotheses)
            agent.onGeneration = { _, _, _ ->
                val settings = Files.readString(config)
                assertTrue("cache" in settings && "output" !in settings)
            }
            wizard.dispatch(SkillAction.Regenerate)
            wizard.dispatch(SkillAction.TogglePreparationPath("output"))
            wizard.dispatch(SkillAction.ConfirmPreparation)
            assertNull(wizard.state.value.failure)
            assertNull(wizard.state.value.preparation)
            assertEquals(2, agent.preparations)
            assertEquals(1, agent.generations)
            assertEquals(0, agent.workers)
            assertEquals(1, wizard.state.value.current?.hypotheses?.size)
            assertEquals(profile, wizard.state.value.current?.preparation)
        }

    @Test
    fun assistantWaitsForExclusionsBeforeCallingTheHypothesisAgent() =
        withAssistant { connection, dao, agent, project ->
            Files.createDirectory(project.resolve("cache"))
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val initial = assertNotNull(wizard.state.value.current)
            agent.preparationReply = """{"paths":["cache"]}"""
            var step = 0
            agent.assistantScript = {
                if (step++ == 0) """{"kind":"GenerateHypotheses","message":"Добавлю вариант","append":true}"""
                else """{"kind":"Proposal","message":"Предлагаю ещё один вариант"}"""
            }
            withTimeout(10_000) {
                val job = launch {
                    wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Добавь ещё одну гипотезу"))
                }
                wizard.state.first { it.preparation != null }
                assertEquals(0, agent.generations)
                wizard.dispatch(SkillAction.ConfirmPreparation)
                job.join()
            }
            wizard.proposal()
            assertEquals(1, agent.preparations)
            assertEquals(1, agent.generations)
            assertTrue("cache" in Files.readString(project.resolve(".heartbeat/pub/skill-builder.json")))
            assertEquals(initial, dao.list().single())
        }

    @Test
    fun fileOnlyResponseCanOmitTheOriginalPromptAndUseRelativeWindowsPaths() =
        withAssistant { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            agent.generationBatch = """
                [{"name":" ","prompt":"","files":{".\\AGENTS.md":"Check panel.kt"},"id":"from-agent"}]
            """.trimIndent()
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val variant = dao.list().single().hypotheses.single()
            assertEquals(original, variant.prompt)
            assertTrue(variant.name.isNotBlank())
            assertFalse(variant.id == "from-agent")
            assertEquals("Check panel.kt", variant.files["AGENTS.md"])
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertEquals(1, agent.generations)
        }

    @Test
    fun failedGenerationExplainsTheInvalidValueWithoutLosingExistingCardsOrResending() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val initial = dao.list().single()
            val cases = listOf(
                "[]" to "пустой список",
                """[{"name":"A","prompt":"P"},{"name":"B","prompt":" "}]""" to "№2",
                """[{"name":"A","files":{"../AGENTS.md":"Bad rule"}}]""" to "../AGENTS.md",
                """[{"files":{"AGENTS.md":"A","./AGENTS.md":"B"}}]""" to "дважды",
                """[{"prompt":"private payload","files":42}]""" to "JSON",
            )
            cases.forEachIndexed { index, (response, expected) ->
                agent.generationBatch = response
                wizard.dispatch(SkillAction.Regenerate)
                val failure = assertNotNull(wizard.state.value.failure)
                assertTrue(expected in failure.message, failure.message)
                assertFalse("доставк" in failure.hint.orEmpty())
                assertFalse("Failed requirement" in failure.technical)
                assertFalse("private payload" in failure.technical)
                assertEquals(initial, dao.list().single())
                assertEquals(index + 1, agent.generations)
            }
        }

    @Test
    fun overrunGenerationKeepsTheFirstCardsWithinTheLimitInOneAsk() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            agent.generationBatch = """[{"prompt":"1"},{"prompt":"2"},{"prompt":"3"}]"""
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val saved = dao.list().single().hypotheses
            assertEquals(2, saved.size)
            assertEquals(listOf("1", "2"), saved.map { it.prompt })
            assertEquals(1, agent.generations)
        }

    @Test
    fun generationReadsTheProjectWithoutInstallingRulesOrOpeningARecoveryJournal() =
        withAssistant { connection, dao, agent, project ->
            val rules = Files.writeString(project.resolve("AGENTS.md"), "Original rules.")
            val input = dao.list().single()
            val saved = EngineProfile("side", "model", "high", "workspace-write")
            agent.assistantModes = listOf("read-only", "workspace-write")
            dao.save(input.copy(revision = input.revision + 1, generation = saved))
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            agent.generationBatch = """[{"name":"Check","prompt":"$original","files":{"AGENTS.md":"Read panel.kt"}}]"""
            agent.onGeneration = { reader, directory, _ ->
                assertEquals(project.toString(), directory)
                assertEquals("read-only", reader.executionMode)
                assertEquals(saved.model, reader.model)
                assertEquals(saved.effort, reader.effort)
                assertNull(dao.guardFor(directory))
            }

            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val result = dao.list().single()
            assertEquals(saved, result.generationProfile)
            assertEquals("Original rules.\n\nRead panel.kt", result.hypotheses.single().files["AGENTS.md"])
            assertEquals("Original rules.", Files.readString(rules))
            assertNull(dao.guardFor(project.toString()))
            assertNull(dao.currentRun(input.id))
            assertEquals(1, agent.generations)
        }

    @Test
    fun generationWithoutAModeSelectorKeepsTheProjectAndTerminalWithoutCopyingLargeFiles() =
        withAssistant { connection, dao, agent, project ->
            val large = project.resolve("asset.bin")
            java.io.RandomAccessFile(large.toFile(), "rw").use { it.setLength(17L * 1024 * 1024) }
            val wizard = store(connection, dao, agent)
            agent.onGeneration = { _, directory, prompt ->
                assertEquals(project.toString(), directory)
                assertTrue(Files.exists(Path.of(directory, "asset.bin")))
                assertNull(dao.guardFor(directory))
                assertTrue("terminal for read-only commands" in prompt.contract)
                val command = if (System.getProperty("os.name").startsWith("Windows")) {
                    listOf("cmd.exe", "/d", "/c", "type", "panel.kt")
                } else listOf("cat", "panel.kt")
                val process = ProcessBuilder(command).directory(Path.of(directory).toFile()).start()
                assertEquals("initial", process.inputStream.bufferedReader().use { it.readText() })
                assertEquals(0, process.waitFor())
            }
            val initial = wizard.generateOneCard()
            var step = 0
            agent.assistantScript = {
                if (step++ == 0) """{"kind":"GenerateHypotheses","message":"Добавлю вариант","append":true}"""
                else """{"kind":"Proposal","message":"Ещё один вариант"}"""
            }
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Добавь ещё одну гипотезу"))
            wizard.proposal()
            assertEquals(2, agent.generations)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertEquals(initial, dao.list().single())
        }

    @Test
    fun standaloneGeneratedSkillRunsAfterReopeningWithoutProjectRules() {
        val skill = """
            ---
            name: reference-fidelity-loop
            description: Compare an interface with the provided reference.
            ---

            Measure the rendered layout and correct visible differences.
        """.trimIndent()
        runWithGeneratedFile("skills/reference-fidelity-loop/SKILL.md", skill)
    }

    @Test
    fun skillWithCommandExamplesOrWithoutFrontMatterRunsAfterReopening() {
        val path = ".agents/skills/commit-review/SKILL.md"
        runWithGeneratedFile(path, """
            ---
            name: commit-review
            description: Perform a review for requests like "do code review. commit: <sha>".
            ---
            Review the requested change.
        """.trimIndent())
        runWithGeneratedFile(path, "# Review\n\nCheck commit <sha>.")
    }

    @Test
    fun nestedProjectSkillRunsAfterReopening() {
        val skill = """
            ---
            name: compose-code-review
            description: Check Compose code during review.
            ---

            Verify state reads during composition.
        """.trimIndent()
        val helper = ".agents/skills/compose-code-review/scripts/check.sh"
        runWithGeneratedFile(
            ".agents/skills/compose-code-review/SKILL.md", "$skill See scripts/check.sh.",
            mapOf(helper to "echo check"),
        )
    }

    @Test
    fun reviewerCanReferenceAnExternalSkillAndExampleMaterialsAfterReopening() {
        val url = "https://developer.android.com/agents/skills/jetpack-compose/jetpack-compose-performance/skill"
        runWithGeneratedFile(
            ".agents/skills/review-fix/agents/reviewer.md",
            "Use [Compose performance]($url). Compare clipboard-1.png with [the report](reports/review.md).",
            instructions = AgentInstructions(hypotheses = "For clipboard-1.png, consider the official skill at $url"),
        )
    }

    @Test
    fun supportingFilesDoNotNeedSkillMetadata() {
        runWithGeneratedFile(".agents/skills/compose-code-review/scripts/check.sh", "echo check")
    }

    @Test
    fun longGeneratedProjectRulesCanRunAfterReopeningTheExperiment() {
        val addition = (1..12).joinToString("\n") {
            "Step $it. Compare the visible control with its reference and correct any mismatch."
        }
        runWithGeneratedFile("AGENTS.md", addition)
    }

    private fun runWithGeneratedFile(
        path: String,
        content: String,
        extra: Map<String, String> = emptyMap(),
        instructions: AgentInstructions = AgentInstructions(),
    ) =
        withAssistant { connection, dao, agent, project ->
            val files = extra + (path to content)
            agent.generationBatch = """
                [{"name":"Layout","prompt":"$original","files":${Json.encodeToString(files)}}]
            """.trimIndent()
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            wizard.dispatch(SkillAction.Edit(input.copy(
                instructions = instructions,
                throughHypothesesEnabled = false, repeats = 1, conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val saved = dao.list().single().hypotheses.single()
            assertTrue(saved.generatedByAgent)
            assertEquals<Map<String, String?>>(files, saved.files)
            files.keys.forEach { assertFalse(Files.exists(project.resolve(it))) }

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            agent.firstRunHasRules = path == "AGENTS.md"
            agent.expectedGeneratedFile = path to content
            reopened.dispatch(SkillAction.Start)
            assertNull(reopened.state.value.failure)
            val run = assertNotNull(reopened.state.value.run)
            assertEquals(1, run.completed)
            assertEquals(saved.files, run.inputs.selected.single().files)
            assertEquals(1, agent.workers)
            files.keys.forEach { assertFalse(Files.exists(project.resolve(it))) }
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun assistantAddsAFifthHypothesisWithoutChangingTheFourCardGenerationLimit() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            agent.draftReply = """
                {"kind":"Proposal","message":"Добавлю отдельную гипотезу","changes":{
                  "hypotheses":[{"name":"Пятая","prompt":"Сохрани все действия в исходном порядке"}]
                }}
            """.trimIndent()
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Создай новую гипотезу"))
            val review = wizard.proposal()
            val addition = review.changes.single()
            assertTrue(addition.id.startsWith("hypotheses/"))
            assertEquals(initial, wizard.state.value.current)
            assertEquals(initial, dao.list().single())
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertNull(wizard.state.value.assistant.proposal)
            val saved = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, saved)
            assertEquals("hypotheses/" + saved.hypotheses.last().id, addition.id)
            assertEquals("Пятая", saved.hypotheses.last().name)
            assertEquals("Сохрани все действия в исходном порядке", saved.hypotheses.last().prompt)
            assertEquals(saved, dao.list().single())

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertNull(reopened.state.value.assistant.proposal)
            val loaded = assertNotNull(reopened.state.value.current)
            assertEquals(saved, loaded)
            assertFalse(loaded.inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)
            assertEquals(0, agent.workers)
        }

    @Test
    fun generateAppendsAtTheBatchLimitAndRegenerateReplacesWithoutIncreasingIt() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            wizard.dispatch(SkillAction.Generate())
            assertNull(wizard.state.value.failure)
            val appended = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, appended)
            assertEquals(2, agent.generations)
            assertEquals(appended, dao.list().single())

            agent.generationBatch = fourCardBatch()
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val regenerated = assertNotNull(wizard.state.value.current)
            assertEquals(3, agent.generations)
            assertEquals(4, regenerated.limit)
            assertEquals(4, regenerated.hypotheses.size)
            val previousIds = appended.hypotheses.map { it.id }.toSet()
            assertTrue(regenerated.hypotheses.none { it.id in previousIds })
            assertFalse(regenerated.inputsChangedSinceGeneration)
            assertEquals(regenerated, dao.list().single())
        }

    @Test
    fun assistantSpecialistAppendsAtTheBatchLimitOnlyAfterApproval() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            var step = 0
            agent.assistantScript = {
                if (step++ == 0) """{"kind":"GenerateHypotheses","message":"Дополню список","append":true}"""
                else """{"kind":"Proposal","message":"Предлагаю ещё один вариант"}"""
            }
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Сгенерируй ещё вариант и добавь к текущим"))
            val review = wizard.proposal()
            assertTrue(review.changes.single().id.startsWith("hypotheses/"))
            assertEquals(2, agent.generations)
            assertEquals(initial, dao.list().single())
            assertEquals(initial, wizard.state.value.current)
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertOnlyOneAdded(initial, dao.list().single())
            assertEquals(2, agent.generations)
        }

    @Test
    fun editingAnOlderSavedProposalCanRemoveTheLimitIncreaseAndKeepTheFifthCard() =
        withAssistant { connection, dao, agent, _ ->
            val initial = store(connection, dao, agent).generateFourCards(agent)
            val base = initial.forSnapshot()
            val extra = Hypothesis("Пятая", "Сохрани порядок", generatedByAgent = true)
            val reply = WizardReply(
                WizardKind.Proposal, "Добавлю пятую гипотезу",
                base.copy(limit = 5, hypotheses = base.hypotheses + extra),
            )
            // Restore an already persisted review from before the batch-limit fix, bypassing new reply parsing.
            val review = AssistantDiff.review(base, reply, setOf(), null)
            val pending = AssistantPlan(review, base, reply, 0, null, null, setOf(), null)
            val history = listOf(
                AssistantMessage(text = "Создай новую гипотезу", user = true),
                AssistantMessage(text = reply.message),
            )
            dao.saveAssistant(base.id, Json.encodeToString(AssistantThread(history, pending)))
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.proposal()
            assertTrue(loaded.changes.any { it.id == "limit" })
            reopened.dispatch(SkillAction.Assistant.Edit(loaded.id, mapOf(), setOf("limit")))
            val edited = reopened.proposal()
            assertEquals("hypotheses/" + extra.id, edited.changes.single().id)
            assertEquals(initial, dao.list().single())
            reopened.dispatch(SkillAction.Assistant.Approve(edited.id))
            assertNull(reopened.state.value.assistant.error)
            val saved = dao.list().single()
            assertOnlyOneAdded(initial, saved)
            assertEquals(extra, saved.hypotheses.last())
            assertEquals(1, agent.generations)
        }

    private fun fourCardBatch(): String = (1..4).joinToString(prefix = "[", postfix = "]") { number ->
        """{"name":"Вариант $number","prompt":"Проверь действие $number","files":{}}"""
    }

    private suspend fun SkillStore.generateFourCards(agent: RecordedAgent): Experiment {
        dispatch(SkillAction.Load)
        val initial = assertNotNull(state.value.current)
        dispatch(SkillAction.Edit(initial.copy(limit = 4, hypotheses = listOf(), throughHypothesesEnabled = false)))
        agent.generationBatch = fourCardBatch()
        dispatch(SkillAction.Generate())
        agent.generationBatch = null
        assertNull(state.value.failure)
        val generated = assertNotNull(state.value.current)
        assertEquals(4, generated.limit)
        assertEquals(4, generated.hypotheses.size)
        assertTrue(generated.hypotheses.all { it.generatedByAgent })
        assertNotNull(generated.generationInputs)
        assertFalse(generated.inputsChangedSinceGeneration)
        return generated
    }

    private fun assertOnlyOneAdded(initial: Experiment, saved: Experiment) {
        assertEquals(4, saved.limit)
        assertEquals(5, saved.hypotheses.size)
        val extra = saved.hypotheses.last()
        assertTrue(extra.generatedByAgent)
        assertTrue(initial.hypotheses.none { it.id == extra.id })
        assertEquals(initial.copy(revision = initial.revision + 1, hypotheses = initial.hypotheses + extra), saved)
        assertFalse(saved.inputsChangedSinceGeneration)
    }

    @Test
    fun assistantExpectedPngKeepsGeneratedCardsStaleUntilOneExplicitRegeneration() =
        withAssistant { connection, dao, agent, project ->
            val initial = store(connection, dao, agent)
            val generated = initial.generateOneCard()
            val marker = assertNotNull(generated.generationInputs)
            assertEquals(1, agent.generations)
            val image = expectedImage(project)
            agent.draftReply = """
                {"kind":"Proposal","message":"Уточню результат по снимку","changes":{
                  "expected":"Следовать образцу","attachments":{"expected":["${image.id}"]}
                }}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(generated.id, "Уточни результат по образцу", listOf(image)))
            val review = initial.proposal()
            assertTrue(review.changes.any { it.id == "expected" })
            assertTrue(review.changes.any { it.id == "expectedDetails" })
            assertEquals(generated, dao.list().single())
            initial.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(initial.state.value.assistant.error)
            val changed = assertNotNull(initial.state.value.current)
            assertEquals("Следовать образцу", changed.expected)
            assertEquals(listOf(image), changed.expectedDetails.files)
            assertEquals(generated.hypotheses, changed.hypotheses)
            assertEquals(marker, changed.generationInputs)
            assertTrue(changed.inputsChangedSinceGeneration)

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(changed, reopened.state.value.current)
            agent.draftReply = """{"kind":"Proposal","message":"Переименую","changes":{"name":"Проверка по PNG"}}"""
            reopened.dispatch(SkillAction.Assistant.Send(generated.id, "Переименуй эксперимент"))
            reopened.dispatch(SkillAction.Assistant.Approve(reopened.proposal().id))
            assertNull(reopened.state.value.assistant.error)
            val renamed = assertNotNull(reopened.state.value.current)
            assertEquals("Проверка по PNG", renamed.name)
            assertEquals(marker, renamed.generationInputs)
            assertEquals(generated.hypotheses, renamed.hypotheses)
            assertTrue(renamed.inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)

            reopened.dispatch(SkillAction.Regenerate)
            assertNull(reopened.state.value.failure)
            val replaced = assertNotNull(reopened.state.value.current)
            assertEquals(2, agent.generations)
            assertEquals(listOf(image), agent.lastGenerationFiles)
            assertTrue(replaced.hypotheses.single().id != generated.hypotheses.single().id)
            assertFalse(replaced.inputsChangedSinceGeneration)
            val afterRestart = store(connection, dao, agent)
            afterRestart.dispatch(SkillAction.Load)
            assertEquals(replaced, afterRestart.state.value.current)
            assertEquals(2, agent.generations)
        }

    @Test
    fun assistantAttachmentOnlyChangeUsesPreviousInputsWhenLegacyMarkerIsAbsent() =
        withAssistant { connection, dao, agent, project ->
            val generated = store(connection, dao, agent).generateOneCard()
            val legacy = generated.copy(revision = generated.revision + 1, generationInputs = null)
            dao.save(legacy)
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertEquals(legacy, reopened.state.value.current)
            assertFalse(legacy.inputsChangedSinceGeneration)
            val image = expectedImage(project)
            agent.draftReply = """
                {"kind":"Proposal","message":"Добавлю снимок","changes":{"attachments":{"expected":["${image.id}"]}}}
            """.trimIndent()
            reopened.dispatch(SkillAction.Assistant.Send(legacy.id, "Прикрепи снимок к результату", listOf(image)))
            reopened.dispatch(SkillAction.Assistant.Approve(reopened.proposal().id))
            assertNull(reopened.state.value.assistant.error)
            val changed = dao.list().single()
            assertEquals(legacy.expected, changed.expected)
            assertEquals(listOf(image), changed.expectedDetails.files)
            assertEquals(legacy.hypotheses, changed.hypotheses)
            assertTrue(changed.inputsChangedSinceGeneration)
            assertFalse(changed.copy(expectedDetails = legacy.expectedDetails).inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)
        }

    @Test
    fun assistantGenerationMatchesTheReviewedInputsAfterRestart() = assistantGeneratedProposal(edit = false)

    @Test
    fun editingExpectedAfterAssistantGenerationInvalidatesOnlyTheGeneratedInputs() =
        assistantGeneratedProposal(edit = true)

    @Test
    fun excludingAllProposedCardsKeepsTheInputsOfTheOriginalHypotheses() =
        withAssistant { connection, dao, agent, _ ->
            val initial = store(connection, dao, agent)
            val original = initial.generateOneCard()
            val oldId = original.hypotheses.single().id
            agent.draftReply = """
                {"kind":"Proposal","message":"Заменю гипотезу","changes":{
                  "expected":"Сравнить заголовки",
                  "hypotheses":[{"id":"$oldId","remove":true},{"name":"Заголовки","prompt":"Сверь заголовки"}]
                }}
            """.trimIndent()
            initial.dispatch(SkillAction.Assistant.Send(original.id, "Предложи замену гипотезы и измени цель"))
            val review = initial.proposal()
            val rows = review.changes.map { it.id }.filter { it.startsWith("hypotheses/") }.toSet()
            assertEquals(2, rows.size)
            initial.dispatch(SkillAction.Assistant.Edit(review.id, mapOf(), rows))
            initial.dispatch(SkillAction.Assistant.Approve(initial.proposal().id))
            assertNull(initial.state.value.assistant.error)
            val changed = dao.list().single()
            assertEquals("Сравнить заголовки", changed.expected)
            assertEquals(original.hypotheses, changed.hypotheses)
            assertEquals(original.generationInputs, changed.generationInputs)
            assertTrue(changed.inputsChangedSinceGeneration)
        }

    private fun assistantGeneratedProposal(edit: Boolean) = withAssistant { connection, dao, agent, _ ->
        val initial = store(connection, dao, agent)
        val first = initial.generateOneCard()
        val target = "Сохранить порядок элементов"
        var step = 0
        agent.assistantScript = {
            if (step++ == 0) {
                """{"kind":"GenerateHypotheses","message":"Сформирую заново","changes":{"expected":"$target"}}"""
            } else """{"kind":"Proposal","message":"Новые гипотезы готовы"}"""
        }
        initial.dispatch(SkillAction.Assistant.Send(first.id, "Уточни результат и создай новые гипотезы"))
        val proposed = initial.proposal()
        assertEquals(2, agent.generations)
        assertEquals(first, dao.list().single())
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(proposed.id, reopened.proposal().id)
        val approved = if (edit) "Сохранить ещё и заголовки" else target
        if (edit) {
            reopened.dispatch(SkillAction.Assistant.Edit(proposed.id, mapOf("expected" to approved), setOf()))
        }
        val review = reopened.proposal()
        assertEquals(approved, review.changes.single { it.id == "expected" }.after)
        reopened.dispatch(SkillAction.Assistant.Approve(review.id))
        assertNull(reopened.state.value.assistant.error)
        val saved = assertNotNull(reopened.state.value.current)
        assertEquals(approved, saved.expected)
        assertTrue(saved.hypotheses.single().id != first.hypotheses.single().id)
        assertNotNull(saved.generationInputs)
        assertEquals(edit, saved.inputsChangedSinceGeneration)
        assertFalse(saved.copy(expected = target).inputsChangedSinceGeneration)
        val restarted = store(connection, dao, agent)
        restarted.dispatch(SkillAction.Load)
        assertEquals(saved, restarted.state.value.current)
        assertEquals(2, agent.generations)
    }

    private suspend fun SkillStore.generateOneCard(): Experiment {
        dispatch(SkillAction.Load)
        val initial = assertNotNull(state.value.current)
        dispatch(SkillAction.Edit(initial.copy(hypotheses = listOf(), throughHypothesesEnabled = false, limit = 1)))
        dispatch(SkillAction.Generate())
        assertNull(state.value.failure)
        val generated = assertNotNull(state.value.current)
        assertTrue(generated.hypotheses.single().generatedByAgent)
        assertNotNull(generated.generationInputs)
        assertFalse(generated.inputsChangedSinceGeneration)
        return generated
    }

    private fun expectedImage(project: Path): PromptAttachment {
        val data = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        )
        val image = PromptAttachment(
            name = "expected.png", mimeType = "image/png", sizeBytes = data.size.toLong(),
            managedPath = "skill-builder/assistant/expected/attachment.png",
        )
        val path = project.parent.resolve("attachments").resolve(image.managedPath)
        Files.createDirectories(path.parent)
        Files.write(path, data)
        return image
    }
}
