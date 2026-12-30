package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.PreparationPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.correctFormat
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

internal open class ExperimentFixture {

    protected val testThreads = SkillTestDispatchers()

    protected val original = "Убери повторы"
    protected val example = "Пример только для проверяющего"
    protected val io = testThreads.io

    protected fun SkillStore.proposal(): AssistantProposal {
        val chat = state.value.assistant
        assertNull(chat.error)
        return assertNotNull(chat.proposal, state.value.failure.toString())
    }

    protected fun withAssistant(
        installRules: Boolean = false,
        block: suspend CoroutineScope.(DatabaseConnection, ExperimentDao, RecordedAgent, Path) -> Unit,
    ) = runBlocking {
        val temp = Files.createTempDirectory("assistant-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("assistant.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(temp.resolve("project"))
            Files.writeString(project.resolve("panel.kt"), "initial")
            SkillBuilderProjectCatalogImpl(connection, io).open(project.toString()).getOrThrow()
            val dao = ExperimentDao(connection, io, ReportImageMapper::capture, { it })
            val agent = RecordedAgent(dao, rewrite = false)
            agent.firstRunHasRules = installRules
            val setup = store(connection, dao, agent)
            setup.dispatch(SkillAction.Load)
            val input = assertNotNull(setup.state.value.current)
            val files = if (installRules) mapOf("AGENTS.md" to "Keep useful actions.") else mapOf()
            val criterion = Criterion(title = "one", levels = listOf("bad", "partial", "good"), gate = 3)
            setup.dispatch(SkillAction.Edit(input.copy(
                prompt = original, expected = "Сохрани действие", skipBaseline = true,
                hypotheses = listOf(Hypothesis("A", original, files = files)),
                rubric = Rubric(listOf(criterion)), conflictPolicy = ConflictPolicy.ContinueAndKeep,
            )))
            assertNull(setup.state.value.failure)
            block(connection, dao, agent, project)
        } finally {
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    protected fun CoroutineScope.store(
        connection: DatabaseConnection,
        dao: ExperimentDao,
        agent: RecordedAgent,
        workspace: WorkspaceDataSourceImpl? = null,
    ): SkillStore {
        val prefs = Proxy.newProxyInstance(
            PreferencesStore::class.java.classLoader, arrayOf(PreferencesStore::class.java),
        ) { _, method, _ ->
            check(method.name == "observeString")
            flowOf("{}")
        } as PreferencesStore
        val settings = ProjectSettingsDataSourceImpl(io)
        return SkillStoreImpl(
            dao, { requests, log, progress, _ ->
                // Every client owns its progress feed, as the main agent and each worker do in the store.
                object : AgentDataSource by agent {
                    override suspend fun ask(
                        input: Experiment,
                        directory: String,
                        phase: String,
                        prompt: PromptMessage,
                        snapshot: String?,
                        execution: String?,
                        onEdited: suspend (Set<String>) -> Unit,
                        isolatedReview: Boolean,
                        hasExecutionChanges: (suspend () -> Boolean)?,
                    ): AgentDataSource.Reply {
                        agent.activityScript(phase).forEach(progress)
                        return agent.ask(
                            input, directory, phase, prompt, snapshot, execution, onEdited, isolatedReview,
                            hasExecutionChanges,
                        )
                    }
                }.also { agent.attach(requests, log) }
            }, this, testThreads.worker,
            workspace ?: WorkspaceDataSourceImpl(io, settings), settings,
            SkillBuilderProjectCatalogImpl(connection, io),
            PromptLibrary(prefs, io), AgentWorkLayoutStore(prefs, io),
            CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "") },
            ProjectCheckCatalogImpl(io), TaskCheckDataSourceImpl(io, WorkspaceDataSourceImpl(io, settings)),
            dao::lastRunExperimentId,
        )
    }

