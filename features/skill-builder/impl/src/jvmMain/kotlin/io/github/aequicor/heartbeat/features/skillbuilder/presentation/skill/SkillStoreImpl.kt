package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog.Outcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ApplyInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.CriteriaInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.SharedPreparationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExecutionInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentPreparationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.GenerationJournal
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.RubricInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.StructuredFailureException
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.VerificationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardRun
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.asStructuredFailure
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.failureOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.GenerationPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.preparationInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.restartFrom
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.stopsAfter
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SnapshotExclusions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.canResumeWith
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.followSourcePrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forOriginalTask
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.freezeTransfer
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.generationInputsAfterEdit
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hasMoreAfter
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hasRunPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isSeedDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.nextVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.researchPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.sameCriteria
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.saveVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.selectVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionsOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withCriteriaProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.DraftChat
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Phase
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Preparation.Next
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

private const val ActivityLimit = 240
private const val RevisionWindow = 100

@Suppress("LongParameterList") // The store composes its interactors from the injected data sources.
internal class SkillStoreImpl(
    private val dao: ExperimentDataSource,
    private val agentFactory: (
        (List<AgentRequest>) -> Unit,
        (String) -> Unit,
        (ExecutionResult.Activity) -> Unit,
        (List<Subagent>) -> Unit,
    ) -> AgentDataSource,
    private val scope: CoroutineScope,
    private val defaultDispatcher: CoroutineDispatcher,
    private val workspace: WorkspaceDataSource,
    private val settingsSource: ProjectSettingsDataSource,
    private val catalog: SkillBuilderProjectCatalog,
    private val library: PromptLibrary,
    private val layout: AgentWorkLayoutStore,
    checks: CheckDataSource,
    checkCatalog: ProjectCheckCatalog,
    taskChecks: TaskCheckDataSource,
    private val lastRunExperimentId: suspend () -> String?,
) : SkillStore {

    private val mutable = MutableStateFlow(SkillState())
    override val state = mutable.asStateFlow()
    private val current get() = requireNotNull(state.value.current)
    private val lock = Mutex()
    private val revisions = linkedMapOf<Pair<String, Long>, Experiment>()
    private val editJson = Json { encodeDefaults = true }
    private val domain = ExperimentInteractor()
    private val application = ApplyInteractor(workspace)
    private val agent = agentFactory({ list ->
        val receipt = list.singleOrNull()?.takeIf { it.acknowledged }
        mutable.update { state ->
            if (receipt != null) state.copy(requestReceipt = receipt.session to receipt.id)
            else state.copy(requests = list)
        }
    }, ::log, ::publish, { list -> mutable.update { it.copy(subagents = list) } })
    private val generationJournal = GenerationJournal(dao, workspace)
    private val criteria = CriteriaInteractor(agent, generationJournal)
    private val experimentPreparation = ExperimentPreparationInteractor(agent, settingsSource, workspace)
    private val rubric = RubricInteractor()
    private val hypotheses = HypothesisInteractor(agent, workspace, domain)
    private val verification = VerificationInteractor(workspace, checks, checkCatalog, taskChecks, ::log)
    private val runner = ExecutionInteractor(
        dao, agent, workspace, verification,
        ExecutionInteractor.Events(
            log = { state.value.log },
            activity = { state.value.activity },
            preview = { artifacts -> mutable.update { it.copy(liveArtifacts = artifacts) } },
            shouldPause = { environment, number ->
                writes.withLock {
                    val stop = current.stopsAfter(environment, number)
                    if (!stop) mutable.update { it.copy(phase = Phase.Evaluate) }
                    stop
                }
            },
            onCapture = { log("Исполнитель завершил работу. Проверяем изменения файлов.") },
            onMissing = { ids ->
                log(if (ids.isEmpty()) "Уточнение регрессий" else "Дооценка · критерии № ${ids.joinToString()}")
            },
        ),
    ) { number ->
        mutable.update { it.copy(phase = Phase.Evaluate) }
        log("Оценка · Повтор $number")
    }
    private val writes = Mutex()
    private val cards = CardDrafts()
    private val generation = Generation()
    private val drafts = Drafts()
    private val folders = Folders()
    private val runActions = RunActions()
    private val recovery = ProjectRecovery()
    private val runGuard = RunGuard()
    private val execution = Execution()
    private val profiles = Profiles()
    private val projectSettings = ProjectSettingsEditor()
    private val preparation = PreparationEditor()
    private val discussions = Discussions()
    private val reviews = Reviews()
    private val assistant = AssistantCoordinator(
        mutable, lock, scope, defaultDispatcher, dao, workspace, verification,
        project = { input -> drafts.project(input).path },
        prepare = preparation::forAssistant,
        control = runActions::assistantControl,
        refresh = { input ->
            val history = dao.history(input.id)
            val run = history.firstOrNull()
            val earlier = history.drop(1)
            drafts.publishInput(input)
            mutable.update {
                it.copy(run = run, earlierRuns = earlier, comparedResult = null, before = mapOf(), projectFiles = null,
                    reportImages = null, reviewEditor = null, image = null, imageExecution = null)
            }
        },
        factory = agentFactory,
    )

    @Volatile
    private var work: Job? = null

    init {
        scope.launch {
            agent.engineCatalog.collect { engines -> mutable.update { it.copy(engines = engines) } }
        }
    }

    private fun log(line: String) = mutable.update { it.copy(log = it.log + line) }

    private fun publish(item: ExecutionResult.Activity) = mutable.update { current ->
        val rows = current.activity
        val index = rows.indexOfLast { it.id == item.id && it.phase == item.phase }
        val next = if (index < 0) (rows + item).takeLast(ActivityLimit)
        else rows.toMutableList().apply { this[index] = item }
        current.copy(activity = next)
    }

    override suspend fun dispatch(action: SkillAction) {
        if (state.value.waiting != null && !action.allowedOnPause()) return
        if (assistant.handles(action)) return
        observeFailure(stageFor(action)) {
            if (state.value.preparation != null && !state.value.accepts(action)) {
                return@observeFailure
            }
            if (preparation.handle(action)) return@observeFailure
            if (projectSettings.handle(action)) return@observeFailure
            if (profiles.handle(action)) return@observeFailure
            if (reviews.handle(action)) return@observeFailure
            if (runActions.handleRunAction(action) || generation.handle(action)) return@observeFailure
            runActions.dispatchExecution(action)
        }
    }

    private inner class RunActions {

        suspend fun dispatchExecution(action: SkillAction) {
            when (action) {
                is SkillAction.Navigate -> navigate(action)
                is SkillAction.RunVersion -> runWork("Запуск гипотезы") {
                    check(current.hypotheses.any { it.id == action.id && it.version == action.version }) {
                        "Выбранная версия изменилась."
                    }
                    execution.runExperiment(action.id)
                }
                SkillAction.Start -> runWork("Проверка окружения") { execution.execute() }
                SkillAction.RunExperiment -> runWork("Подготовка эксперимента") {
                    execution.runExperiment()
                }
                SkillAction.ResumeRun -> runWork("Продолжение серии") { execution.resume() }
                else -> editState(action)
            }
        }

        suspend fun assistantControl(kind: WizardRun, runId: String?, result: String?) {
            check(runId != null && runId == state.value.run?.id) { "Серия изменилась." }
            when (kind) {
                WizardRun.None -> execution.applyResult(SkillAction.Apply(runId, checkNotNull(result)))
                WizardRun.Stop -> {
                    check(state.value.seriesRunning) { "Серия уже завершена." }
                    val active = checkNotNull(work)
                    active.cancel()
                    active.join()
                }
                WizardRun.Resume, WizardRun.ResumeEvaluation -> {
                    runWork("Продолжение по запросу", fromAssistant = true) {
                        if (kind == WizardRun.Resume) execution.resume() else execution.resumeSavedEvaluation()
                    }
                    val failure = state.value.failure
                    if (failure != null) error(failure.message)
                }
                else -> error("Неизвестное действие")
            }
        }

        suspend fun handleRunAction(action: SkillAction): Boolean {
            when (action) {
                SkillAction.CheckDelivery -> execution.checkDelivery()
                SkillAction.IndexFiles -> drafts.indexFiles()
                is SkillAction.LoadReportImages -> execution.loadReportImages(action.execution)
                is SkillAction.SaveReportIllustration -> execution.illustrate(action)
                SkillAction.Stop -> work?.cancel()
                SkillAction.RestoreProject -> recovery.restoreProject()
                SkillAction.ReleaseProjectLock -> recovery.releaseProjectLock()
                is SkillAction.CompleteAssessment -> runWork("Дооценка критериев", action) {
                    execution.completeAssessment(action.execution)
                }
                is SkillAction.Reassess -> runWork("Переоценка ответов", action) { execution.reassess(action.snapshot) }
                SkillAction.ResumeEvaluation -> resumeEvaluation(action)
                is SkillAction.ChangeConditions -> execution.changeConditions(action)
                is SkillAction.Answer -> discussions.answer(action)
                else -> return false
            }
            return true
        }

        private suspend fun resumeEvaluation(action: SkillAction) {
            if (!state.value.blocked) {
                runWork("Продолжение оценки", action) { execution.resumeSavedEvaluation() }
                return
            }
            recovery.resumeEvaluation()
            // The released folder lets the frozen queue continue as after any other saved evaluation.
            if (state.value.canResumeRun) runWork("Продолжение серии") { execution.resume() }
            else mutable.update { it.copy(step = Step.Comparison) }
        }
    }

    // Navigation only updates the visible step. Reading saved repeats must not wait for workspace recovery.
    private fun navigate(action: SkillAction.Navigate) = mutable.update { state ->
        if (!state.accepts(action)) return@update state
        state.copy(
            step = action.step,
            requestedResult = action.execution?.takeIf { id ->
                action.step == Step.Comparison && state.run?.results?.any { it.id == id } == true
            },
            pinnedStep = action.step.takeIf { state.busy != null || state.seriesRunning },
            reviewingDrafts = state.seriesRunning && action.step == Step.Hypotheses,
            reviewEditor = null,
        )
    }

    private suspend fun editState(action: SkillAction) = lock.withLock {
        val active = state.value
        if (!active.accepts(action)) return@withLock
        if (action is SkillAction.Edit && !active.idle &&
            action.value.runInWorktree != active.current?.runInWorktree
        ) return@withLock
        if (!state.value.seriesRunning && action.clearsFailure()) {
            mutable.update { it.copy(failure = null, retry = null) }
        }
        applyEdit(action)
    }

    @Suppress("CyclomaticComplexMethod") // Explicit dispatcher over the available user actions.
    private suspend fun applyEdit(action: SkillAction) {
        when (action) {
            is SkillAction.SavePromptTemplate -> {
                val saved = library.save(action)
                mutable.update { it.copy(promptLibrary = saved) }
            }
            is SkillAction.SaveAgentWorkLayout -> {
                val saved = layout.save(SkillState.AgentWorkLayout(action.expandedWidthDp, action.chatFraction))
                mutable.update { it.copy(agentWorkLayout = saved) }
            }
            SkillAction.Load -> {
                folders.refresh()
                val saved = library.load()
                val savedLayout = layout.load()
                mutable.update { it.copy(promptLibrary = saved, agentWorkLayout = savedLayout) }
            }
            is SkillAction.Folder -> folders.handle(action)
            is SkillAction.Create -> drafts.create(action.project)
            is SkillAction.Select -> drafts.select(state.value.experiments.first { it.id == action.id })
            is SkillAction.Edit -> drafts.edit(action.value)
            is SkillAction.SelectVersion -> {
                val next = current.selectVersion(action.id, action.version)
                if (next.hypotheses != current.hypotheses) drafts.save(next)
            }
            is SkillAction.PreviewVersion -> execution.previewVersion(action)
            is SkillAction.ApplyVersion -> execution.applyVersion(action.confirm)
            is SkillAction.ConfirmCriteria -> {
                val pending = state.value.pendingCriteria ?: return
                mutable.update { it.copy(pendingCriteria = null) }
                if (action.confirm) {
                    check(pending.id == current.id && pending.revision == current.revision) {
                        "Эксперимент изменился. Проверьте критерии заново."
                    }
                    drafts.save(pending, criteriaConfirmed = true)
                }
            }
            is SkillAction.Draft -> cards.updateDraft(action)
            is SkillAction.ApproveDraftProposal -> cards.approveProposal(action)
            is SkillAction.RejectDraftProposal -> cards.rejectProposal(action)
            is SkillAction.Commit -> drafts.commit(action)
            is SkillAction.Rubric -> drafts.editRubric(action)
            SkillAction.Check -> recovery.checkWorkspace()
            is SkillAction.ViewImage -> execution.image(action.execution)
            is SkillAction.Apply -> execution.applyResult(action)
            else -> Unit
        }
    }

    private suspend fun observeFailure(
        stage: ExecutionResult.Failure.Stage,
        operation: suspend () -> Unit,
    ) {
        runCatching { operation() }.rethrowCancellation().onFailure { cause ->
            if (cause !is Exception) throw cause
            val failure = (cause as? StructuredFailureException)?.failure ?: failureOf(stage, cause)
            // Keep the first failure: a recovery error must not hide the failure that stopped the run.
            mutable.update { if (it.failure == null) it.copy(failure = failure) else it }
        }
    }

    private inner class Folders {

        suspend fun handle(action: SkillAction.Folder) {
            mutable.update { it.copy(folderName = null, failure = null, retry = null) }
            when (action) {
                SkillAction.Folder.Cancel -> Unit
                SkillAction.Folder.Failed -> error("Не удалось открыть окно выбора папки.")
                is SkillAction.Folder.Open -> open(action)
                is SkillAction.Folder.Rename -> change { catalog.rename(action.id, action.name) }
                is SkillAction.Folder.Archive -> change { catalog.archive(action.id) }
                is SkillAction.Folder.Restore -> change(action.id) { catalog.restore(action.id) }
                is SkillAction.Folder.Delete -> deleteProject(action.id)
            }
        }

        private suspend fun change(preferred: String? = null, operation: suspend () -> Result<Unit>) {
            withContext(defaultDispatcher) { operation().getOrThrow() }
            refresh(preferred)
        }

        private suspend fun deleteProject(id: String) {
            val path = (state.value.projects + state.value.archivedProjects).firstOrNull { it.id == id }?.path
            if (!path.isNullOrBlank()) recovery.recoverWorkspace(path)
            withContext(defaultDispatcher) { catalog.delete(id).getOrThrow() }
            refresh()
        }

        private suspend fun open(action: SkillAction.Folder.Open) {
            val result = withContext(defaultDispatcher) { catalog.open(action.directory, action.name).getOrThrow() }
            when (result) {
                is Outcome.Opened -> refresh(result.id)
                is Outcome.NameConflict -> requestName(action.directory, result.name, "Название уже занято.")
                Outcome.InvalidDirectory -> error("Выберите доступную папку проекта.")
                Outcome.InvalidName -> requestName(action.directory, action.name.orEmpty(), "Укажите другое название.")
            }
        }

        private fun requestName(path: String, suggested: String, message: String) {
            mutable.update { it.copy(folderName = SkillState.FolderName(path, suggested, message)) }
        }

        suspend fun refresh(preferred: String? = null) {
            val projects = withContext(defaultDispatcher) { catalog.list().getOrThrow() }
            val active = projects.filterNot { it.archived }.map { it.toState() } +
                SkillState.Project(":unbound:", "Без папки", "")
            val archived = projects.filter { it.archived }.map { it.toState() }
            val ids = active.map { it.id }.toSet()
            check(preferred == null || preferred in ids) { "Папка проекта больше недоступна." }
            val experiments = dao.list().filter { it.project in ids }
            val previous = state.value.current
            val interrupted = if (previous == null && preferred == null) interruptedRun(experiments) else null
            val selectedId = previous?.id ?: interrupted?.inputs?.id
            val selected = experiments.firstOrNull { it.id == selectedId }
            val target = preferred ?: selected?.project ?: experiments.firstOrNull()?.project ?: active.first().id
            val existing = selected?.takeIf { it.project == target } ?: experiments.firstOrNull { it.project == target }
            val base = if (previous == existing && existing != null) state.value
            else SkillState(
                promptLibrary = state.value.promptLibrary,
                agentWorkLayout = state.value.agentWorkLayout,
                chats = state.value.chats,
            )
            mutable.value = base.copy(
                projects = active, archivedProjects = archived, experiments = experiments, engines = agent.engines,
            )
            if (existing == null) drafts.create(target)
            else if (previous != existing || preferred != null) drafts.select(existing, interrupted)
        }

        private suspend fun interruptedRun(experiments: List<Experiment>): ExecutionSnapshot? {
            if (experiments.size < 2) return null
            val id = lastRunExperimentId()
            // The first experiment is already selected by default.
            val input = experiments.firstOrNull { it.id == id && id != experiments.first().id }
            return input?.let { dao.currentRun(it.id) }?.takeIf {
                val loaded = SkillState(current = input, run = it)
                loaded.waiting != null || loaded.editingResult != null || loaded.canResumeRun
            }
        }

        private fun SkillBuilderProjectCatalog.Project.toState(): SkillState.Project =
            SkillState.Project(id, name, path)
    }

    private inner class CardDrafts {

        suspend fun updateDraft(action: SkillAction.Draft) {
            if (action.experiment != current.id) return
            val id = action.value.id
            if (action.discard) discussions.discard(action.experiment, id)
            else if (state.value.chats[id]?.running == true) return
            persist(action.experiment, action.value, action.discard)
        }

        // Drafts are saved independently, including when the user has switched to another experiment.
        suspend fun persist(experiment: String, value: Hypothesis, discard: Boolean = false) = writes.withLock {
            val input = state.value.experiments.firstOrNull { it.id == experiment } ?: return@withLock
            val entries = if (discard) input.drafts - value.id
            else input.drafts + (value.id to value.asDraftIn(input))
            val proposals = if (discard) input.proposals - value.id else input.proposals
            if (entries == input.drafts && proposals == input.proposals) return@withLock
            val next = input.copy(drafts = entries, proposals = proposals)
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }

        private suspend fun saveDraftAndProposal(
            experiment: String,
            draft: Hypothesis,
            proposal: Hypothesis?,
        ) = writes.withLock {
            val input = state.value.experiments.firstOrNull { it.id == experiment } ?: return@withLock
            val proposals = if (proposal == null) {
                input.proposals - draft.id
            } else {
                input.proposals + (draft.id to proposal)
            }
            val next = input.copy(drafts = input.drafts + (draft.id to draft), proposals = proposals)
            if (next.drafts == input.drafts && next.proposals == input.proposals) return@withLock
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }

        suspend fun beginDiscussion(experiment: String, sent: Hypothesis) = writes.withLock {
            val input = state.value.experiments.firstOrNull { it.id == experiment } ?: return@withLock
            if (input.drafts[sent.id] == sent) return@withLock
            val next = input.copy(drafts = input.drafts + (sent.id to sent))
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }

        suspend fun finishConversation(experiment: String, draft: Hypothesis) =
            saveDraftAndProposal(experiment, draft, null)

        suspend fun stageProposal(experiment: String, draft: Hypothesis, proposal: Hypothesis) =
            saveDraftAndProposal(experiment, draft, proposal)

        suspend fun approveProposal(action: SkillAction.ApproveDraftProposal) {
            val input = current
            if (action.experiment != input.id) return
            val proposal = input.proposals[action.hypothesis]
            val draft = input.drafts[action.hypothesis]
            if (proposal == null || draft == null) return
            val approved = proposal.copy(
                version = draft.version, parentVersion = draft.parentVersion,
                draft = draft.draft,
                images = draft.images,
                attachments = draft.attachments,
                fileAttachments = draft.fileAttachments,
                throughRepeatLimit = draft.throughRepeatLimit,
                conversation = proposal.conversation.ifEmpty { draft.conversation },
            )
            val next = input.copy(
                drafts = input.drafts + (action.hypothesis to approved),
                proposals = input.proposals - action.hypothesis,
            )
            withContext(defaultDispatcher) { domain.validate(next).getOrThrow() }
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }

        suspend fun rejectProposal(action: SkillAction.RejectDraftProposal) = writes.withLock {
            val input = state.value.experiments.firstOrNull { it.id == action.experiment } ?: return@withLock
            if (action.hypothesis !in input.proposals) return@withLock
            val next = input.copy(proposals = input.proposals - action.hypothesis)
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }
    }

    private suspend fun runWorker(
        snapshot: ExecutionSnapshot,
        path: String,
        folder: String,
        variant: Hypothesis?,
        number: Int,
    ): ExecutionResult {
        val armed = current.stopsAfter(variant?.id ?: "baseline", number)
        val policy = snapshot.inputs.conflictPolicy
        val keep = snapshot.worktree != null && policy == ConflictPolicy.ContinueAndKeep
        val baseline = if (armed || keep) workspace.prepareReview(folder, path) else null
        val started = System.currentTimeMillis()
        val trial = workspace.variant(folder, variant?.files.orEmpty(), ::log)
        mutable.update { it.copy(phase = Phase.Execute) }
        return runner.execute(snapshot, trial, variant, number).getOrThrow().also { row ->
            if (keep && row.review == null && !snapshot.hasMoreAfter(row)) {
                agent.verifyRelease(snapshot.id)
                workspace.expose(folder, trial, row, variant?.files.orEmpty().keys, baseline, started)
            }
            if (row.review == ExecutionResult.Review.Waiting) withContext(NonCancellable) {
                execution.refresh()
                mutable.update { it.copy(step = Step.Queue, reviewingDrafts = false) }
                val exposure = runCatching {
                    agent.verifyRelease(snapshot.id)
                    workspace.expose(folder, trial, row, variant?.files.orEmpty().keys, baseline, started)
                }.rethrowCancellation()
                mutable.update {
                    it.copy(reviewConflict = exposure.exceptionOrNull()?.let { cause ->
                        cause.message ?: "Перенос в проект не завершён."
                    }, manualChanges = null)
                }
            }
        }
    }

    private inner class Drafts {

        suspend fun edit(value: Experiment) {
            if (value.id != current.id) return
            val edited = mergeEdit(value)
            val removed = current.hypotheses.map { it.id }.toSet() - edited.hypotheses.map { it.id }.toSet()
            val entries = (current.drafts - removed).mapValues { (id, draft) ->
                val old = current.hypotheses.firstOrNull { it.id == id }
                val next = edited.hypotheses.firstOrNull { it.id == id }
                if (old != null && next != null && next.throughRepeatLimit != old.throughRepeatLimit) {
                    draft.copy(throughRepeatLimit = next.throughRepeatLimit)
                } else draft
            }
            val proposed = edited.copy(
                versionHistory = current.versionHistory.filterKeys { it !in removed },
                drafts = entries,
                proposals = current.proposals.filterKeys { it in entries },
            ).followSourcePrompt(current.prompt).applyThroughSettings(current)
            check(proposed.hasSameAccess(current)) {
                "Откройте параметры агентов, чтобы изменить настройки доступа."
            }
            val changed = current.prompt != proposed.prompt || current.expected != proposed.expected ||
                current.instructions != proposed.instructions
            val instructions = current.prompts.criteria != proposed.prompts.criteria ||
                current.criteriaDetails != proposed.criteriaDetails
            val attachments = current.promptDetails != proposed.promptDetails ||
                current.expectedDetails != proposed.expectedDetails
            removed.forEach { discussions.discard(current.id, it) }
            save(if (changed || instructions || attachments) proposed.copy(taskChecks = listOf()) else proposed,
                replaceDrafts = true)
        }

        suspend fun editRubric(action: SkillAction.Rubric) {
            val input = current
            val next = when (action) {
                is SkillAction.Rubric.Add -> rubric.add(input, action.draft)
                is SkillAction.Rubric.Update -> rubric.update(input, action.id, action.draft)
                is SkillAction.Rubric.Remove -> rubric.remove(input, action.id)
                is SkillAction.Rubric.SetWeight -> rubric.setWeight(input, action.id, action.weight)
            }.getOrThrow()
            if (next != input) save(next)
        }

        suspend fun commit(action: SkillAction.Commit) {
            val value = action.value.asDraftIn(current).copy(draft = null)
            val inactive = action.experiment != current.id || state.value.chats[value.id]?.running == true
            val original = current.hypotheses.firstOrNull { it.id == value.id }
            val reviewed = state.value.editedHypothesis?.takeIf { it.id == value.id }
            val manual = reviewed != null
            if (inactive || reviewed != null && !value.changesExecution(reviewed)) return
            val active = state.value.run?.takeIf { state.value.seriesRunning || manual }
            if (active != null) {
                if (original == null || !manual && current.drafts[value.id] != action.value) return
                check(active.canResumeWith(current)) { "Настройки эксперимента изменились." }
            }
            save(
                current.saveVersion(value).copy(
                    drafts = current.drafts - value.id,
                    proposals = current.proposals - value.id,
                ),
                replaceDrafts = true, resumeSnapshotId = active?.id,
            )
            discussions.discard(action.experiment, value.id)
        }

        private fun mergeEdit(value: Experiment): Experiment {
            if (value.revision == current.revision) return value
            val base = revisions[value.id to value.revision] ?: error("Эксперимент изменён. Откройте его заново.")
            val previous = editJson.encodeToJsonElement(base).jsonObject
            val proposed = editJson.encodeToJsonElement(value).jsonObject
            val latest = editJson.encodeToJsonElement(current).jsonObject.toMutableMap()
            proposed.forEach { (key, field) ->
                if (key != "revision" && field != previous[key]) latest[key] = field
            }
            return Json.decodeFromJsonElement(JsonObject(latest))
        }

        private fun remember(value: Experiment) {
            revisions[value.id to value.revision] = value
            while (revisions.size > RevisionWindow) revisions.remove(revisions.keys.first())
        }

        suspend fun create(project: String) {
            check(state.value.projects.any { it.id == project }) { "Проект недоступен." }
            if (project != ":unbound:") {
                withContext(defaultDispatcher) { catalog.directoryFor(project).getOrThrow() }
            }
            // The latest experiment may have repeat settings even if no agents have been configured yet.
            val history = state.value.experiments.asSequence().filter { it.project == project }
            val fresh = Experiment.fresh(project, agent.engines.keys.firstOrNull().orEmpty(), history.firstOrNull())
            val previous = history.firstOrNull { it.hasAgentSettings() }
            val input = if (previous == null) fresh else fresh.withExecution(previous.executionProfile)
                .withAssessment(previous.assessmentProfile)
                .withCriteriaProfile(previous.criteriaProfile)
                .withPreparation(previous.preparationProfile)
                .copy(generation = previous.generationProfile, assistant = previous.assistant)
            dao.save(input)
            mutable.update { it.copy(experiments = listOf(input) + it.experiments) }
            select(input)
        }

        suspend fun indexFiles() {
            val input = current
            if (input.project == ":unbound:") return
            val data = project(input, true)
            mutable.update {
                if (it.current?.id == input.id) it.copy(projectFiles = data.files, before = data.before) else it
            }
        }

        suspend fun project(input: Experiment, index: Boolean = false): WorkspaceDataSource.Project {
            val project = state.value.projects.first { it.id == input.project }
            val authorized = withContext(defaultDispatcher) { catalog.directoryFor(project.id).getOrThrow() }
            check(authorized == project.path) { "Рабочая папка проекта изменилась. Откройте мастер заново." }
            val reviewed = if (index) {
                (input.hypotheses + input.drafts.values).flatMap { it.files.keys }.toSet()
            } else setOf()
            return workspace.project(authorized, index, reviewed)
        }

        suspend fun select(input: Experiment, interrupted: ExecutionSnapshot? = null) {
            val latest = interrupted ?: dao.currentRun(input.id)
            val earlier = dao.history(input.id).filterNot { it.id == latest?.id }
            val conversation = assistant.load(input, latest)
            val unknown = agent.checkDelivery(input.id) == AgentDataSource.Delivery.Unknown
            val path = state.value.projects.firstOrNull { it.id == input.project }?.path
            val pending = path?.takeIf { it.isNotBlank() }?.let { dao.guardFor(it) }
            val showHistory = latest != null && latest.results.isNotEmpty() &&
                pending?.operation == "run" && pending.snapshot == latest.id
            remember(input)
            mutable.update {
                it.copy(current = input, image = null, imageExecution = null, reportImages = null, reviewEditor = null,
                    retainedWorktree = null,
                    assistant = conversation, earlierRuns = earlier, pendingCriteria = null, versionPreview = null,
                    run = latest, manualChanges = null, reviewConflict = null, requestedResult = null,
                    step = if (showHistory || latest?.results?.lastOrNull()?.review == ExecutionResult.Review.Editing) {
                        Step.Queue
                    } else Step.Inputs,
                    log = listOf(), failure = null, retry = null, blocked = true, retainedPatchHash = null,
                    choices = mapOf(), profileErrors = mapOf(), projectFiles = null,
                    subagents = listOf(),
                    before = mapOf(), writeEngine = null, deliveryUnknown = unknown, deliveryMessage = null,
                    requestReceipt = null, projectSettings = ProjectSettings(),
                    projectSettingsOpen = false, projectSettingsSaving = false, projectSettingsError = null,
                    preparation = null, generationRetry = null)
            }
            if (input.project == ":unbound:") {
                mutable.update { it.copy(blocked = false) }
                preparation.restore(input)
                return
            }
            val directory = project(input).path
            if (pending != null && pending.snapshot == latest?.id && state.value.waiting != null) {
                runGuard.seriesPath(checkNotNull(latest), directory, recreate = false)
                val row = checkNotNull(state.value.waiting)
                reviews.reopen(pending, row)
                return
            }
            recovery.restoreSelection(input, directory, pending, showHistory)
            if (!state.value.blocked) preparation.restore(input)
        }

        suspend fun save(
            value: Experiment,
            receipt: Pair<ExecutionSnapshot, ExecutionResult>? = null,
            replaceDrafts: Boolean = false,
            resumeSnapshotId: String? = null,
            criteriaConfirmed: Boolean = false,
            refinement: ExecutionResult? = null,
            generated: Boolean = false,
        ) = writes.withLock {
            val previous = current
            check(previous.id == value.id)
            val change = !previous.rubric.sameCriteria(value.rubric)
            if (change && !criteriaConfirmed && state.value.executionCount > 0) {
                mutable.update { it.copy(pendingCriteria = value) }
                return@withLock
            }
            val updated = value.copy(
                versionHistory = value.versionHistory.filterKeys { id -> value.hypotheses.any { it.id == id } },
                revision = previous.revision + 1,
                breakpoints = previous.breakpoints,
                resumeSnapshotId = resumeSnapshotId,
                drafts = if (replaceDrafts) value.drafts else previous.drafts,
                proposals = if (replaceDrafts) value.proposals else previous.proposals,
                generationInputs = value.generationInputsAfterEdit(previous),
            )
            val next = withContext(defaultDispatcher) { domain.validate(updated).getOrThrow() }
            withContext(NonCancellable) {
                if (refinement == null) dao.save(next, receipt, generated)
                else dao.saveRefinement(next, checkNotNull(resumeSnapshotId), refinement)
                if (change) {
                    assistant.clearReports(next.id)
                    mutable.update {
                        it.copy(run = null, earlierRuns = listOf(), comparedResult = null,
                            image = null, imageExecution = null, reportImages = null)
                    }
                }
                publishInput(next)
                if (generated || state.value.generationRetry != null &&
                    previous.preparationInputs() != next.preparationInputs()) {
                    mutable.update { it.copy(generationRetry = null) }
                }
            }
        }

        fun publishInput(next: Experiment) {
            remember(next)
            mutable.update { s ->
                s.copy(
                    current = if (s.current?.id == next.id) next else s.current,
                    experiments = s.experiments.map { if (it.id == next.id) next else it },
                )
            }
        }
    }

    private class DraftTurn(val experiment: String, val agent: AgentDataSource, val job: Job)

    private inner class Discussions {

        private val turns = ConcurrentHashMap<String, DraftTurn>()

        fun stop(experiment: String, id: String) {
            turns[id]?.takeIf { it.experiment == experiment }?.job?.cancel()
        }

        fun discard(experiment: String, id: String) {
            stop(experiment, id)
            mutable.update { it.copy(chats = it.chats - id) }
        }

        suspend fun answer(action: SkillAction.Answer) {
            val owner = state.value.chats.entries.firstOrNull { action.request in it.value.requests }
            val target = if (owner == null) agent else turns[owner.key]?.agent ?: return
            target.answer(action.request, action.option, action.values)
        }

        private fun update(id: String, block: (DraftChat) -> DraftChat) {
            mutable.update { state ->
                val chat = state.chats[id] ?: return@update state
                state.copy(chats = state.chats + (id to block(chat)))
            }
        }

        private fun session(id: String) = agentFactory(
            { list ->
                val receipt = list.singleOrNull()?.takeIf { it.acknowledged }
                update(id) {
                    if (receipt == null) it.copy(requests = list)
                    else it.copy(receipt = receipt.session to receipt.id)
                }
            },
            {},
            { event ->
                update(id) { chat ->
                    val rows = chat.events.filterNot { it.id == event.id }
                    chat.copy(events = (rows + event).takeLast(ActivityLimit))
                }
            },
            {},
        )

        suspend fun send(experiment: String, draft: Hypothesis, review: ExecutionResult? = null) = coroutineScope {
            val id = draft.id
            val task = lock.withLock {
                val stateAtSend = state.value
                if (current.id != experiment || turns.containsKey(id)) return@coroutineScope
                if (stateAtSend.seriesRunning) {
                    if (review != null || current.hypotheses.none { it.id == id }) return@coroutineScope
                } else if (!stateAtSend.idle || stateAtSend.blocked) return@coroutineScope
                val input = current
                val (instruction, context) = stateAtSend.discussionRequest(draft, review)
                val sent = draft.asDraftIn(input).copy(draft = instruction)
                val pending = input.proposals[id]
                cards.beginDiscussion(experiment, sent)
                val client = session(id)
                val job = launch(defaultDispatcher, start = CoroutineStart.LAZY) {
                    respond(client, input, sent, context, pending)
                }
                turns[id] = DraftTurn(experiment, client, job)
                mutable.update { state ->
                    state.copy(
                        step = if (state.seriesRunning) state.step else Step.Hypotheses,
                        reviewEditor = if (review != null) sent else state.reviewEditor,
                        chats = state.chats + (id to DraftChat(experiment, instruction)),
                    )
                }
                job
            }
            val lifetime = scope.coroutineContext.job.invokeOnCompletion { task.cancel() }
            try {
                task.start()
                task.join()
            } finally {
                lifetime.dispose()
                withContext(NonCancellable) {
                    task.join()
                    lock.withLock {
                        turns.remove(id)
                        update(id) { chat ->
                            val error = if (task.isCancelled) "Ответ остановлен. Можно отправить сообщение снова."
                            else chat.error
                            chat.copy(running = false, requests = listOf(), events = listOf(), error = error)
                        }
                    }
                }
            }
        }

        private suspend fun respond(
            client: AgentDataSource,
            input: Experiment,
            sent: Hypothesis,
            context: String,
            pending: Hypothesis?,
        ) {
            runCatching {
                val base = pending?.copy(
                    conversation = sent.conversation,
                    draft = sent.draft,
                    attachments = sent.attachments,
                    images = sent.images,
                    fileAttachments = sent.fileAttachments,
                ) ?: sent
                val proposal = propose(client, input, base, context, sent.draft.orEmpty())
                currentCoroutineContext().ensureActive()
                val events = state.value.chats[sent.id]?.events.orEmpty()
                    .filter { it.kind != "connection" && it.kind != "message" }
                val conversation = if (proposal.conversation.isEmpty()) {
                    proposal.conversation
                } else {
                    proposal.conversation.dropLast(1) +
                        proposal.conversation.last().copy(activity = events)
                }
                acceptAnswer(input, sent, proposal.copy(conversation = conversation))
            }.rethrowCancellation().onFailure { cause ->
                if (cause !is Exception) throw cause
                val failure = failureOf(ExecutionResult.Failure.Stage.Generation, cause)
                update(sent.id) { it.copy(error = failure.message) }
            }
        }

        private suspend fun acceptAnswer(input: Experiment, sent: Hypothesis, proposal: Hypothesis) {
            val conversation = proposal.conversation
            lock.withLock {
                val latest = state.value.experiments.firstOrNull { it.id == input.id } ?: return@withLock
                val draft = latest.drafts[sent.id] ?: return@withLock
                if (state.value.chats[sent.id] == null) return@withLock
                check(draft.copy(throughRepeatLimit = sent.throughRepeatLimit) == sent &&
                    input.prompt == latest.prompt && input.expected == latest.expected
                ) { "Условия изменились. Проверьте черновик и отправьте сообщение заново." }
                val updatedDraft = draft.copy(draft = null, conversation = conversation)
                val staged = proposal.copy(
                    throughRepeatLimit = draft.throughRepeatLimit,
                    images = draft.images,
                    attachments = draft.attachments,
                    fileAttachments = draft.fileAttachments,
                    conversation = conversation,
                )
                val previous = latest.proposals[sent.id]
                val baseContent = previous ?: draft
                val changed = staged.name != baseContent.name || staged.prompt != baseContent.prompt ||
                    staged.description != baseContent.description || staged.files != baseContent.files
                when {
                    changed -> cards.stageProposal(input.id, updatedDraft, staged)
                    previous != null -> cards.stageProposal(
                        input.id, updatedDraft, previous.copy(conversation = conversation),
                    )
                    else -> cards.finishConversation(input.id, updatedDraft)
                }
            }        }

        private suspend fun propose(
            client: AgentDataSource,
            input: Experiment,
            base: Hypothesis,
            context: String,
            instruction: String,
        ): Hypothesis {
            val author = HypothesisInteractor(client, workspace, domain)
            suspend fun ask(directory: String?): Hypothesis =
                author.discuss(input, base.copy(draft = context), directory, instruction).getOrThrow()

            if (input.project == ":unbound:") return ask(null)
            val path = drafts.project(input).path
            // A concurrent trial may have installed another variant. Discuss only its saved baseline.
            return if (state.value.seriesRunning) {
                workspace.isolated(path, copyProject = true, forDraft = true) { ask(it) }
            } else ask(path)
        }
    }

    private fun initialStage(action: SkillAction?): Stage = when (action) {
        is SkillAction.Generate, SkillAction.Regenerate -> Stage.Generation
        is SkillAction.GenerateCriteria -> Stage.Criteria
        SkillAction.ConfirmPreparation -> Stage.Preparation
        SkillAction.ResumeEvaluation, is SkillAction.Reassess, is SkillAction.CompleteAssessment -> Stage.Assessment
        else -> Stage.Execution
    }

    private suspend fun runWork(
        label: String,
        retry: SkillAction? = null,
        fromAssistant: Boolean = false,
        operation: suspend () -> Unit,
    ) = coroutineScope {
        val task = lock.withLock {
            if (state.value.assistant.running && !fromAssistant) return@coroutineScope
            if (!state.value.idle) return@coroutineScope
            mutable.update {
                val stage = initialStage(retry)
                it.copy(busy = label, runningStage = stage, log = listOf(label), failure = null, retry = null,
                    subagents = listOf(), activity = listOf(), liveArtifacts = null)
            }
            launch(defaultDispatcher, start = CoroutineStart.LAZY) {
                observeFailure(stageFor(retry), operation)
                if (retry != null) mutable.update {
                    if (it.failure == null || retry == SkillAction.ConfirmPreparation && it.preparation == null) it
                    else it.copy(retry = it.retryAfter(retry))
                }
            }.also { work = it }
        }
        val lifetime = scope.coroutineContext.job.invokeOnCompletion { task.cancel() }
        try {
            task.start()
            task.join()
        } finally {
            lifetime.dispose()
            try {
                withContext(NonCancellable) {
                    task.join()
                    observeFailure(ExecutionResult.Failure.Stage.Operation) {
                        execution.checkDelivery(showStatus = false)
                    }
                }
            } finally {
                work = null
                mutable.update {
                    it.copy(busy = null, requests = listOf(), runningStage = null, liveArtifacts = null,
                        step = if (it.reviewingDrafts) Step.Hypotheses else it.step,
                        pinnedStep = null,
                        seriesRunning = false, seriesStarting = false, reviewingDrafts = false,
                        seriesPreparation = null,
                        activeEnvironment = null, activeVariant = null, activeRepeat = 0, phase = null,
                        refinementPrompt = null, automaticEdit = null)
                }
            }
        }
    }

    private inner class ProjectSettingsEditor {

        suspend fun handle(action: SkillAction): Boolean {
            when (action) {
                SkillAction.OpenProjectSettings -> open()
                SkillAction.CloseProjectSettings -> close()
                is SkillAction.AddProjectExclusion -> add(action)
                is SkillAction.RemoveProjectExclusion -> remove(action)
                SkillAction.SaveProjectSettings -> save()
                else -> return false
            }
            return true
        }

        suspend fun open() = lock.withLock {
            val before = state.value
            if (!before.idle) return@withLock
            val input = current
            if (input.project == ":unbound:") return@withLock
            val path = drafts.project(input).path
            val loaded = runCatching {
                withContext(defaultDispatcher) { settingsSource.settings(path) }
            }.rethrowCancellation()
            loaded.exceptionOrNull()?.let { if (it !is Exception) throw it }
            val error = loaded.exceptionOrNull()?.let(::settingsError)
            mutable.update {
                it.copy(projectSettings = loaded.getOrNull() ?: ProjectSettings(), projectSettingsOpen = true,
                    projectSettingsSaving = false, projectSettingsError = error)
            }
        }

        suspend fun close() = lock.withLock {
            if (!state.value.projectSettingsOpen || state.value.projectSettingsSaving) return@withLock
            mutable.update { it.copy(projectSettingsOpen = false, projectSettingsError = null) }
        }

        suspend fun add(action: SkillAction.AddProjectExclusion) = lock.withLock {
            val before = state.value
            if (!before.projectSettingsOpen || before.projectSettingsSaving) return@withLock
            val project = before.projects.firstOrNull { it.id == current.project } ?: return@withLock
            runCatching {
                val relative = withContext(defaultDispatcher) { exclusionPath(project.path, action.path) }
                val next = before.projectSettings.exclusions.filterNot { it.path == relative } +
                    SnapshotExclusion(relative, action.scope)
                mutable.update {
                    it.copy(projectSettings = ProjectSettings(next.sortedBy { entry -> entry.path }),
                        projectSettingsError = null)
                }
            }.rethrowCancellation().onFailure { cause ->
                mutable.update {
                    it.copy(projectSettingsError = cause.message ?: "Не удалось добавить папку.")
                }
            }
        }

        suspend fun remove(action: SkillAction.RemoveProjectExclusion) = lock.withLock {
            val before = state.value
            if (!before.projectSettingsOpen || before.projectSettingsSaving) return@withLock
            val next = before.projectSettings.exclusions.filterNot { it.path == action.path }
            mutable.update { it.copy(projectSettings = ProjectSettings(next), projectSettingsError = null) }
        }

        suspend fun save() = lock.withLock {
            val before = state.value
            if (!before.projectSettingsOpen || before.projectSettingsSaving) return@withLock
            val input = current
            val path = drafts.project(input).path
            mutable.update { it.copy(projectSettingsSaving = true, projectSettingsError = null) }
            runCatching {
                withContext(defaultDispatcher) { settingsSource.saveSettings(path, before.projectSettings) }
            }.rethrowCancellation().onSuccess {
                mutable.update { state ->
                    state.copy(projectSettingsOpen = false, projectSettingsSaving = false)
                }
            }.onFailure { cause ->
                mutable.update {
                    it.copy(projectSettingsSaving = false,
                        projectSettingsError = cause.message ?: "Не удалось сохранить настройки.")
                }
            }
        }
    }

    private inner class PreparationEditor {

        suspend fun handle(action: SkillAction): Boolean {
            when (action) {
                is SkillAction.TogglePreparationPath -> toggle(action.path)
                SkillAction.ConfirmPreparation -> confirm()
                SkillAction.CancelPreparation -> cancel()
                else -> return false
            }
            return true
        }

        private suspend fun toggle(path: String) = lock.withLock {
            mutable.update { state ->
                val pending = state.preparation ?: return@update state
                if (path !in pending.candidates) return@update state
                val selected = if (path in pending.selected) pending.selected - path else pending.selected + path
                state.copy(preparation = pending.copy(selected = selected))
            }
        }

        private var answer: CompletableDeferred<Set<String>?>? = null

        suspend fun stamp(input: Experiment, path: String?, replace: Boolean): GenerationPreparation {
            val exclusions = if (path == null) listOf() else {
                settingsSource.settings(path, repairPrivateIgnore = false).exclusions
                    .map { "${it.scope}:${it.path}" }.sorted()
            }
            return GenerationPreparation(replace, path, exclusions, input.preparationInputs())
        }

        suspend fun restore(input: Experiment): GenerationPreparation? {
            val saved = dao.generation(input.id) ?: return null
            val path = if (input.project == ":unbound:") null else drafts.project(input).path
            val valid = saved == stamp(input, path, saved.replace)
            if (!valid) dao.saveGeneration(input, null)
            val action = if (saved.replace) SkillAction.Regenerate else SkillAction.Generate()
            mutable.update { it.copy(generationRetry = action.takeIf { valid }) }
            return saved.takeIf { valid }
        }

        suspend fun rememberBatch(input: Experiment, replace: Boolean) {
            val path = if (input.project == ":unbound:") null else drafts.project(input).path
            val saved = stamp(input, path, replace)
            val action = if (replace) SkillAction.Regenerate else SkillAction.Generate()
            withContext(NonCancellable) {
                dao.saveGeneration(input, saved)
                mutable.update { it.copy(generationRetry = action) }
            }
        }

        suspend fun forAssistant(
            client: AgentDataSource,
            input: Experiment,
            path: String?,
            replace: Boolean,
            saved: GenerationPreparation?,
        ): GenerationPreparation {
            if (saved != null && saved == stamp(input, path, replace)) return saved
            if (path != null) confirmAssistantPaths(client, input, path)
            return stamp(input, path, replace)
        }

        private suspend fun confirmAssistantPaths(client: AgentDataSource, input: Experiment, path: String) {
            val candidates = ExperimentPreparationInteractor(client, settingsSource, workspace)
                .propose(input, path).getOrThrow()
            if (candidates.isEmpty()) return
            val pending = SkillState.Preparation(input.id, candidates, candidates.toSet(), Next.Assistant)
            val response = CompletableDeferred<Set<String>?>()
            lock.withLock {
                check(current.id == input.id && state.value.preparation == null)
                answer = response
                mutable.update { it.copy(preparation = pending) }
            }
            try {
                val selected = checkNotNull(response.await()) { "Подготовка отменена." }
                check(current.id == input.id && drafts.project(current).path == path)
                if (selected.isNotEmpty()) settingsSource.extendExclusions(path, candidates.filter { it in selected })
            } finally {
                withContext(NonCancellable) {
                    lock.withLock {
                        answer = null
                        mutable.update { it.copy(preparation = null) }
                    }
                }
            }
        }

        private suspend fun cancel() = lock.withLock {
            answer?.complete(null)
            if (state.value.preparation != null) mutable.update { it.copy(preparation = null) }
        }

        private suspend fun confirm() {
            val pending = state.value.preparation ?: return
            if (pending.next == Next.Assistant) {
                lock.withLock { answer?.complete(pending.selected) }
            } else if (state.value.idle) {
                check(pending.experiment == current.id) { "Эксперимент изменился. Запустите подготовку заново." }
                runWork("Подготовка эксперимента", retry = SkillAction.ConfirmPreparation) {
                    execution.confirmPreparation(pending)
                }
            }
        }
    }

    private inner class Profiles {

        suspend fun handle(action: SkillAction): Boolean {
            when (action) {
                SkillAction.OpenSettings -> open()
                SkillAction.CancelSettings -> cancel()
                SkillAction.SaveSettings -> save()
                is SkillAction.Configure -> preview(action)
                else -> return false
            }
            return true
        }

        private var saved = mapOf<Stage, SkillState.Choices>()
        private val pending = mutableMapOf<Stage, Job>()
        private val edited = mutableSetOf<Stage>()

        suspend fun open() = coroutineScope {
            val working = lock.withLock {
                val current = state.value
                saved = current.choices
                edited.clear()
                when {
                    current.busy != null -> {
                        mutable.update {
                            it.copy(
                                settingsOpen = true, settingsReadOnly = true, profileErrors = mapOf(),
                                profileSaveError = null,
                            )
                        }
                        true
                    }
                    !current.idle -> return@coroutineScope
                    else -> {
                        mutable.update {
                            it.copy(
                                settingsOpen = true, settingsReadOnly = false, choices = mapOf(),
                                profileErrors = mapOf(), profileSaveError = null,
                            )
                        }
                        false
                    }
                }
            }
            if (working) return@coroutineScope
            Stage.entries.forEach { stage -> launch { preview(SkillAction.Configure(stage), opening = true) } }
        }

        suspend fun cancel() = lock.withLock {
            if (!state.value.settingsOpen) return@withLock
            pending.values.forEach { it.cancel() }
            pending.clear()
            mutable.update {
                it.copy(settingsOpen = false, settingsReadOnly = false, choices = saved, profileErrors = mapOf(),
                    loadingProfiles = setOf(), profileSaveError = null)
            }
        }

        suspend fun preview(action: SkillAction.Configure, opening: Boolean = false) = coroutineScope {
            val stage = action.stage
            val job = coroutineContext.job
            val request = lock.withLock {
                val state = state.value
                if (state.busy != null || stage in pending) return@coroutineScope
                if (!state.settingsOpen && (opening || action.selection != null)) return@coroutineScope
                if (action.selection != null) edited.add(stage)
                pending[stage] = job
                mutable.update {
                    it.copy(loadingProfiles = it.loadingProfiles + stage, profileErrors = it.profileErrors - stage,
                        profileSaveError = null)
                }
                action.selection ?: state.choices[stage]?.profile ?: stage.profile(current)
            }
            var loaded: SkillState.Choices? = null
            var message = "Загрузка настроек прервана."
            try {
                runCatching { discover(request, stage) }.rethrowCancellation()
                    .onSuccess { loaded = it }
                    .onFailure {
                        if (it !is Exception) throw it
                        message = it.message?.takeIf(String::isNotBlank) ?: "Не удалось получить настройки агента."
                    }
            } finally {
                withContext(NonCancellable) {
                    lock.withLock {
                        if (pending[stage] == job) {
                            pending.remove(stage)
                            val result = loaded
                            mutable.update {
                                val next = it.copy(loadingProfiles = it.loadingProfiles - stage)
                                if (result == null) next.failed(stage, request, message) else next.loaded(stage, result)
                            }
                        }
                    }
                }
            }
        }

        suspend fun save() = lock.withLock {
            val before = state.value
            if (!before.canSaveProfiles) return@withLock
            val choices = before.choices
            val execution = choices.getValue(Stage.Execution)
            val chat = choices.getValue(Stage.Assistant).profile
            // Discovery resolves defaults for all roles. A chat-only edit must not pin these defaults or
            // invalidate an existing report, a resumable queue or a pending trial.
            val next = if (edited.singleOrNull() == Stage.Assistant) current.withAssistantProfile(chat)
            else if (edited.singleOrNull() == Stage.Generation && (before.generationRetry != null ||
                assistant.hasPendingGeneration)
            ) {
                current.copy(generation = choices.getValue(Stage.Generation).profile)
            } else current.withExecution(execution.profile)
                .withAssessment(choices.getValue(Stage.Assessment).profile)
                .withCriteriaProfile(choices.getValue(Stage.Criteria).profile)
                .withPreparation(choices.getValue(Stage.Preparation).profile)
                .copy(generation = choices.getValue(Stage.Generation).profile, assistant = chat)
            mutable.update { it.copy(savingProfiles = true, profileSaveError = null) }
            try {
                runCatching {
                    if (next != current && next.sameInputs(current)) {
                        withContext(NonCancellable) {
                            dao.saveAssistantProfile(current, chat)
                            drafts.publishInput(next)
                        }
                    } else if (next != current) drafts.save(next)
                }.rethrowCancellation()
                    .onSuccess {
                        mutable.update { state ->
                            state.copy(settingsOpen = false, settingsReadOnly = false)
                                .loaded(Stage.Execution, execution)
                        }
                    }.onFailure { cause ->
                        if (cause !is Exception) throw cause
                        val message = failureOf(ExecutionResult.Failure.Stage.Settings, cause).message
                        mutable.update { it.copy(profileSaveError = message) }
                    }
            } finally {
                mutable.update { it.copy(savingProfiles = false) }
            }
        }

        suspend fun prepare(stage: Stage) {
            val input = current
            val requested = stage.profile(input)
            val result = discover(requested, stage)
            val profile = result.profile
            check(profile.options.keys.containsAll(requested.options.keys)) {
                "Агент больше не предлагает сохранённую настройку. Проверьте и сохраните параметры агентов."
            }
            check(result.isReady) { "${stage.label} · ${result.warning ?: "Укажите доступ в параметрах агентов."}" }
            check(current.sameInputs(input)) { "Эксперимент изменён. Выберите настройки ещё раз." }
            val next = when (stage) {
                Stage.Generation -> input.copy(generation = profile)
                Stage.Assistant -> input.withAssistantProfile(profile)
                Stage.Criteria -> input.withCriteriaProfile(profile)
                Stage.Preparation -> input.withPreparation(profile)
                Stage.Execution -> input.withExecution(profile)
                Stage.Assessment -> input.withAssessment(profile)
            }
            if (stage.profile(input) != profile) drafts.save(next)
            mutable.update { it.loaded(stage, result) }
        }

        private suspend fun discover(
            requested: EngineProfile,
            stage: Stage,
        ): SkillState.Choices = withContext(defaultDispatcher) {
            val input = current
            val bound = input.project != ":unbound:"
            if (stage == Stage.Assistant) {
                val root = if (bound) drafts.project(input).path else null
                return@withContext workspace.dialog(root) { path ->
                    agent.discover(input.withExecution(requested), path).assistantChoices(requested)
                }
            }
            check(bound || !requested.requiresGuard) { "Для изменения файлов выберите папку проекта." }
            val folder = if (bound) drafts.project(input).path else workspace.temporary()
            try {
                agent.discover(input.withExecution(requested), folder).choices(requested, bound)
            } finally {
                if (!bound) withContext(NonCancellable) { workspace.clean(folder) }
            }
        }
    }

    private inner class Generation {

        suspend fun handle(action: SkillAction): Boolean {
            when (action) {
                is SkillAction.Generate -> if (action.draft == null) {
                    runWork("Создание гипотез", action) {
                        mutable.update { it.copy(step = Step.Hypotheses) }
                        execution.prepare(Next.Generate)
                    }
                } else discussions.send(current.id, action.draft)
                SkillAction.Regenerate -> runWork("Создание гипотез", action) {
                    mutable.update { it.copy(step = Step.Hypotheses) }
                    execution.prepare(Next.Regenerate)
                }
                is SkillAction.SendDraft -> discussions.send(action.experiment, action.value)
                is SkillAction.StopDraft -> discussions.stop(action.experiment, action.hypothesis)
                is SkillAction.RefineResult -> refineResult(action)
                is SkillAction.GenerateCriteria -> runWork("Составление критериев", action) {
                    mutable.update { it.copy(step = Step.Criteria) }
                    generateCriteria(action)
                }
                else -> return false
            }
            return true
        }

        private suspend fun refineResult(action: SkillAction.RefineResult) {
            val run = state.value.history.single { series -> series.results.any { it.id == action.execution } }
            val result = run.results.single { it.id == action.execution && it.restored }
            val variant = checkNotNull(run.variantFor(result))
            val draft = current.drafts[variant.id]
            check(run.inputs.id == current.id && current.hypotheses.any { it.id == variant.id })
            if (action.automatic) {
                check(draft == null) { "Сохраните или удалите текущий черновик перед доработкой." }
                discussions.send(current.id, variant, result)
            } else lock.withLock {
                if (current.id == run.inputs.id && state.value.idle) {
                    mutable.update { it.copy(step = Step.Hypotheses, reviewEditor = draft ?: variant) }
                }
            }
        }

        suspend fun generatePrepared(replace: Boolean) {
            mutable.update { it.copy(runningStage = Stage.Generation, busy = "Создание гипотез") }
            check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
            val input = current
            val source = if (replace) input.copy(hypotheses = listOf()) else input
            val next = withContext(defaultDispatcher) {
                val path = if (input.project == ":unbound:") null else drafts.project(input).path
                val generated = hypotheses.generate(source, null, path).getOrThrow()
                input.withGeneratedHypotheses(generated)
            }
            lock.withLock {
                check(current.sameInputs(input)) { "Эксперимент изменён во время генерации. Текущие правки сохранены." }
                if (replace) {
                    (input.hypotheses.map { it.id } + input.drafts.keys).toSet()
                        .forEach { discussions.discard(input.id, it) }
                }
                val keptDrafts = if (replace) mapOf() else current.drafts.filterValues { !current.isSeedDraft(it) }
                drafts.save(
                    next.copy(
                        drafts = keptDrafts,
                        proposals = if (replace) mapOf() else current.proposals.filterKeys { it in keptDrafts },
                    ),
                    replaceDrafts = true,
                    generated = true,
                )
                mutable.update { it.copy(step = it.autoStep(Step.Hypotheses), reviewEditor = null) }
            }
        }

        suspend fun generateCriteria(action: SkillAction.GenerateCriteria) {
            if (action.append && current.remainingCriteria == 0) return
            check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
            profiles.prepare(Stage.Criteria)
            val input = current
            val path = if (input.project == ":unbound:") null else drafts.project(input).path
            val next = withContext(defaultDispatcher) {
                val folder = path ?: workspace.temporary()
                try {
                    val generated = criteria.generate(input, folder, action.append).getOrThrow()
                    rubric.applyGenerated(input, generated.criteria, action.append).getOrThrow()
                        .copy(taskChecks = listOf())
                } finally {
                    if (path == null) withContext(NonCancellable) { workspace.clean(folder) }
                    if (path != null && input.criteriaProfile.requiresGuard) {
                        withContext(NonCancellable) { execution.afterGeneration(path) }
                    }
                }
            }
            lock.withLock {
                check(current.sameInputs(input)) { "Эксперимент изменён во время генерации. Текущие правки сохранены." }
                drafts.save(next)
            }
        }
    }

    private inner class Reviews {

        suspend fun handle(action: SkillAction): Boolean {
            when (action) {
                is SkillAction.Breakpoint -> breakpoints(action)
                is SkillAction.Review -> runWork("Ручная проверка") {
                    if (action.decision == Decision.Restart) {
                        val row = checkNotNull(state.value.editingResult)
                        check(row.id == action.execution && state.value.canRestartRevision) {
                            "Сначала измените промпт или файлы гипотезы."
                        }
                        restart(row)
                    } else {
                        review(action)
                    }
                }
                is SkillAction.Commit -> {
                    val editing = state.value.editingResult
                    val matching = editing?.environment == action.value.id && current.id == action.experiment
                    if (matching) {
                        val revision = current.revision
                        editState(action)
                        val saved = current.id == action.experiment && current.revision > revision
                        if (saved && state.value.canRestartRevision) {
                            runWork("Повтор исправленной гипотезы") { restart(checkNotNull(editing)) }
                        }
                    } else editState(action)
                }
                else -> return false
            }
            return true
        }

        private suspend fun breakpoints(action: SkillAction.Breakpoint) = writes.withLock {
            val input = current
            if (input.id != action.experiment) return@withLock
            val plan = state.value.queuePlan ?: input
            val ids = plan.executionVariants.map { it?.id ?: "baseline" }
            val points = input.breakpoints.toMutableMap()
            val positions = action.position?.let { setOf(it) } ?: (1..plan.repeats).toSet()
            check(positions.all { it in 1..plan.repeats })
            for (id in ids) {
                if (action.environment != null && id != action.environment) continue
                val before = points[id].orEmpty()
                val after = if (action.enabled) before + positions else before - positions
                if (after.isEmpty()) points.remove(id) else points[id] = after
            }
            if (points == input.breakpoints) return@withLock
            val next = input.copy(breakpoints = points)
            withContext(NonCancellable) {
                dao.saveDrafts(next)
                drafts.publishInput(next)
            }
        }

        suspend fun reopen(guard: ExperimentDataSource.Guard, row: ExecutionResult) {
            val inspection = runCatching { workspace.inspect(guard.journal, row.id) }.rethrowCancellation()
            mutable.update {
                it.copy(
                    manualChanges = inspection.getOrNull(),
                    reviewConflict = inspection.exceptionOrNull()?.message,
                )
            }
        }

        private suspend fun confirmReview(action: SkillAction.Review, folder: String): String? {
            if (action.decision == Decision.Keep) return ""
            if (action.decision == Decision.Retry) workspace.retryReview(folder, action.execution)
            val changes = workspace.inspect(folder, action.execution)
            val inspecting = action.decision in setOf(Decision.Retry, Decision.Inspect)
            return if (inspecting || changes != action.confirmed.orEmpty()) {
                mutable.update { it.copy(manualChanges = changes, reviewConflict = null) }
                null
            } else {
                withContext(NonCancellable) { workspace.withdraw(folder, action.execution, changes) }
                changes.filterKeys { it in action.selected }.values.joinToString("\n")
            }
        }

        private suspend fun assess(
            snapshot: ExecutionSnapshot,
            row: ExecutionResult,
            folder: String,
            feedback: String,
        ): ExecutionResult {
            val variant = snapshot.variantFor(row)
            mutable.update {
                it.copy(activeEnvironment = row.environment, activeRepeat = row.number, phase = Phase.Evaluate,
                    activeVariant = variant, seriesRunning = true, activity = row.activity, log = row.log)
            }
            val trial = workspace.replay(folder, row.id, variant?.files.orEmpty())
            check(trial.capture() == row.artifacts) { "Не удалось восстановить результат исполнителя." }
            return try {
                withContext(defaultDispatcher) {
                    runner.resume(snapshot, trial, row, row.number, feedback = feedback).getOrThrow()
                }
            } finally {
                withContext(NonCancellable) { execution.refresh() }
            }
        }

        private fun Decision.reviewState(): ExecutionResult.Review = when (this) {
            Decision.Keep -> ExecutionResult.Review.Kept
            Decision.Edit -> ExecutionResult.Review.Editing
            else -> ExecutionResult.Review.Skipped
        }
        /** Release the checkout only after the review decision and saved result agree. */
        private suspend fun review(action: SkillAction.Review) {
            val snapshot = checkNotNull(state.value.run)
            val row = checkNotNull(state.value.waiting)
            check(row.id == action.execution && !row.restored)
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path))
            check(guard.operation == "run" && guard.snapshot == snapshot.id)
            runGuard.seriesPath(snapshot, path, recreate = false)
            val decision = action.decision
            val edit = decision == Decision.Edit
            val variant = snapshot.variantFor(row)
            if (edit) {
                checkNotNull(variant)
                check(variant.id !in current.drafts) { "Сначала завершите работу с открытым черновиком." }
            }
            var released = false
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard && dao.currentRun(current.id) == snapshot)
                agent.verifyRecovery(snapshot.id)
                val feedback = confirmReview(action, guard.journal) ?: return@exclusive
                val recorded = if (decision == Decision.Evaluate) {
                    assess(snapshot, row, guard.journal, feedback)
                } else {
                    row.copy(review = decision.reviewState(), assessmentReady = false, feedback = feedback)
                }
                withContext(NonCancellable) {
                    agent.verifyRelease(snapshot.id)
                    if (decision != Decision.Evaluate) dao.record(recorded)
                    dao.verified(row.id)
                    dao.release(snapshot.id)
                    released = true
                    execution.refresh()
                    mutable.update {
                        it.copy(blocked = false, manualChanges = null, reviewConflict = null,
                            step = if (edit) Step.Hypotheses else Step.Queue,
                            reviewEditor = variant.takeIf { edit }, comparedResult = null)
                    }
                }
            }
            if (!released) return
            withContext(NonCancellable) { workspace.clean(guard.journal) }
            if (!edit) {
                if (decision == Decision.Keep || state.value.run?.nextCheckpoint() == null) {
                    runGuard.finishWorktree(snapshot.worktree)
                }
                if (decision == Decision.Keep) mutable.update { it.copy(step = Step.Comparison) }
                else execution.advanceQueue()
            }
        }

        private suspend fun restart(row: ExecutionResult) {
            val old = checkNotNull(state.value.run)
            check(state.value.editingResult == row && old.canResumeWith(current)) {
                "Условия изменились. Начните новую серию."
            }
            check(dao.currentRun(current.id) == old)
            val path = runGuard.seriesPath(old, recreate = false)
            check(workspace.executionFingerprint(path, old.fingerprint) == old.fingerprint)
            val next = old.restartFrom(current, row)
            execution.runQueue(next, path, resume = false)
        }

    }

    private inner class ProjectRecovery {

        suspend fun restoreSelection(
            input: Experiment,
            directory: String,
            pending: ExperimentDataSource.Guard?,
            showHistory: Boolean,
        ) {
            val recovery = if (state.value.busy == null && pending != null) {
                runCatching { recoverWorkspace(directory) }.rethrowCancellation()
            } else {
                null
            }
            val recoveryFailure = recovery?.exceptionOrNull()
            val guard = dao.guardFor(directory)
            val restored = state.value.run
            val guarded = guard != null && restored != null && guard.snapshot == restored.id
            val retained = if (guarded) retainedPatch(guard, restored, directory) else null
            val resumable = guarded &&
                restored.canResumeGuardedEvaluation(input, blocked = true, retainedPatchHash = retained)
            val failure = recoveryFailure?.takeUnless { resumable }?.let { cause ->
                failureOf(ExecutionResult.Failure.Stage.Restore, cause)
            }
            mutable.update {
                val recovered = it.copy(
                    blocked = guard != null, retainedPatchHash = retained, failure = failure,
                    retry = if (recoveryFailure != null && !resumable) SkillAction.Check else null,
                )
                if (!showHistory && recovered.continuation != null) recovered.copy(step = Step.Queue) else recovered
            }
        }

        private suspend fun requireNoReview(guard: ExperimentDataSource.Guard) {
            val owner = dao.snapshot(guard.snapshot) ?: return
            check(owner.results.lastOrNull()?.review != ExecutionResult.Review.Waiting) {
                "Завершите ручную проверку в эксперименте ${owner.inputs.name}."
            }
        }

        suspend fun restoreProject() = projectLock("Восстановление папки", SkillAction.RestoreProject) {
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path)) { "Блокировка уже снята." }
            val snapshot = checkNotNull(dao.snapshot(guard.snapshot)) {
                "Снимок прерванного запуска недоступен."
            }
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                requireNoReview(guard)
                agent.verifyRecovery(snapshot.id)
                val root = if (guard.operation == "run") runGuard.seriesPath(snapshot, path, recreate = false) else path
                workspace.forceRecover(guard.journal, root, snapshot.fingerprint)
                confirmSavedResult(snapshot)
                dao.release(snapshot.id)
                execution.refresh()
            }
            mutable.update { it.copy(blocked = false) }
            workspace.clean(guard.journal)
        }

        suspend fun releaseProjectLock() = projectLock("Снятие блокировки", SkillAction.ReleaseProjectLock) {
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path)) { "Блокировка уже снята." }
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                requireNoReview(guard)
                agent.verifyRecovery(guard.snapshot)
                dao.release(guard.snapshot)
                execution.refresh()
            }
            mutable.update { it.copy(blocked = false) }
            workspace.clean(guard.journal)
        }

        /** A crash can leave the last edit receipts on disk before the execution row received a diff. */
        private suspend fun retainedPatch(
            guard: ExperimentDataSource.Guard,
            snapshot: ExecutionSnapshot,
            path: String,
        ): String? {
            val pending = snapshot.results.singleOrNull { !it.restored } ?: return null
            val started = pending.failure == null || pending.failure.stage == ExecutionResult.Failure.Stage.Execute
            val inspect = guard.operation == "run" && started && !pending.assessmentReady
            return if (!inspect || pending.hasSavedChanges) null else runCatching {
                val files = snapshot.variantFor(pending)?.files.orEmpty()
                var hash: String? = null
                workspace.exclusive(guard.journal, path, "", null) {
                    check(dao.guardFor(path) == guard)
                    val root = runGuard.seriesPath(snapshot, path, recreate = false)
                    hash = workspace.resume(guard.journal, root, files).captureRecorded().sha256
                }
                hash
            }.rethrowCancellation().getOrNull()
        }

        suspend fun resumeEvaluation() = projectLock("Продолжение оценки", SkillAction.ResumeEvaluation) {
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path)) { "Блокировка уже снята." }
            val snapshot = checkNotNull(dao.snapshot(guard.snapshot)) {
                "Снимок прерванного запуска недоступен."
            }
            check(guard.operation == "run" && state.value.run == snapshot && state.value.canResumeGuardedEvaluation) {
                "Нет остановленного исполнения для оценки."
            }
            val pending = snapshot.results.single { !it.restored }
            val files = snapshot.variantFor(pending)?.files.orEmpty()
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                agent.verifyRecovery(snapshot.id)
                val root = runGuard.seriesPath(snapshot, path, recreate = false)
                val trial = workspace.resume(guard.journal, root, files)
                val result = withContext(defaultDispatcher) {
                    runner.resume(snapshot, trial, pending, pending.number, state.value.retainedPatchHash).getOrThrow()
                }
                val fromExecution = pending.failure?.stage == ExecutionResult.Failure.Stage.Execute
                if (state.value.retainedPatchHash == null && !fromExecution) {
                    trial.markRestore()
                }
                agent.verifyRelease(snapshot.id)
                workspace.recover(guard.journal, root, snapshot.fingerprint, applied = false)
                dao.verified(result.id)
                dao.release(snapshot.id)
                execution.refresh()
            }
            mutable.update {
                it.copy(blocked = false, retainedPatchHash = null, comparedResult = pending.id)
            }
            workspace.clean(guard.journal)
        }

        @Suppress("TooGenericExceptionCaught") // Any failure must keep the retry action available.
        private suspend fun projectLock(label: String, action: SkillAction, block: suspend () -> Unit) {
            check(state.value.idle && state.value.blocked) { "Нет активной блокировки папки." }
            mutable.update { it.copy(busy = label, failure = null, retry = null) }
            try {
                block()
            } catch (cause: Exception) {
                mutable.update { it.copy(retry = action) }
                throw cause
            } finally {
                mutable.update { it.copy(busy = null) }
            }
        }

        /** Keep a completed assessment when the process stopped between saving it and confirming restoration. */
        suspend fun confirmSavedResult(snapshot: ExecutionSnapshot, recovered: Boolean = true) {
            val unconfirmed = snapshot.results.singleOrNull { !it.restored } ?: return
            if (unconfirmed.failure == null && unconfirmed.gate != null) dao.verified(unconfirmed.id)
            else if (recovered && !unconfirmed.workspaceRestored) dao.confirmRecovery(snapshot.id, unconfirmed.id)
        }

        suspend fun recoverWorkspace(path: String) {
            val guard = dao.guardFor(path)
            if (guard == null) return
            val snapshot = checkNotNull(dao.snapshot(guard.snapshot)) {
                "Снимок прерванного запуска недоступен. Проверьте проект."
            }
            check(snapshot.results.lastOrNull()?.review != ExecutionResult.Review.Waiting) {
                "Завершите ручную проверку в эксперименте ${snapshot.inputs.name}."
            }
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                when (guard.operation) {
                    "run", "generate" -> agent.verifyRecovery(snapshot.id)
                }
                val root = if (guard.operation == "run") runGuard.seriesPath(snapshot, path, recreate = false) else path
                if (guard.operation == "run") {
                    // A disconnected in-place writer might have edited the checkout after the application stopped.
                    if (!snapshot.fingerprint.startsWith("view:")) {
                        check(workspace.fingerprint(root) == snapshot.fingerprint) {
                            "Запуск прерван. Проверьте изменения и выберите способ восстановления папки."
                        }
                    }
                }
                val applied = guard.operation == "version-applied" || guard.operation.startsWith("apply:") &&
                    guard.operation.removePrefix("apply:") in snapshot.applied
                if (guard.operation != "run" || snapshot.fingerprint.startsWith("view:")) {
                    workspace.recover(guard.journal, root, snapshot.fingerprint, applied)
                }
                if (guard.operation == "run") confirmSavedResult(snapshot)
                dao.release(snapshot.id)
                execution.refresh()
            }
            workspace.clean(guard.journal)
        }

        suspend fun checkWorkspace() {
            recoverWorkspace(drafts.project(current).path)
            mutable.update { it.copy(blocked = false) }
        }
    }

    private inner class RunGuard {

        suspend fun seriesPath(
            snapshot: ExecutionSnapshot,
            project: String? = null,
            recreate: Boolean = true,
        ): String {
            val directory = project ?: drafts.project(current).path
            val tree = snapshot.worktree ?: return directory
            return workspace.openWorktree(directory, tree, recreate).path
        }

        suspend fun finishWorktree(tree: ExecutionSnapshot.Worktree?) {
            if (tree == null) return
            withContext(NonCancellable) {
                if (dao.guardFor(tree.project) != null) return@withContext
                val removed = workspace.removeWorktree(tree)
                mutable.update {
                    it.copy(retainedWorktree = tree.path.takeUnless { removed })
                }
                if (!removed) log("Сохранена папка worktree · ${tree.path}")
            }
        }

        private suspend fun acquireGuard(
            snapshot: ExecutionSnapshot,
            path: String,
            folder: String,
            variant: String?,
            resume: Boolean,
        ) {
            when {
                variant != null -> dao.acquireApplication(path, snapshot, variant, folder)
                resume -> dao.reacquire(snapshot, path, folder)
                else -> dao.begin(snapshot, path, folder)
            }
        }

        private suspend fun awaitingReview(snapshot: ExecutionSnapshot): Boolean =
            dao.currentRun(snapshot.inputs.id)?.results?.lastOrNull()?.review == ExecutionResult.Review.Waiting

        private suspend fun restore(
            snapshot: ExecutionSnapshot,
            path: String,
            folder: String,
            variant: String?,
            assessmentOnly: Boolean,
        ) {
            if (variant == null) agent.verifyRelease(snapshot.id)
            val latest = checkNotNull(dao.currentRun(snapshot.inputs.id))
            check(latest.id == snapshot.id)
            val applied = variant != null && variant in latest.applied
            val refining = variant == null && state.value.runningStage == Stage.Generation
            if (!assessmentOnly) {
                workspace.recover(
                    folder, path, snapshot.fingerprint, applied, intermediate = refining,
                )
            }
            if (variant == null) recovery.confirmSavedResult(latest, recovered = !assessmentOnly)
            dao.release(snapshot.id)
        }

        private suspend fun releaseCheckout(snapshot: ExecutionSnapshot, variant: String?, assessmentOnly: Boolean) {
            if (variant != null || snapshot.worktree == null) return
            if (!assessmentOnly || state.value.run?.nextCheckpoint() == null) finishWorktree(snapshot.worktree)
        }

        suspend fun guarded(
            snapshot: ExecutionSnapshot,
            path: String,
            variant: String?,
            resume: Boolean = false,
            assessmentOnly: Boolean = false,
            operation: suspend (String) -> Unit,
        ) {
            val folder = withContext(NonCancellable) { workspace.temporary(path) }
            var retained = false
            try {
                val kind = if (variant == null) "run" else "apply"
                workspace.exclusive(folder, path, snapshot.fingerprint, kind) {
                    withContext(NonCancellable) {
                        // The project owns the database reservation. Only the journal points to the checkout.
                        acquireGuard(snapshot, snapshot.worktree?.project ?: path, folder, variant, resume)
                        retained = true
                        mutable.update { it.copy(blocked = true) }
                    }
                    var completed = false
                    try {
                        operation(folder)
                        completed = true
                    } finally {
                        withContext(NonCancellable) {
                            if (variant == null && awaitingReview(snapshot)) {
                                execution.refresh()
                                return@withContext
                            }
                            suspend fun finish(): Unit {
                                restore(snapshot, path, folder, variant, assessmentOnly)
                                retained = false
                                mutable.update { it.copy(blocked = false) }
                            }
                            if (completed) {
                                observeFailure(ExecutionResult.Failure.Stage.Restore) { finish() }
                            } else {
                                // The primary failure must stay visible; keep a recovery note in the log.
                                runCatching { finish() }.rethrowCancellation().onFailure { cause ->
                                    mutable.update {
                                        it.copy(
                                            log = it.log + "Восстановление · " +
                                                (cause.message ?: "не удалось подтвердить состояние папки"),
                                        )
                                    }
                                }
                            }
                            execution.refresh()
                            // A saved evaluation or a review may leave repeats to run: comparison waits for the queue.
                            val finishedRun = completed && variant == null && state.value.run?.nextCheckpoint() == null
                            if (finishedRun && state.value.run?.results?.isNotEmpty() == true) {
                                mutable.update { it.copy(step = Step.Comparison) }
                            }
                        }
                    }
                }
            } finally {
                if (!retained) withContext(NonCancellable) {
                    workspace.clean(folder)
                    releaseCheckout(snapshot, variant, assessmentOnly)
                }
            }
        }
    }

    @Suppress("TooManyFunctions") // Coordinates series preparation, execution and review.
    private inner class Execution {

        private val wizard = ThroughWizard(mutable)

        /** A new proposal must be reviewed before any criteria or execution requests. */
        suspend fun runExperiment(quickId: String? = null) {
            startingSeries()
            check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
            check(state.value.preparation == null) { "Подтвердите или отмените подготовку эксперимента." }
            check(current.prompt.isNotBlank()) { "Укажите задачу." }
            if (current.hypotheses.isEmpty()) {
                prepareStage(ExecutionResult.Failure.Stage.Generation) { prepare(Next.Generate) }
                return
            }
            if (current.transferId != null) current.freezeTransfer(dao.list())
            check(current.project != ":unbound:") { "Откройте папку проекта для запуска эксперимента." }
            drafts.project(current)
            check(current.copy(quickHypothesisId = quickId).executionVariants.isNotEmpty()) {
                "Выберите гипотезу или включите исходное окружение."
            }
            if (current.rubric.criteria.isEmpty()) {
                mutable.update {
                    it.copy(
                        step = Step.Criteria, busy = "Составление критериев", runningStage = Stage.Criteria,
                    )
                }
                prepareStage(ExecutionResult.Failure.Stage.Criteria) {
                    generation.generateCriteria(SkillAction.GenerateCriteria())
                }
                return
            }
            // A manually created or legacy batch may never have gone through preparation.
            if (current.generationInputs == null) prepare(Next.Execute, quickId) else execute(quickId)
        }

        suspend fun prepare(next: Next, quickId: String? = null) {
            check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
            val input = current
            if (next == Next.Generate || next == Next.Regenerate) {
                val saved = preparation.restore(input)
                if (saved != null && saved.replace == (next == Next.Regenerate)) {
                    return continueAfterPreparation(next, quickId, resumed = true)
                }
            }
            if (input.project == ":unbound:") return continueAfterPreparation(next, quickId)
            mutable.update { it.copy(runningStage = Stage.Preparation, busy = "Подготовка эксперимента") }
            val proposed = atStage(ExecutionResult.Failure.Stage.Prepare) {
                val path = drafts.project(input).path
                withContext(defaultDispatcher) { experimentPreparation.propose(input, path).getOrThrow() }
            }
            check(current.sameInputs(input)) {
                "Эксперимент изменён во время подготовки. Запустите подготовку заново."
            }
            if (proposed.isEmpty()) continueAfterPreparation(next, quickId)
            else mutable.update {
                it.copy(preparation = SkillState.Preparation(input.id, proposed, proposed.toSet(), next, quickId))
            }
        }

        private suspend fun continueAfterPreparation(next: Next, quickId: String? = null, resumed: Boolean = false) {
            when (next) {
                Next.Execute -> execute(quickId)
                Next.Generate, Next.Regenerate -> {
                    val replace = next == Next.Regenerate
                    if (!resumed) preparation.rememberBatch(current, replace)
                    val action = if (replace) SkillAction.Regenerate else SkillAction.Generate()
                    runCatching {
                        atStage(ExecutionResult.Failure.Stage.Generation) { generation.generatePrepared(replace) }
                    }.rethrowCancellation().onFailure {
                        mutable.update { state -> state.copy(retry = action) }
                    }.getOrThrow()
                }
                Next.Assistant -> error("Подготовка диалога завершается в сессии агента.")
            }
        }

        suspend fun confirmPreparation(pending: SkillState.Preparation) {
            check(pending.experiment == current.id) { "Эксперимент изменился. Запустите подготовку заново." }
            val selected = pending.candidates.filter { it in pending.selected }
            if (selected.isNotEmpty()) {
                val path = drafts.project(current).path
                atStage(ExecutionResult.Failure.Stage.Prepare) {
                    withContext(defaultDispatcher) { settingsSource.extendExclusions(path, selected) }
                }
            }
            mutable.update { if (it.preparation == pending) it.copy(preparation = null) else it }
            continueAfterPreparation(pending.next, pending.quickId)
        }

        // Only preparation is safe to repeat automatically from the error panel, before a run starts.
        private suspend fun prepareStage(stage: ExecutionResult.Failure.Stage, block: suspend () -> Unit): Boolean {
            observeFailure(stage, block)
            if (state.value.failure == null) return true
            mutable.update { if (it.blocked) it else it.copy(retry = it.retry ?: SkillAction.RunExperiment) }
            return false
        }

        /** A new series is being started: until it exists the queue must not show the previous one as it. */
        private fun startingSeries() = mutable.update { it.copy(seriesStarting = true) }

        suspend fun execute(quickId: String? = null) {
            startingSeries()
            val path = drafts.project(current).path
            check(current.hasRunPrompt(PromptStage.Evaluation)) {
                "Заполните инструкцию оценщика."
            }
            val normalized = current.forOriginalTask().copy(taskChecks = listOf())
            if (normalized != current) drafts.save(normalized)
            val chosen = current.copy(quickHypothesisId = quickId)
            val checksReady = !chosen.hasThroughHypotheses || current.rubric.criteria.isNotEmpty()
            if (checksReady) {
                showActive(RunCheckpoint(chosen.executionVariants.firstOrNull(), 1, refine = false), Phase.Prepare)
            }
            if (chosen.hasThroughHypotheses && !prepareThroughRun()) return
            profiles.prepare(Stage.Execution)
            profiles.prepare(Stage.Assessment)
            val input = current.copy(quickHypothesisId = quickId)
            check(input.prompt.isNotBlank() && !state.value.blocked)
            check(input.executionVariants.isNotEmpty()) {
                "Выберите гипотезу или включите прогон исходного окружения."
            }
            check(input.rubric.criteria.isNotEmpty()) { "Составьте критерии перед запуском." }
            check(input.rubric.criteria.all { it.levels.size in Criterion.MinLevels..Criterion.MaxLevels }) {
                "Проверьте уровни критериев перед запуском."
            }
            input.selected.forEach { workspace.validate(it.files) }
            val tree = if (input.runInWorktree) withContext(NonCancellable) { workspace.openWorktree(path) } else null
            val root = tree?.path ?: path
            mutable.update { it.copy(retainedWorktree = null) }
            var prepared = false
            val snapshot = try {
                withContext(defaultDispatcher) { hypotheses.checkSaved(input.selected, root).getOrThrow() }
                prepareRun(input, root).copy(worktree = tree).also { prepared = true }
            } finally {
                if (!prepared) runGuard.finishWorktree(tree)
            }
            runQueue(snapshot, root, resume = false)
        }

        suspend fun resume() {
            val requested = state.value
            check(requested.copy(busy = null).canResumeRun) { "Нет незавершённой серии для продолжения." }
            val snapshot = checkNotNull(requested.run)
            val checkpoint = snapshot.nextCheckpoint()
            if (checkpoint != null) showActive(checkpoint, Phase.Prepare)
            check(dao.currentRun(current.id) == snapshot) { "Серия изменилась. Откройте эксперимент заново." }
            val path = runGuard.seriesPath(snapshot)
            check(workspace.executionFingerprint(path, snapshot.fingerprint) == snapshot.fingerprint) {
                "Папка изменилась. Верните исходные файлы или начните новую серию. Результаты сохранены."
            }
            // Keep the exact original profiles, rubric, scenarios and commands, without resolving new defaults.
            runQueue(snapshot, path, resume = true)
        }

        suspend fun resumeSavedEvaluation() {
            val requested = state.value
            if (requested.canResumeEditedResult) {
                assessSavedResult(checkNotNull(requested.run), checkNotNull(requested.editingResult))
                advanceQueue()
                return
            }
            check(requested.copy(busy = null).canResumeRun) { "Нет прерванной серии для оценки." }
            val snapshot = checkNotNull(requested.run)
            val pending = checkNotNull(snapshot.pendingEvaluation()) { "Нет сохранённого результата для оценки." }
            showActive(RunCheckpoint(snapshot.variantFor(pending), pending.number, refine = false), Phase.Prepare)
            check(dao.currentRun(current.id) == snapshot) { "Серия изменилась. Откройте эксперимент заново." }
            val path = runGuard.seriesPath(snapshot)
            runGuard.guarded(snapshot, path, null, resume = true, assessmentOnly = true) { folder ->
                evaluateSaved(snapshot, pending, path, folder)
            }
            advanceQueue()
        }

        /** Continue the frozen queue after a pause, a review or a saved evaluation; regrading stays assessment only. */
        suspend fun advanceQueue() {
            val latest = checkNotNull(state.value.run)
            if (state.value.failure != null) return
            if (latest.nextCheckpoint() == null) {
                mutable.update { it.copy(step = Step.Comparison) }
            } else {
                resume()
            }
        }

        suspend fun completeAssessment(executionId: String) {
            val requested = state.value
            val snapshot = checkNotNull(requested.run)
            val row = snapshot.results.single { it.id == executionId }
            check(requested.canCompleteAssessment(row)) { "Проверьте версию результата перед дооценкой." }
            assessSavedResult(snapshot, row)
        }

        private suspend fun assessSavedResult(snapshot: ExecutionSnapshot, row: ExecutionResult) {
            check(dao.currentRun(current.id) == snapshot) { "Серия изменилась. Откройте эксперимент заново." }
            val path = runGuard.seriesPath(snapshot)
            check(workspace.executionFingerprint(path, snapshot.fingerprint) == snapshot.fingerprint) {
                "Проект изменился после исполнения. Проверьте исходную версию."
            }
            val variant = snapshot.variantFor(row)
            check(variant != null || row.environment == "baseline")
            val files = variant?.files.orEmpty()
            runGuard.guarded(snapshot, path, null, resume = true, assessmentOnly = true) { folder ->
                showAssessment(snapshot, row.copy(restored = false, review = null),
                    "Восстановление результата для оценки без запуска исполнителя.")
                workspace.withSavedTrial(folder, path, checkNotNull(row.artifacts), files) { trial ->
                    withContext(defaultDispatcher) {
                        runner.assessSavedResult(snapshot, row, path, trial).getOrThrow()
                    }
                }
            }
        }

        suspend fun reassess(id: String) {
            val requested = state.value
            val snapshot = checkNotNull(requested.run)
            check(snapshot.id == id && requested.copy(busy = null).canReassess) {
                "Нет полной серии сохранённых ответов для переоценки."
            }
            check(dao.currentRun(current.id) == snapshot) { "Серия изменилась. Откройте эксперимент заново." }
            val path = runGuard.seriesPath(snapshot)
            runGuard.guarded(snapshot, path, null, resume = true, assessmentOnly = true) { folder ->
                withContext(defaultDispatcher) {
                    runner.reassess(snapshot, path, folder) { row ->
                        showAssessment(snapshot, row, "Переоценка сохранённого ответа без запуска исполнителя.")
                    }.getOrThrow()
                }
            }
        }

        private suspend fun evaluateSaved(
            snapshot: ExecutionSnapshot,
            saved: ExecutionResult,
            path: String,
            folder: String,
        ): ExecutionResult {
            showAssessment(snapshot, saved, "Восстановление результата для оценки без запуска исполнителя.")
            return withContext(defaultDispatcher) {
                runner.resumeSaved(snapshot, saved, path, folder).getOrThrow()
            }
        }

        private fun showAssessment(snapshot: ExecutionSnapshot, saved: ExecutionResult, message: String) {
            val visible = snapshot.results.map { row -> if (row.id == saved.id) saved else row }
            mutable.update {
                it.copy(
                    run = snapshot.copy(results = visible),
                    step = it.autoStep(Step.Queue), blocked = true, seriesRunning = true,
                    runningStage = Stage.Assessment, phase = Phase.Evaluate,
                    activeEnvironment = saved.environment, activeRepeat = saved.number,
                    activeVariant = snapshot.variantFor(saved), comparedResult = saved.id,
                    liveArtifacts = saved.artifacts, activity = saved.activity, reportImages = null,
                    log = saved.log + message,
                )
            }
        }

        suspend fun runQueue(snapshot: ExecutionSnapshot, path: String, resume: Boolean) {
            currentCoroutineContext().ensureActive()
            val checkpoint = snapshot.nextCheckpoint()
            if (checkpoint != null) showActive(checkpoint, Phase.Prepare)
            runGuard.guarded(snapshot, path, null, resume) { folder ->
                mutable.update {
                    it.copy(blocked = true, seriesRunning = true, seriesStarting = false, run = snapshot, image = null,
                        earlierRuns = it.history.filterNot { run -> run.id == snapshot.id },
                        imageExecution = null, reportImages = null,
                        comparedResult = null, automaticEdit = null,
                        busy = Phase.Prepare.label, runningStage = Stage.Execution,
                        step = it.autoStep(Step.Queue))
                }
                val policy = snapshot.inputs.conflictPolicy
                workspace.prepare(
                    folder,
                    path,
                    snapshot.fingerprint,
                    transactional = policy != ConflictPolicy.Stop,
                    keep = policy == ConflictPolicy.ContinueAndKeep && !snapshot.fingerprint.startsWith("view:"),
                )
                executeSeries(folder, path)
            }
        }

        private suspend fun prepareThroughRun(): Boolean {
            check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
            check(current.prompt.isNotBlank()) { "Укажите задачу." }
            atStage(ExecutionResult.Failure.Stage.Generation) {
                profiles.prepare(Stage.Generation)
                check(current.prompts[PromptStage.Refinement].isNotBlank()) {
                    "Заполните промпт доработки гипотез."
                }
            }
            if (current.rubric.criteria.isEmpty()) {
                wizard.creatingCriteria()
                atStage(ExecutionResult.Failure.Stage.Criteria) {
                    generation.generateCriteria(SkillAction.GenerateCriteria())
                }
                return false
            }
            wizard.criteria()
            wizard.queue()
            return true
        }

        private suspend fun executeSeries(folder: String, path: String) {
            val frozen = checkNotNull(state.value.run).inputs
            var cursor = state.value.run?.nextCheckpoint()
            while (cursor != null) {
                currentCoroutineContext().ensureActive()
                val variant = if (cursor.refine) prepareRefinement(cursor, folder) else cursor.variant
                if (variant != null) {
                    workspace.validate(variant.files)
                    hypotheses.checkSaved(listOf(variant), path).getOrThrow()
                }
                executeRepeat(folder, path, variant, cursor.number)
                if (state.value.waiting != null) return
                val snapshot = checkNotNull(state.value.run)
                val showComparison = variant?.throughRepeatLimit != null && cursor.number % frozen.repeats == 0
                cursor = snapshot.nextCheckpoint()
                if (showComparison) {
                    wizard.compare(snapshot.results.last(), continuing = cursor != null)
                    if (cursor != null && !cursor.refine) wizard.queue()
                }
            }
        }

        private fun showActive(cursor: RunCheckpoint, phase: Phase) = mutable.update {
            it.copy(
                step = it.autoStep(Step.Queue),
                runningStage = Stage.Execution,
                activeEnvironment = cursor.variant?.id ?: "baseline",
                activeRepeat = cursor.number,
                activeVariant = cursor.variant,
                phase = phase,
            )
        }

        private suspend fun prepareRefinement(cursor: RunCheckpoint, folder: String): Hypothesis {
            val snapshot = checkNotNull(state.value.run)
            val generated = refine(snapshot, checkNotNull(cursor.variant), folder)
            // Reserve the number, saved revision and pending execution together before showing the preview.
            val next = lock.withLock {
                val variant = generated.copy(version = current.nextVersion(generated.id))
                val id = snapshot.results.singleOrNull { !it.restored }?.id ?: Uuid.random().toString()
                drafts.save(
                    current.saveVersion(variant), resumeSnapshotId = snapshot.id,
                    refinement = ExecutionResult(id, variant.id, cursor.number, variant = variant),
                )
                variant
            }
            refresh()
            wizard.showProposal(next)
            wizard.criteria()
            wizard.queue()
            return next
        }

        private suspend fun refine(snapshot: ExecutionSnapshot, variant: Hypothesis, folder: String): Hypothesis {
            currentCoroutineContext().ensureActive()
            return atStage(ExecutionResult.Failure.Stage.Generation) {
                withContext(defaultDispatcher) {
                    hypotheses.refineForRun(snapshot, variant, folder, wizard::startEdit) { prompt ->
                        mutable.update { it.copy(refinementPrompt = prompt) }
                    }.getOrThrow()
                }
            }
        }

        private suspend fun <T> atStage(stage: ExecutionResult.Failure.Stage, block: suspend () -> T): T =
            runCatching { block() }.rethrowCancellation().getOrElse { cause ->
                if (cause !is Exception) throw cause
                throw cause.asStructuredFailure(failureOf(stage, cause))
            }

        private suspend fun executeRepeat(folder: String, path: String, variant: Hypothesis?, number: Int) {
            currentCoroutineContext().ensureActive()
            val snapshot = checkNotNull(state.value.run)
            val title = if (variant?.throughRepeatLimit != null) {
                "Версия ${variant.version} · ${variant.name} · Исполнение $number"
            } else {
                "${variant?.name ?: "Исходное окружение"} · Повтор $number"
            }
            mutable.update {
                it.copy(step = it.autoStep(Step.Queue), busy = title, log = listOf(title),
                    activeEnvironment = variant?.id ?: "baseline",
                    activeRepeat = number, phase = Phase.Prepare, activity = listOf(), activeVariant = variant,
                    liveArtifacts = null, runningStage = Stage.Execution, refinementPrompt = null,
                    automaticEdit = null)
            }
            val saved = snapshot.savedAssessment(variant, number)
            val result = withContext(defaultDispatcher) {
                if (saved != null) {
                    check(workspace.executionFingerprint(path, snapshot.fingerprint) == snapshot.fingerprint) {
                        "Папка изменилась перед оценкой."
                    }
                    evaluateSaved(snapshot, saved, path, folder)
                } else {
                    runWorker(snapshot, path, folder, variant, number)
                }
            }
            if (result.review == ExecutionResult.Review.Waiting) return
            mutable.update { it.copy(phase = Phase.Restore) }
            atStage(ExecutionResult.Failure.Stage.Restore) { agent.verifyRelease(snapshot.id) }
            val intermediate = snapshot.inputs.conflictPolicy == ConflictPolicy.ContinueAndKeep &&
                snapshot.copy(results = snapshot.results.filter { it.restored }).hasMoreAfter(result)
            workspace.recover(folder, path, snapshot.fingerprint, applied = false, intermediate = intermediate)
            dao.verified(result.id)
            refresh()
        }

        private suspend fun prepareRun(input: Experiment, path: String): ExecutionSnapshot {
            val armed = input.executionVariants.any { variant ->
                input.breakpoints[variant?.id ?: "baseline"].orEmpty().any { it in 1..input.repeats }
            }
            val inPlace = !input.runInWorktree && input.conflictPolicy == ConflictPolicy.ContinueAndKeep
            val fingerprint = if (inPlace && !armed) {
                workspace.fingerprint(path)
            } else workspace.executionFingerprint(path)
            return ExecutionSnapshot(
                input.forSnapshot().copy(taskChecks = listOf()), fingerprint, rubric = input.rubric,
                availableChecks = null, usesVariantPrompt = true, repairCompilation = false,
                independentTask = if (input.transferId == null) null else input.freezeTransfer(dao.list()),
                preparation = prepareSeries(input, path),
            )
        }

        /** Research runs once per series in the project itself, before the series and its guard exist. */
        private suspend fun prepareSeries(input: Experiment, path: String): SharedPreparation? {
            if (!input.sharedPreparation) return null
            mutable.update {
                it.copy(
                    seriesPreparation = SkillState.SeriesPreparation(input.researchPrompt().text),
                    runningStage = Stage.Preparation, phase = null, busy = "Исследование проекта перед серией",
                )
            }
            log("Общая подготовка серии: агент один раз исследует проект, заметки получит каждый исполнитель.")
            try {
                val prepared = checkNotNull(atStage(ExecutionResult.Failure.Stage.Prepare) {
                    withContext(defaultDispatcher) {
                        SharedPreparationInteractor(agent, workspace).prepare(input, path).getOrThrow()
                    }
                })
                log(
                    "Исследование проекта завершено за ${prepared.durationLabel}. " +
                        "Заметки переданы всем исполнителям серии.",
                )
                return prepared
            } finally {
                mutable.update { it.copy(seriesPreparation = null) }
            }
        }

        suspend fun afterGeneration(path: String) {
            if (dao.guardFor(path) != null) {
                mutable.update { it.copy(blocked = true) }
                refresh()
            }
        }

        suspend fun refresh() {
            val latest = dao.currentRun(current.id)
            mutable.update { it.copy(run = latest) }
        }

        suspend fun checkDelivery(showStatus: Boolean = true) {
            val id = current.id
            val status = agent.checkDelivery(id)
            val message = when (status) {
                AgentDataSource.Delivery.NoOutstandingAnswer, AgentDataSource.Delivery.SessionClosed -> null
                AgentDataSource.Delivery.Unknown -> "Нет подтверждения доставки или закрытия сессии."
            }
            mutable.update {
                if (it.current?.id != id) it
                else it.copy(deliveryUnknown = message != null, deliveryMessage = message.takeIf { showStatus })
            }
        }

        suspend fun changeConditions(action: SkillAction.ChangeConditions) {
            val input = current
            val request = action.request
            val live = request in state.value.requests && !request.sending && state.value.step == Step.Queue
            check(live && action.prompt.isNotBlank()) { "Запрос больше не активен" }
            val task = checkNotNull(work)
            task.cancel()
            state.first { it.busy == null }
            lock.withLock {
                check(current.sameInputs(input) && !state.value.blocked && state.value.busy == null) {
                    "Сначала проверьте состояние рабочей папки и эксперимента."
                }
                val variants = if (action.prompt == input.prompt) input.hypotheses else {
                    input.hypotheses.map { it.copy(selected = false) }
                }
                drafts.save(input.copy(prompt = action.prompt, hypotheses = variants).followSourcePrompt(input.prompt))
                mutable.update { it.copy(step = Step.Queue, failure = null, retry = null) }
            }
        }

        suspend fun loadReportImages(id: String) = lock.withLock {
            val run = state.value.history.firstOrNull { series -> series.results.any { it.id == id } }
                ?: return@withLock
            if (state.value.reportImages?.execution == id) return@withLock
            val images = dao.reportImages(run.inputs.id, id)
            val illustrations = dao.reportIllustrations(run.inputs.id, id)
            mutable.update {
                if (it.history.any { series -> series.id == run.id }) {
                    it.copy(reportImages = SkillState.ReportImages(id, images, illustrations))
                } else it
            }
        }

        suspend fun illustrate(action: SkillAction.SaveReportIllustration) = lock.withLock {
            val initial = state.value
            val run = initial.run ?: return@withLock
            val selected = initial.reportImages ?: return@withLock
            if (!initial.idle || initial.blocked || selected.execution != action.execution) return@withLock
            if (run.results.none { it.id == action.execution && it.restored && it.reportMarkdown.isNotBlank() }) {
                return@withLock
            }
            mutable.update { it.copy(reportImages = selected.copy(saving = true, error = null)) }
            try {
                val updated = runCatching {
                    dao.saveReportIllustration(run.inputs.id, action.execution, action.name, action.sourcePath)
                    val images = dao.reportIllustrations(run.inputs.id, action.execution)
                    selected.copy(illustrations = images, error = null)
                }.rethrowCancellation().getOrElse { cause ->
                    if (cause !is Exception) throw cause
                    val message = when (cause) {
                        is IllegalArgumentException, is IllegalStateException -> cause.message
                        else -> null
                    }
                    selected.copy(error = message ?: "Не удалось сохранить изменения в отчёте.")
                }
                mutable.update { it.copy(reportImages = updated) }
            } finally {
                mutable.update { if (it.reportImages?.saving == true) it.copy(reportImages = selected) else it }
            }
        }

        suspend fun image(id: String?) {
            val value = id?.let {
                check(state.value.history.any { run -> run.results.any { result -> result.id == id } })
                checkNotNull(agent.legacyImage(current.id, id)) {
                    "Снимок этого повтора недоступен."
                }
            }
            mutable.update { it.copy(image = value, imageExecution = id) }
        }

        suspend fun previewVersion(action: SkillAction.PreviewVersion) {
            check(!state.value.blocked)
            val input = current
            val variant = input.versionsOf(action.id).single { it.version == action.version }
            require(variant.files.isNotEmpty()) { "В этой версии нет изменений файлов." }
            workspace.validate(variant.files)
            val path = drafts.project(input).path
            val fingerprint = workspace.fingerprint(path)
            val before = workspace.project(path, index = false, reviewed = variant.files.keys).before
            val files = variant.files.filter { (file, text) -> file !in before || before[file] != text }
            check(files.isNotEmpty()) { "Эти файлы уже совпадают с выбранной версией." }
            val preview = SkillState.VersionPreview(
                input.id, input.revision, variant.copy(files = files), fingerprint, before,
            )
            mutable.update { it.copy(versionPreview = preview) }
        }

        suspend fun applyVersion(confirm: Boolean) {
            val preview = state.value.versionPreview ?: return
            mutable.update { it.copy(versionPreview = null) }
            if (!confirm) return
            check(!state.value.blocked && current.id == preview.experiment && current.revision == preview.revision) {
                "Версия изменилась. Откройте сравнение заново."
            }
            val path = drafts.project(current).path
            check(workspace.fingerprint(path) == preview.fingerprint) {
                "После просмотра проект изменился. Проверьте изменения ещё раз."
            }
            withContext(defaultDispatcher) { hypotheses.checkSaved(listOf(preview.variant), path).getOrThrow() }
            val snapshot = ExecutionSnapshot(current.forSnapshot(), preview.fingerprint)
            val folder = workspace.temporary(path)
            var retained = false
            try {
                workspace.exclusive(folder, path, snapshot.fingerprint, "apply") {
                    withContext(NonCancellable) {
                        dao.beginVersionApply(snapshot, path, folder)
                        retained = true
                        mutable.update { it.copy(blocked = true) }
                    }
                    var applied = false
                    try {
                        workspace.apply(folder, path, preview.fingerprint, preview.variant.files, preview.before)
                        withContext(NonCancellable) {
                            dao.confirmVersionApply(snapshot.id)
                            applied = true
                        }
                    } finally {
                        withContext(NonCancellable) {
                            workspace.recover(folder, path, snapshot.fingerprint, applied)
                            dao.release(snapshot.id)
                            retained = false
                            mutable.update { it.copy(blocked = false) }
                        }
                    }
                }
                drafts.indexFiles()
            } finally {
                if (!retained) withContext(NonCancellable) { workspace.clean(folder) }
            }
        }

        suspend fun applyResult(action: SkillAction.Apply) {
            val snapshot = checkNotNull(state.value.run)
            check(snapshot.id == action.snapshot && !state.value.blocked)
            val result = snapshot.results.single { it.id == action.result && it.restored }
            if (result.environment in snapshot.applied) return
            val variant = withContext(defaultDispatcher) {
                application.preview(current, snapshot, result).getOrThrow()
            }
            val directory = drafts.project(current).path
            withContext(defaultDispatcher) { hypotheses.checkSaved(listOf(variant), directory).getOrThrow() }
            runGuard.guarded(snapshot, directory, variant.id) { folder ->
                withContext(defaultDispatcher) {
                    application.confirm(folder, directory, snapshot, result).getOrThrow()
                }
                withContext(NonCancellable) {
                    drafts.save(current, snapshot to result)
                }
            }
        }
    }
}

