package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog.Outcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ApplyInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.CriteriaInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExecutionInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.GenerationJournal
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.RubricInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hasRunPrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isReadMode
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.StructuredFailureException
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.failureOf
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Phase
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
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
    agentFactory: (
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
    private val rubric = RubricInteractor()
    private val hypotheses = HypothesisInteractor(agent, workspace, domain, generationJournal)
    private val runner = ExecutionInteractor(
        dao, agent, { state.value.log }, { state.value.activity },
        { artifacts -> mutable.update { it.copy(liveArtifacts = artifacts) } },
    ) { number ->
        mutable.update { it.copy(phase = Phase.Evaluate) }
        log("Оценка · Повтор $number")
    }
    private val drafts = Drafts()
    private val folders = Folders()
    private val execution = Execution()
    private val profiles = Profiles()
    private val projectSettings = ProjectSettingsEditor()

    @Volatile
    private var work: Job? = null

    private fun log(line: String) = mutable.update { it.copy(log = it.log + line) }

    private fun publish(item: ExecutionResult.Activity) = mutable.update { current ->
        val rows = current.activity
        val index = rows.indexOfLast { it.id == item.id && it.phase == item.phase }
        val next = if (index < 0) (rows + item).takeLast(ActivityLimit)
        else rows.toMutableList().apply { this[index] = item }
        current.copy(activity = next)
    }

    override suspend fun dispatch(action: SkillAction) {
        observeFailure(stageFor(action)) {
            if (projectSettings.handle(action)) return@observeFailure
            if (handleRunAction(action)) return@observeFailure
            when (action) {
                is SkillAction.Generate -> runWork("Создание гипотез", action) { generate(action.draft) }
                is SkillAction.GenerateCriteria -> runWork("Составление критериев", action) {
                    generateCriteria(action)
                }
                SkillAction.Start -> runWork("Проверка окружения") { execution.execute() }
                SkillAction.OpenSettings -> profiles.open()
                SkillAction.CancelSettings -> profiles.cancel()
                SkillAction.SaveSettings -> profiles.save()
                is SkillAction.Configure -> profiles.preview(action)
                else -> editState(action)
            }
        }
    }

    private suspend fun handleRunAction(action: SkillAction): Boolean {
        when (action) {
            SkillAction.CheckDelivery -> execution.checkDelivery()
            SkillAction.IndexFiles -> drafts.indexFiles()
            is SkillAction.LoadReportImages -> execution.loadReportImages(action.execution)
            SkillAction.Stop -> work?.cancel()
            SkillAction.RestoreProject -> execution.restoreProject()
            SkillAction.ReleaseProjectLock -> execution.releaseProjectLock()
            SkillAction.ResumeEvaluation -> execution.resumeEvaluation()
            is SkillAction.ChangeConditions -> execution.changeConditions(action)
            is SkillAction.Answer -> agent.answer(action.request, action.option, action.values)
            else -> return false
        }
        return true
    }

    private suspend fun editState(action: SkillAction) = lock.withLock {
        if (!state.value.accepts(action)) return@withLock
        if (action.clearsFailure()) mutable.update { it.copy(failure = null, retry = null) }
        applyEdit(action)
    }

    @Suppress("CyclomaticComplexMethod") // Explicit dispatcher over the available user actions.
    private suspend fun applyEdit(action: SkillAction) {
        when (action) {
            is SkillAction.SavePromptTemplate -> {
                val saved = library.save(action)
                mutable.update { it.copy(promptLibrary = saved) }
            }
            SkillAction.Load -> {
                folders.refresh()
                val saved = library.load()
                mutable.update { it.copy(promptLibrary = saved) }
            }
            is SkillAction.Folder -> folders.handle(action)
            is SkillAction.Create -> drafts.create(action.project)
            is SkillAction.Select -> drafts.select(state.value.experiments.first { it.id == action.id })
            is SkillAction.Edit -> drafts.edit(action.value)
            is SkillAction.Draft -> drafts.updateDraft(action)
            is SkillAction.Commit -> drafts.commit(action)
            is SkillAction.Rubric -> editRubric(action)
            is SkillAction.Navigate -> mutable.update { it.copy(step = action.step) }
            SkillAction.Check -> execution.checkWorkspace()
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
            if (!path.isNullOrBlank()) execution.recoverWorkspace(path)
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
            val selected = experiments.firstOrNull { it.id == previous?.id }
            val target = preferred ?: selected?.project ?: experiments.firstOrNull()?.project ?: active.first().id
            val existing = selected?.takeIf { it.project == target } ?: experiments.firstOrNull { it.project == target }
            val base = if (previous == existing && existing != null) state.value
            else SkillState(promptLibrary = state.value.promptLibrary)
            mutable.value = base.copy(
                projects = active, archivedProjects = archived, experiments = experiments, engines = agent.engines,
            )
            if (existing == null) drafts.create(target)
            else if (previous != existing || preferred != null) drafts.select(existing)
        }

        private fun SkillBuilderProjectCatalog.Project.toState(): SkillState.Project =
            SkillState.Project(id, name, path)
    }

    private inner class Drafts {

        suspend fun edit(value: Experiment) {
            if (value.id != current.id) return
            val proposed = mergeEdit(value)
            check(proposed.project == current.project && proposed.generation == current.generation &&
                proposed.executionProfile == current.executionProfile &&
                proposed.assessment == current.assessment &&
                proposed.writeInProject == current.writeInProject
            ) { "Откройте параметры агентов, чтобы изменить настройки доступа." }
            save(proposed)
        }

        suspend fun updateDraft(action: SkillAction.Draft) {
            if (action.experiment != current.id) return
            val value = action.value
            val entries = if (action.discard) current.drafts - value.id else current.drafts + (value.id to value)
            save(current.copy(drafts = entries))
        }

        suspend fun commit(action: SkillAction.Commit) {
            if (action.experiment != current.id) return
            val value = action.value
            val original = current.hypotheses.firstOrNull { it.id == value.id }
            val variants = if (original == null) current.hypotheses + value else current.hypotheses.map {
                if (it.id == value.id) value.copy(selected = original.selected) else it
            }
            save(current.copy(hypotheses = variants, drafts = current.drafts - value.id))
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
            val input = Experiment.fresh(project, engine = agent.engines.keys.firstOrNull().orEmpty())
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

        suspend fun select(input: Experiment) {
            val latest = dao.currentRun(input.id)
            val unknown = agent.checkDelivery(input.id) == AgentDataSource.Delivery.Unknown
            remember(input)
            mutable.update {
                it.copy(current = input, image = null, imageExecution = null, reportImages = null,
                    run = latest, step = Step.Inputs,
                    log = listOf(), failure = null, retry = null, blocked = true,
                    choices = mapOf(), profileErrors = mapOf(), projectFiles = null,
                    subagents = listOf(),
                    before = mapOf(), writeEngine = null, deliveryUnknown = unknown, deliveryMessage = null,
                    requestReceipt = null, projectSettings = ProjectSettings(),
                    projectSettingsOpen = false, projectSettingsSaving = false, projectSettingsError = null)
            }
            if (input.project == ":unbound:") {
                mutable.update { it.copy(blocked = false) }
                return
            }
            val directory = project(input).path
            val recovery = if (state.value.busy == null && dao.guardFor(directory) != null) {
                runCatching { execution.recoverWorkspace(directory) }
            } else {
                null
            }
            val recoveryFailure = recovery?.exceptionOrNull()
            mutable.update {
                it.copy(
                    blocked = dao.guardFor(directory) != null,
                    failure = recoveryFailure?.let { cause ->
                        failureOf(ExecutionResult.Failure.Stage.Restore, cause)
                    },
                    retry = if (recoveryFailure != null) SkillAction.Check else null,
                )
            }
        }

        suspend fun save(value: Experiment, receipt: Pair<ExecutionSnapshot, ExecutionResult>? = null) {
            val next = withContext(defaultDispatcher) {
                domain.validate(value.copy(revision = current.revision + 1)).getOrThrow()
            }
            // Keep the in-memory revision aligned with a durable write even when an autosave caller is cancelled.
            withContext(NonCancellable) {
                dao.save(next, receipt)
                remember(next)
                mutable.update { s ->
                    s.copy(current = next, experiments = s.experiments.map { if (it.id == next.id) next else it })
                }
            }
        }
    }

    private suspend fun runWork(
        label: String,
        retry: SkillAction? = null,
        operation: suspend () -> Unit,
    ) = coroutineScope {
        val task = lock.withLock {
            if (!state.value.idle) return@coroutineScope
            mutable.update {
                val stage = when (retry) {
                    is SkillAction.Generate -> Stage.Generation
                    is SkillAction.GenerateCriteria -> Stage.Criteria
                    else -> Stage.Execution
                }
                it.copy(busy = label, runningStage = stage, log = listOf(label), failure = null, retry = null,
                    subagents = listOf(), activity = listOf(), liveArtifacts = null)
            }
            launch(defaultDispatcher, start = CoroutineStart.LAZY) {
                observeFailure(stageFor(retry), operation)
                mutable.update { if (it.failure != null) it.copy(retry = retry) else it }
            }.also { work = it }
        }
        val lifetime = scope.coroutineContext.job.invokeOnCompletion { task.cancel() }
        try {
            task.start()
            task.join()
        } finally {
            lifetime.dispose()
            withContext(NonCancellable) {
                task.join()
                observeFailure(ExecutionResult.Failure.Stage.Operation) {
                    execution.checkDelivery(showStatus = false)
                }
            }
            work = null
            mutable.update {
                it.copy(busy = null, requests = listOf(), runningStage = null, liveArtifacts = null,
                    activeEnvironment = null, activeRepeat = 0, phase = null)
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

    private inner class Profiles {

        private var saved = mapOf<Stage, SkillState.Choices>()
        private val pending = mutableMapOf<Stage, Job>()

        suspend fun open() = coroutineScope {
            lock.withLock {
                if (!state.value.idle) return@coroutineScope
                saved = state.value.choices
                mutable.update {
                    it.copy(settingsOpen = true, choices = mapOf(), profileErrors = mapOf())
                }
                Stage.entries.forEach { stage -> launch { preview(SkillAction.Configure(stage), opening = true) } }
            }
        }

        suspend fun cancel() = lock.withLock {
            if (!state.value.settingsOpen) return@withLock
            pending.values.forEach { it.cancel() }
            pending.clear()
            mutable.update {
                it.copy(settingsOpen = false, choices = saved, profileErrors = mapOf(), loadingProfiles = setOf())
            }
        }

        suspend fun preview(action: SkillAction.Configure, opening: Boolean = false) = coroutineScope {
            val stage = action.stage
            val job = coroutineContext.job
            val request = lock.withLock {
                val state = state.value
                if (state.busy != null || stage in pending) return@coroutineScope
                if (!state.settingsOpen && (opening || action.selection != null)) return@coroutineScope
                pending[stage] = job
                mutable.update {
                    it.copy(loadingProfiles = it.loadingProfiles + stage, profileErrors = it.profileErrors - stage)
                }
                action.selection ?: state.choices[stage]?.profile ?: stage.profile(current)
            }
            var loaded: SkillState.Choices? = null
            var message = "Загрузка настроек прервана."
            try {
                runCatching { discover(request) }.rethrowCancellation()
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
            if (!before.settingsOpen || before.loadingProfiles.isNotEmpty() || before.profileErrors.isNotEmpty()) {
                return@withLock
            }
            val generation = before.choices[Stage.Generation] ?: return@withLock
            val criteria = before.choices[Stage.Criteria] ?: return@withLock
            val execution = before.choices[Stage.Execution] ?: return@withLock
            val assessment = before.choices[Stage.Assessment] ?: return@withLock
            check(generation.isReady && criteria.isReady && execution.isReady && assessment.isReady) {
                "Выберите режим безопасности для каждого агента."
            }
            val next = current.withExecution(execution.profile).withAssessment(assessment.profile)
                .withCriteriaProfile(criteria.profile)
                .copy(generation = generation.profile)
            mutable.update { it.copy(savingProfiles = true) }
            try {
                if (next != current) drafts.save(next)
                mutable.update { it.copy(settingsOpen = false).loaded(Stage.Execution, execution) }
            } finally {
                mutable.update { it.copy(savingProfiles = false) }
            }
        }

        suspend fun prepare(stage: Stage) {
            val input = current
            val result = discover(stage.profile(input))
            val profile = result.profile
            check(result.isReady) { "Выберите режим доступа в параметрах агента." }
            check(current == input) { "Эксперимент изменён. Выберите настройки ещё раз." }
            val next = when (stage) {
                Stage.Generation -> input.copy(generation = profile)
                Stage.Criteria -> input.withCriteriaProfile(profile)
                Stage.Execution -> input.withExecution(profile)
                Stage.Assessment -> input.withAssessment(profile)
            }
            if (stage.profile(input) != profile) drafts.save(next)
            mutable.update { it.loaded(stage, result) }
        }

        private suspend fun discover(requested: EngineProfile): SkillState.Choices = withContext(defaultDispatcher) {
            val input = current
            val bound = input.project != ":unbound:"
            check(bound || !requested.requiresGuard) { "Для изменения файлов выберите папку проекта." }
            val folder = if (bound) drafts.project(input).path else workspace.temporary()
            try {
                agent.discover(input.withExecution(requested), folder).choices(requested, bound)
            } finally {
                if (!bound) withContext(NonCancellable) { workspace.clean(folder) }
            }
        }
    }

    private suspend fun generate(draft: Hypothesis?) {
        check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
        profiles.prepare(Stage.Generation)
        val input = current
        val next = withContext(defaultDispatcher) {
            val path = if (input.project == ":unbound:") null else drafts.project(input).path
            try {
                if (draft == null) input.copy(hypotheses = hypotheses.generate(input, null, path).getOrThrow())
                else {
                    val refined = hypotheses.refine(input, draft, path).getOrThrow()
                    input.copy(drafts = input.drafts + (draft.id to refined))
                }
            } finally {
                if (path != null && input.generationProfile.requiresGuard) {
                    withContext(NonCancellable) { execution.afterGeneration(path) }
                }
            }
        }
        lock.withLock {
            check(current == input) { "Эксперимент изменён во время генерации. Текущие правки сохранены." }
            drafts.save(next)
            mutable.update { it.copy(step = Step.Hypotheses) }
        }
    }

    private suspend fun generateCriteria(action: SkillAction.GenerateCriteria) {
        check(!state.value.blocked) { "Сначала проверьте состояние рабочей папки." }
        profiles.prepare(Stage.Criteria)
        val input = current
        val path = if (input.project == ":unbound:") null else drafts.project(input).path
        val next = withContext(defaultDispatcher) {
            val folder = path ?: workspace.temporary()
            try {
                val generated = criteria.generate(input, folder, action.append).getOrThrow()
                rubric.applyGenerated(input, generated, action.append).getOrThrow()
            } finally {
                if (path == null) withContext(NonCancellable) { workspace.clean(folder) }
                if (path != null && input.criteriaProfile.requiresGuard) {
                    withContext(NonCancellable) { execution.afterGeneration(path) }
                }
            }
        }
        lock.withLock {
            check(current == input) { "Эксперимент изменён во время генерации. Текущие правки сохранены." }
            drafts.save(next)
        }
    }

    private suspend fun editRubric(action: SkillAction.Rubric) {
        val input = current
        val next = when (action) {
            is SkillAction.Rubric.Add -> rubric.add(input, action.draft)
            is SkillAction.Rubric.Update -> rubric.update(input, action.id, action.draft)
            is SkillAction.Rubric.Remove -> rubric.remove(input, action.id)
            is SkillAction.Rubric.SetWeight -> rubric.setWeight(input, action.id, action.weight)
        }.getOrThrow()
        if (next != input) drafts.save(next)
    }

    @Suppress("TooManyFunctions") // One owner keeps the run, its guard and its recovery together.
    private inner class Execution {

        suspend fun execute() {
            profiles.prepare(Stage.Execution)
            profiles.prepare(Stage.Assessment)
            val input = current
            check(input.prompt.isNotBlank() && !state.value.blocked)
            check(input.executionVariants.isNotEmpty()) {
                "Выберите гипотезу или включите прогон исходного окружения."
            }
            check(input.rubric.criteria.isNotEmpty()) { "Составьте критерии перед запуском." }
            check(input.rubric.criteria.all { it.levels.size in Criterion.MinLevels..Criterion.MaxLevels }) {
                "Проверьте уровни критериев перед запуском."
            }
            val path = drafts.project(input).path
            input.selected.forEach { workspace.validate(it.files) }
            for (stage in listOf(PromptStage.Execution, PromptStage.Evaluation)) {
                check(input.hasRunPrompt(stage)) {
                    "Заполните промпт «${stage.label}» во входных параметрах."
                }
            }
            val snapshot = prepareRun(input, path)
            currentCoroutineContext().ensureActive()
            guarded(snapshot, path, null) { folder ->
                mutable.update {
                    it.copy(blocked = true, run = snapshot, image = null, imageExecution = null, reportImages = null,
                        busy = Phase.Prepare.label)
                }
                val policy = snapshot.inputs.conflictPolicy
                workspace.prepare(
                    folder,
                    path,
                    snapshot.fingerprint,
                    transactional = policy != ConflictPolicy.Stop,
                    keep = policy == ConflictPolicy.ContinueAndKeep,
                )
                for (variant in input.executionVariants) {
                    for (number in 1..input.repeats) {
                        currentCoroutineContext().ensureActive()
                        val title = "${variant?.name ?: "Исходное окружение"} · Повтор $number"
                        mutable.update {
                            it.copy(busy = title, log = listOf(), activeEnvironment = variant?.id ?: "baseline",
                                activeRepeat = number, phase = Phase.Prepare, activity = listOf(),
                                liveArtifacts = null)
                        }
                        log(title)
                        val trial = workspace.variant(folder, variant?.files.orEmpty())
                        mutable.update { it.copy(phase = Phase.Execute) }
                        val result = withContext(defaultDispatcher) {
                            runner.execute(snapshot, trial, variant, number).getOrThrow()
                        }
                        mutable.update { it.copy(phase = Phase.Restore) }
                        agent.verifyRelease(snapshot.id)
                        workspace.recover(folder, path, snapshot.fingerprint, applied = false)
                        dao.verified(result.id)
                        refresh()
                    }
                }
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
                agent.verifyRelease(snapshot.id)
                workspace.forceRecover(guard.journal, path, snapshot.fingerprint)
                dao.release(snapshot.id)
                refresh()
            }
            mutable.update { it.copy(blocked = false) }
            workspace.clean(guard.journal)
        }

        suspend fun releaseProjectLock() = projectLock("Снятие блокировки", SkillAction.ReleaseProjectLock) {
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path)) { "Блокировка уже снята." }
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                agent.verifyRelease(guard.snapshot)
                dao.release(guard.snapshot)
                refresh()
            }
            mutable.update { it.copy(blocked = false) }
            workspace.clean(guard.journal)
        }

        suspend fun resumeEvaluation() = projectLock("Продолжение оценки", SkillAction.ResumeEvaluation) {
            val path = drafts.project(current).path
            val guard = checkNotNull(dao.guardFor(path)) { "Блокировка уже снята." }
            val snapshot = checkNotNull(dao.snapshot(guard.snapshot)) {
                "Снимок прерванного запуска недоступен."
            }
            val pending = checkNotNull(
                state.value.run?.results?.lastOrNull {
                    it.failure?.stage == ExecutionResult.Failure.Stage.Capture ||
                        it.failure?.stage == ExecutionResult.Failure.Stage.Evaluate
                },
            ) { "Нет остановленного исполнения для оценки." }
            check(pending.response.isNotBlank()) { "Ответ исполнителя не сохранён." }
            val files = snapshot.inputs.hypotheses.firstOrNull { it.id == pending.environment }?.files.orEmpty()
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                val trial = workspace.resume(guard.journal, path, files)
                val result = runner.resume(snapshot, trial, pending, pending.number).getOrThrow()
                trial.markRestore()
                agent.verifyRelease(snapshot.id)
                workspace.recover(guard.journal, path, snapshot.fingerprint, applied = false)
                dao.verified(result.id)
                dao.release(snapshot.id)
                refresh()
            }
            mutable.update { it.copy(blocked = false) }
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

        private suspend fun prepareRun(input: Experiment, path: String): ExecutionSnapshot =
            ExecutionSnapshot(input, workspace.fingerprint(path), rubric = input.rubric)

        private suspend fun guarded(
            snapshot: ExecutionSnapshot,
            path: String,
            variant: String?,
            operation: suspend (String) -> Unit,
        ) {
            val folder = workspace.temporary(path)
            var retained = false
            try {
                val kind = if (variant == null) "run" else "apply"
                workspace.exclusive(folder, path, snapshot.fingerprint, kind) {
                    withContext(NonCancellable) {
                        if (variant == null) dao.begin(snapshot, path, folder)
                        else dao.acquireApplication(path, snapshot, variant, folder)
                        retained = true
                        mutable.update { it.copy(blocked = true) }
                    }
                    var completed = false
                    try {
                        operation(folder)
                        completed = true
                    } finally {
                        withContext(NonCancellable) {
                            suspend fun finish(): Unit {
                                if (variant == null) agent.verifyRelease(snapshot.id)
                                val latest = checkNotNull(dao.currentRun(snapshot.inputs.id))
                                check(latest.id == snapshot.id)
                                val applied = variant != null && variant in latest.applied
                                workspace.recover(folder, path, snapshot.fingerprint, applied)
                                dao.release(snapshot.id)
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
                            refresh()
                            if (variant == null && state.value.run?.results?.isNotEmpty() == true) {
                                mutable.update { it.copy(step = Step.Comparison) }
                            }
                        }
                    }
                }
            } finally {
                if (!retained) withContext(NonCancellable) { workspace.clean(folder) }
            }
        }

        suspend fun afterGeneration(path: String) {
            if (dao.guardFor(path) != null) {
                mutable.update { it.copy(blocked = true) }
                refresh()
            }
        }

        private suspend fun refresh() {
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
                check(current == input && !state.value.blocked && state.value.busy == null) {
                    "Сначала проверьте состояние рабочей папки и эксперимента."
                }
                val variants = if (action.prompt == input.prompt) input.hypotheses else {
                    input.hypotheses.map { it.copy(selected = false) }
                }
                drafts.save(input.copy(prompt = action.prompt, hypotheses = variants))
                mutable.update { it.copy(step = Step.Queue, failure = null, retry = null) }
            }
        }

        suspend fun loadReportImages(id: String) = lock.withLock {
            val run = state.value.run ?: return@withLock
            if (run.results.none { it.id == id }) return@withLock
            if (state.value.reportImages?.execution == id) return@withLock
            val images = dao.reportImages(run.inputs.id, id)
            mutable.update {
                if (it.run?.id == run.id) it.copy(reportImages = SkillState.ReportImages(id, images)) else it
            }
        }

        suspend fun image(id: String?) {
            val value = id?.let {
                check(state.value.run?.results?.any { result -> result.id == id } == true)
                checkNotNull(agent.legacyImage(current.id, id)) {
                    "Снимок этого повтора недоступен."
                }
            }
            mutable.update { it.copy(image = value, imageExecution = id) }
        }

        suspend fun recoverWorkspace(path: String) {
            val guard = dao.guardFor(path)
            if (guard == null) return
            val snapshot = checkNotNull(dao.snapshot(guard.snapshot)) {
                "Снимок прерванного запуска недоступен. Проверьте проект."
            }
            workspace.exclusive(guard.journal, path, "", null) {
                check(dao.guardFor(path) == guard) { "Состояние папки изменилось. Повторите проверку." }
                when (guard.operation) {
                    "run", "generate" -> agent.verifyRelease(snapshot.id)
                }
                val applied = guard.operation.startsWith("apply:") &&
                    guard.operation.removePrefix("apply:") in snapshot.applied
                workspace.recover(guard.journal, path, snapshot.fingerprint, applied)
                dao.release(snapshot.id)
                refresh()
            }
            workspace.clean(guard.journal)
        }

        suspend fun checkWorkspace() {
            recoverWorkspace(drafts.project(current).path)
            mutable.update { it.copy(blocked = false) }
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
            guarded(snapshot, directory, variant.id) { folder ->
                val updated = withContext(defaultDispatcher) {
                    application.confirm(folder, directory, snapshot, result).getOrThrow()
                }
                withContext(NonCancellable) { drafts.save(updated, snapshot to result) }
            }
        }
    }
}

private val SkillState.idle: Boolean
    get() = busy == null && !settingsOpen && !projectSettingsOpen && loadingProfiles.isEmpty()

private fun settingsError(cause: Throwable): String {
    val message = cause.message?.takeIf(String::isNotBlank) ?: "Не удалось прочитать настройки проекта."
    return "$message Сохраните настройки заново через интерфейс."
}

private fun exclusionPath(root: String, raw: String): String {
    val value = raw.trim()
    check(value.isNotEmpty()) { "Выберите папку для исключения." }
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
    val portable = relative.joinToString("/") { it.toString() }
    check(portable != "AGENTS.md" && portable != "skills" && !portable.startsWith("skills/")) {
        "Нельзя исключить AGENTS.md или skills."
    }
    return portable
}

private fun SkillState.accepts(action: SkillAction): Boolean {
    val edit = action is SkillAction.Edit || action is SkillAction.SavePromptTemplate
    return idle || (busy == null && edit)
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
    is SkillAction.Generate -> ExecutionResult.Failure.Stage.Generation
    is SkillAction.GenerateCriteria -> ExecutionResult.Failure.Stage.Criteria
    SkillAction.Start -> ExecutionResult.Failure.Stage.Execute
    SkillAction.RestoreProject, SkillAction.ReleaseProjectLock -> ExecutionResult.Failure.Stage.Restore
    SkillAction.ResumeEvaluation -> ExecutionResult.Failure.Stage.Evaluate
    else -> ExecutionResult.Failure.Stage.Operation
}

private fun SkillAction.clearsFailure(): Boolean = when (this) {
    is SkillAction.Navigate, is SkillAction.ViewImage, is SkillAction.LoadReportImages -> false
    else -> true
}

private fun AgentDataSource.Settings.choices(requested: EngineProfile, bound: Boolean): SkillState.Choices {
    val profile = resolved(requested)
    val supportsMode = selectors.securityMode != null
    val modes = selectors.securityMode?.choices.orEmpty().filter { bound || it.id.isReadMode() }
    val warning = when {
        !supportsMode -> null
        profile.mode.isBlank() && modes.isEmpty() -> "Для настройки доступа выберите папку проекта."
        profile.mode.isBlank() -> "Выберите режим безопасности."
        profile.mode == "danger-full-access" -> "Полный доступ разрешает изменения за пределами папки проекта."
        profile.requiresGuard && profile.mode != "workspace-write" -> "Проверьте права выбранного режима."
        else -> null
    }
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
    )
}