    protected inner class RecordedAgent(
        private val dao: ExperimentDao,
        private val rewrite: Boolean,
    ) : AgentDataSource {

        var workers = 0
        val prompts = mutableListOf<String>()
        var assessmentScript: ((Int) -> String)? = null
        var workerAnswer: String? = null
        var onExecution: suspend (Path) -> Unit = {}
        var onAssessment: (Path) -> Unit = {}
        var assessments = 0
        val assessmentPrompts = mutableListOf<String>()
        var lastAssessment = ""
        var report = "OK"
        var plans = 0
        var generations = 0
        var unchangedRefinement = false
        var malformedRefinement = false
        var overrunRefinement = false
        var refinements = 0
        var generationBatch: String? = null
        var onGeneration: (suspend (Experiment, String, PromptMessage) -> Unit)? = null
        var lastGenerationFiles = listOf<PromptAttachment>()

        override val engines = mapOf("test" to "Local", "side" to "Side")
        var lastAssistantProfile: EngineProfile? = null
        var assistantModes: List<String>? = null
        var catalog: ((Experiment) -> SessionSettings?)? = null

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        var detached = false
        var onRecovery: suspend () -> Unit = {}
        var draftReply = ""
        var assistantScript: (() -> String)? = null
        var subagentReply = "Вывод субагента"
        var activityScript: (String) -> List<ExecutionResult.Activity> = { listOf() }
        var onAssistantPrompt: (suspend (Experiment, String, PromptMessage) -> Unit)? = null
        var lastExecution = ""
        var lastSnapshot = ""
        var firstRunHasRules = false
        var expectedGeneratedFile: Pair<String, String>? = null
        var preparations = 0
        var executionQuestionnaire = false
        var published: AgentRequest? = null
        val answered = mutableListOf<Triple<String, String, Map<String, List<String>>>>()
        private var requestsCallback: ((List<AgentRequest>) -> Unit)? = null
        private var logCallback: ((String) -> Unit)? = null

        /** The store wires its own callbacks so the fixture can raise and decline a questionnaire. */
        fun attach(requests: (List<AgentRequest>) -> Unit, log: (String) -> Unit) {
            requestsCallback = requests
            logCallback = log
        }
        var onPreparation: (suspend (Experiment, String, PromptMessage) -> Unit)? = null
        var preparationReply = """{"paths":[]}"""
        var researchReply: String? = null
        var researches = 0
        var lastResearch: PromptMessage? = null
        var onResearch: (suspend () -> Unit)? = null
        var liveResearch: SkillState? = null
        var onDiscover: (() -> Unit)? = null
        var liveDiscover: SkillState? = null
        var lastDraftPrompt = ""

        override suspend fun verifyRelease(snapshot: String) {
            check(!detached) { "Статус предыдущей сессии неизвестен. Завершите работу агента и разблокируйте папку." }
        }

        override suspend fun verifyRecovery(snapshot: String) {
            onRecovery()
            detached = false
        }

        override suspend fun discover(input: Experiment, folder: String): AgentDataSource.Settings {
            onDiscover?.invoke()
            val supplied = catalog?.invoke(input)
            if (supplied != null || input.engine != "side") {
                return AgentDataSource.Settings(supplied ?: SessionSettings(), false)
            }
            fun selector(id: String, value: String) =
                SessionSettings.Selector(id, value, listOf(SessionSettings.Choice(value, value)))
            val modes = assistantModes
            val mode = when {
                modes == null -> selector("mode", input.executionMode)
                modes.isEmpty() -> null
                else -> SessionSettings.Selector(
                    "mode", input.executionMode.takeIf { it in modes } ?: modes.first(),
                    modes.map { SessionSettings.Choice(it, it) },
                )
            }
            val settings = SessionSettings(
                model = selector("model", input.model),
                reasoning = selector("effort", input.effort),
                securityMode = mode,
                options = listOf(
                    SessionSettings.Option("fast", "Fast", null, null, SessionSettings.Value.Toggle(true)),
                ),
            )
            return AgentDataSource.Settings(settings, false)
        }

        override suspend fun checkDelivery(experiment: String) = AgentDataSource.Delivery.NoOutstandingAnswer

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) {
            answered += Triple(request.id, option, values)
        }