private fun Experiment.hasSameAccess(other: Experiment): Boolean =
    project == other.project && generation == other.generation && assistant == other.assistant &&
        executionProfile == other.executionProfile && preparation == other.preparation &&
        assessment == other.assessment && writeInProject == other.writeInProject

private fun Experiment.hasAgentSettings(): Boolean =
    assistant != null || generation != null || criteriaAgent != null || preparation != null || assessment != null ||
        executionProfile != EngineProfile(engine)

private val SkillState.idle: Boolean
    get() = busy == null && !settingsOpen && !projectSettingsOpen && loadingProfiles.isEmpty()

private fun settingsError(cause: Throwable): String {
    val message = cause.message?.takeIf(String::isNotBlank) ?: "Не удалось прочитать настройки проекта."
    return "$message Сохраните настройки заново через интерфейс."
}

private fun exclusionPath(root: String, raw: String): String {
    val value = raw.trim()
    if (SnapshotExclusions.isPattern(value)) return SnapshotExclusions.normalize(value)
    check(value.isNotEmpty()) { "Выберите папку или укажите шаблон." }
    check(value.none(Char::isISOControl)) { "Путь содержит недопустимые символы." }
    val path = try {
        Path.of(value)
    } catch (cause: InvalidPathException) {
        throw IllegalStateException("Не удалось разобрать путь к папке.", cause)
    }
    val (directory, selected) = try {
        val directory = Path.of(root).toRealPath()
        check(Files.isDirectory(directory, NOFOLLOW_LINKS)) { "Папка проекта недоступна." }
        val target = if (path.isAbsolute) path else directory.resolve(path)
        directory to target.toRealPath()
    } catch (cause: IOException) {
        throw IllegalStateException("Папка проекта или выбранная папка недоступна.", cause)
    }
    check(selected.startsWith(directory) && selected != directory) { "Выберите папку внутри проекта." }
    check(Files.isDirectory(selected, NOFOLLOW_LINKS)) { "Выберите папку, а не файл." }
    val relative = directory.relativize(selected)
    check(!relative.isAbsolute && relative.none { it.toString() == ".." }) { "Выберите папку внутри проекта." }
    return SnapshotExclusions.normalize(relative.joinToString("/") { it.toString() })
}