        override suspend fun ask(
            input: Experiment,
            directory: String,
            phase: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
            onEdited: suspend (Set<String>) -> Unit,
            isolatedReview: Boolean,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            if (execution != null) {
                val key = UUID.randomUUID().toString()
                dao.access {
                    bindSession(key, input.id, snapshot, execution, phase)
                    sessionClosed(key)
                    confirmClose(key)
                }
            }
            return when (phase) {
                DraftPhase, AssistantPhase, AgentDataSource.SubagentPhase -> dialog(phase, input, directory, prompt)
                "Гипотезы" -> {
                    assertFalse(input.writeInProject)
                    assertNull(snapshot)
                    assertNull(execution)
                    onGeneration?.invoke(input, directory, prompt)
                    generations++
                    lastGenerationFiles = prompt.attachedFiles
                    generationBatch?.let { return Reply(it) }
                    if (rewrite) Reply("""[{"name":"A","prompt":"Версия 1","files":{}}]""")
                    else Reply("""[{"name":"A","prompt":"$original","files":{"AGENTS.md":"Keep useful actions."}}]""")
                }
                "Доработка гипотезы" -> refinementReply(prompt).correctFormat(prompt.format) { _, correction ->
                    assertTrue("Correct only" in correction)
                    refinementReply(prompt)
                }
                "Критерии" -> {
                    assertTrue(example in prompt.text)
                    plans++
                    Reply("""{"criteria":[{"title":"one","levels":["bad","partial","good"],"gate":3}],
                        "checks":[{"title":"one","path":"panel.kt","text":"message","count":1},
                        {"title":"keep","path":"panel.kt","text":"action","count":1,"counterexample":true}]}""")
                }
                PreparationPhase -> prepare(input, directory, prompt, snapshot, execution)
                "Исполнение" -> {
                    declineExecutorQuestionnaire()
                    execute(prompt, execution, snapshot, directory, onEdited, hasExecutionChanges)
                }
                "Оценка" -> assess(prompt, directory, input, isolatedReview)
                else -> error("Unexpected phase $phase")
            }
        }

        /** A worker answers with its own text; the draft and the main agent answer from their scripts. */
        private suspend fun dialog(
            phase: String,
            input: Experiment,
            directory: String,
            prompt: PromptMessage,
        ): Reply {
            if (phase == AgentDataSource.SubagentPhase) return Reply(subagentReply)
            if (phase == AssistantPhase) {
                lastAssistantProfile = input.executionProfile
                onAssistantPrompt?.invoke(input, directory, prompt)
            }
            lastDraftPrompt = prompt.text
            return Reply(assistantScript?.invoke() ?: draftReply)
        }

        /** The data source declines an unattended executor questionnaire like the operator's cancel. */
        private suspend fun declineExecutorQuestionnaire() {
            if (!executionQuestionnaire || answered.isNotEmpty()) return
            val request = AgentRequest(
                "fixture-session", "executor-questionnaire", "Нужны уточнения по задаче",
                mapOf("submit" to "Ответить", "decline" to "Отменить запрос"),
                fields = listOf(
                    AgentRequest.Field(
                        "source", "Источник спецификации", true,
                        mapOf("commit" to "Коммит", "wiki" to "Wiki"), false, false,
                    ),
                    AgentRequest.Field(
                        "index", "Запись индекса", true,
                        mapOf("keep" to "Оставить", "refresh" to "Обновить"), false, false,
                    ),
                ),
            )
            published = request
            requestsCallback?.invoke(listOf(request))
            answer(request, "decline", mapOf())
            logCallback?.invoke("Запрос агента отклонён автоматически: серия идёт без оператора")
            requestsCallback?.invoke(listOf())
        }