private fun SkillState.loaded(stage: Stage, result: SkillState.Choices): SkillState {
    val updated = copy(choices = choices + (stage to result), profileErrors = profileErrors - stage)
    return if (stage != Stage.Execution || settingsOpen) updated else updated.copy(
        writeEngine = result.profile.engine.takeIf { result.supportsWrite },
    )
}

private fun SkillState.failed(stage: Stage, request: EngineProfile, message: String): SkillState =
    if (!settingsOpen) {
        copy(failure = failureOf(ExecutionResult.Failure.Stage.Settings, IllegalStateException(message)))
    } else {
        copy(
            choices = choices + (stage to SkillState.Choices(request, mapOf(), mapOf())),
            profileErrors = profileErrors + (stage to message),
        )
    }

private fun stageFor(action: SkillAction?): ExecutionResult.Failure.Stage = when (action) {
    is SkillAction.Generate, SkillAction.Regenerate, is SkillAction.RefineResult ->
        ExecutionResult.Failure.Stage.Generation
    is SkillAction.GenerateCriteria -> ExecutionResult.Failure.Stage.Criteria
    SkillAction.RunExperiment, SkillAction.ConfirmPreparation -> ExecutionResult.Failure.Stage.Prepare
    SkillAction.Start, SkillAction.ResumeRun -> ExecutionResult.Failure.Stage.Execute
    SkillAction.RestoreProject, SkillAction.ReleaseProjectLock -> ExecutionResult.Failure.Stage.Restore
    SkillAction.ResumeEvaluation, is SkillAction.Reassess, is SkillAction.CompleteAssessment ->
        ExecutionResult.Failure.Stage.Evaluate
    else -> ExecutionResult.Failure.Stage.Operation
}