        /** An overlong refinement reply is truncated to the first proposal by the interactor. */
        private fun refinementReply(prompt: PromptMessage): Reply {
            refinements++
            assertTrue("Версия 1" in prompt.text)
            val extra = when {
                unchangedRefinement ->
                    """[{"name":"A","prompt":"Версия 1","files":{"AGENTS.md":"Keep useful actions."}}]"""
                overrunRefinement && refinements == 1 ->
                    """[{"name":"A","prompt":"Версия 2","files":""" +
                        """{"AGENTS.md":"Keep useful actions."}},""" +
                        """{"name":"B","prompt":"Версия 2b","files":{}}]"""
                malformedRefinement && refinements == 1 ->
                    """[{"name":"A","description":"Черновик"},"prompt":"Версия 2","files":{}}]"""
                else -> """[{"name":"A","prompt":"Версия 2","files":{"AGENTS.md":"Keep useful actions."}}]"""
            }
            return Reply(extra)
        }

        /** Shared project research shares the preparation phase with the exclusion proposal. */
        private suspend fun prepare(
            input: Experiment,
            directory: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
        ): Reply {
            assertFalse(input.writeInProject)
            assertNull(snapshot)
            assertNull(execution)
            val research = researchReply?.takeIf { "<existing_exclusions>" !in prompt.text }
            if (research != null) {
                researches++
                lastResearch = prompt
                onResearch?.invoke()
                return Reply(research)
            }
            preparations++
            onPreparation?.invoke(input, directory, prompt)
            assertTrue("<existing_exclusions>" in prompt.text)
            return Reply(preparationReply)
        }

        private suspend fun execute(
            prompt: PromptMessage,
            execution: String?,
            snapshot: String?,
            directory: String,
            onEdited: suspend (Set<String>) -> Unit,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            prompts += prompt.text
            lastExecution = execution.orEmpty()
            lastSnapshot = snapshot.orEmpty()
            workers++
            val path = Path.of(directory)
            val configured = Files.exists(path.resolve("AGENTS.md"))
            assertEquals(firstRunHasRules || workers > (if (rewrite) 2 else 1), configured)
            val generatedFile = expectedGeneratedFile
            if (generatedFile != null) {
                val (file, text) = generatedFile
                assertEquals(text, Files.readString(path.resolve(file)))
            }
            val value = if (configured) "message action" else "message message"
            Files.writeString(path.resolve("panel.kt"), value)
            onEdited(setOf("panel.kt"))
            onExecution(path)
            val answer = if (rewrite && workers == 2) {
                assertTrue(checkNotNull(hasExecutionChanges).invoke())
                ""
            } else workerAnswer ?: "finished"
            return Reply(answer, charge = ExecutionResult.Charge(0.05, "USD"))
        }

        private fun assess(
            prompt: PromptMessage,
            directory: String,
            input: Experiment,
            isolatedReview: Boolean,
        ): Reply {
            assessments++
            onAssessment(Path.of(directory))
            lastAssessment = prompt.text
            assessmentPrompts += prompt.text
            val scripted = assessmentScript
            if (scripted != null) {
                return Reply(scripted(assessments), assessmentActions = setOf("verify-panel", "probe-panel"))
            }
            check(assessments != 2) { "Disconnected" }
            assertFalse("Keep useful actions" in prompt.text)
            assertFalse("Версия 1" in prompt.text)
            assertFalse("Версия 2" in prompt.text)
            val root = Path.of(directory)
            if (Files.exists(root.resolve("package.json"))) {
                assertFalse(input.writeInProject)
                assertTrue(isolatedReview)
                assertTrue(Files.exists(root.resolve("panel.kt")))
            }
            val level = if ("message message" in prompt.text) 2 else 3
            return Reply(
                """{"rows":[{"id":1,"level":$level,"evidence":"checked"}],
                "regressions":[],"reportMarkdown":"$report"}""",
                charge = ExecutionResult.Charge(0.01, "USD"),
                assessmentActions = setOf("verify-panel"),
            )
        }
    }
}