private fun SkillAction.clearsFailure(): Boolean = when (this) {
    is SkillAction.Navigate, is SkillAction.ViewImage, is SkillAction.LoadReportImages,
    is SkillAction.SaveAgentWorkLayout -> false
    else -> true
}

internal fun AgentDataSource.Settings.choices(requested: EngineProfile, bound: Boolean): SkillState.Choices {
    val selector = selectors.securityMode
    val supportsMode = selector != null
    val modes = selector?.choices.orEmpty().filter { bound || it.id.isReadMode() }
    // ACP can expose only its standard mode. Keep the project guard and never infer elevated access.
    val standard = bound && requested.mode.isBlank() && selector?.current == "default" &&
        selector.currentConfirmed && modes.any { it.id == "default" }
    val profile = resolved(if (standard) requested.copy(mode = "default") else requested)
    val warning = if (supportsMode) profile.accessWarning(modes.isEmpty()) else null
    return SkillState.Choices(
        profile,
        selectors.model?.choices.orEmpty().associate { it.id to it.name },
        selectors.reasoning?.choices.orEmpty().associate { it.id to it.name },
        modes.associate { it.id to it.name },
        additional.map { option ->
            SkillState.Option(
                option.id, option.name, option.description, option.choices.associate { it.id to it.name },
                option.current is SessionSettings.Value.Toggle,
            )
        },
        warning, supportsMode, bound && supportsProjectWrite,
        modelProviders = selectors.model?.choices.orEmpty().mapNotNull { choice ->
            val provider = choice.groupName?.takeIf { it.isNotBlank() } ?: choice.group
            provider?.takeIf { it.isNotBlank() }?.let { choice.id to it }
        }.toMap(),
    )
}

private fun EngineProfile.accessWarning(noModes: Boolean): String? = when {
    mode.isBlank() && noModes -> "Для настройки доступа выберите папку проекта."
    mode.isBlank() -> "Для этого агента нужно выбрать доступ вручную. Мастер запомнит выбор."
    mode == "danger-full-access" -> "Полный доступ разрешает изменения за пределами папки проекта."
    mode == "yolo" -> "Агент может выполнять действия без подтверждения."
    else -> null
}

private fun SkillAction.allowedOnPause(): Boolean = when (this) {
    is SkillAction.Review, is SkillAction.Breakpoint, is SkillAction.Navigate,
    is SkillAction.SaveAgentWorkLayout, is SkillAction.LoadReportImages, is SkillAction.ViewImage,
    is SkillAction.Select, SkillAction.Load, SkillAction.Stop -> true
    is SkillAction.Draft -> discard
    else -> false
}
