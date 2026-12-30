package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.CriteriaInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExecutionInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.GenerationJournal
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.VerificationInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardRun
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AssistantLanguage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.GenerationPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.followSourcePrompt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.generationInputsAfterEdit
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isSeedDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.sameCriteria
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionEditsFrom
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val MaxAssistantEvents = 100
private const val MaxAssistantError = 600
private val DialogPhases = setOf(AssistantPhase, SubagentPhase)

/** One active turn per experiment. Only UI actions can enter approve(), never a model tool request. */
@Suppress("LongParameterList", "TooManyFunctions")
internal class AssistantCoordinator(
    private val mutable: MutableStateFlow<SkillState>,
    private val lock: Mutex,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val dao: ExperimentDataSource,
    private val workspace: WorkspaceDataSource,
    private val verification: VerificationInteractor,
    private val project: suspend (Experiment) -> String,
    private val prepare: suspend (
        AgentDataSource, Experiment, String?, Boolean, GenerationPreparation?,
    ) -> GenerationPreparation,
    private val control: suspend (WizardRun, String?, String?) -> Unit,
    private val refresh: suspend (Experiment) -> Unit,
    factory: (
        (List<AgentRequest>) -> Unit,
        (String) -> Unit,
        (ExecutionResult.Activity) -> Unit,
        (List<Subagent>) -> Unit,
    ) -> AgentDataSource,
) {
    private val state get() = mutable.value
    private val chat get() = state.assistant
    private var thread = AssistantThread()
    val hasPendingGeneration: Boolean get() = thread.generation != null

    @Volatile
    private var turn: Job? = null

    private val delegation = AssistantDelegation(::activity, ::requests) { incoming, progress ->
        factory(incoming, {}, progress, {})
    }
    private val client by lazy { factory(::requests, {}, ::activity, {}) }
    private val journal = GenerationJournal(dao, workspace)
    private val hypotheses by lazy { HypothesisInteractor(client, workspace, ExperimentInteractor()) }
    private val trials by lazy {
        val runner = ExecutionInteractor(
            dao, client, workspace, verification,
            ExecutionInteractor.Events(
                activity = { chat.activity },
                onMissing = { ids ->
                    status(if (ids.isEmpty()) "Уточнение регрессий" else "Дополнительная оценка критериев")
                },
            ),
        ) { number -> status("Оценка · повтор $number") }
        AssistantTrials(dao, workspace, client, runner, hypotheses, ::status, dispatcher)
    }
    private val tools by lazy {
        AssistantTools(dao, workspace, client, hypotheses, CriteriaInteractor(client, journal),
            trials, { state }, project, prepare, ::status, delegation,
            onGenerated = { plan -> save(plan.base.id, thread.copy(generation = null, pending = plan)) },
            checkpoint = { saved -> save(saved.base.id, thread.copy(generation = saved)) },
        )
    }

    private fun update(fn: (AssistantChat) -> AssistantChat) {
        mutable.update { it.copy(assistant = fn(it.assistant)) }
    }

    private fun requests(entries: List<AgentRequest>) {
        val receipt = entries.singleOrNull()?.takeIf { it.acknowledged }
        update {
            if (receipt == null) it.copy(requests = entries)
            else it.copy(receipt = receipt.session to receipt.id)
        }
    }

    private fun activity(event: ExecutionResult.Activity) {
        if (!chat.running || !event.shown()) return
        val title = when (event.kind) {
            "message" -> AssistantLanguage.display(event.title, streaming = event.status == "running")
            "reasoning" -> event.title
            else -> AssistantLanguage.activity(event.title)
        }
        val safe = event.copy(title = title.redactSecrets(), detail = event.detail.redactSecrets())
        update { view ->
            val index = view.activity.indexOfFirst { it.id == event.id }
            val rows = if (index >= 0 && event.subagent != null) {
                view.activity.toMutableList().apply { this[index] = safe }
            } else (view.activity.filterNot { it.id == event.id } + safe).takeLast(MaxAssistantEvents)
            view.copy(activity = rows)
        }
    }

    /** The dialog agents' thoughts are part of their work; other agents keep theirs in their own feeds. */
    private fun ExecutionResult.Activity.shown(): Boolean = when (kind) {
        "prompt" -> false
        "message" -> phase == AssistantPhase
        "reasoning" -> phase in DialogPhases
        else -> true
    }

    private fun status(message: String) {
        update { it.copy(status = message) }
        activity(ExecutionResult.Activity(Uuid.random().toString(), "Мастер", "tool", message))
    }

    suspend fun load(input: Experiment, run: ExecutionSnapshot?): AssistantChat {
        val saved = dao.readAssistant(input.id)
        val original = if (saved == null) AssistantThread() else Json.decodeFromString<AssistantThread>(saved)
        thread = original.restoreSources(input.id, run).restoreLanguage().recoverUnansweredFiles()
        val plan = thread.pending
        if (plan != null && committed(plan, input, run)) {
            val published = run.takeIf { plan.reply.run == WizardRun.Publish }
            val text = if (published == null) "Изменения применены." else "Изменения приняты. Отчёт сохранён."
            thread = thread.complete(AssistantMessage(text = text), published)
        }
        if (thread != original) dao.saveAssistant(input.id, Json.encodeToString(thread))
        return AssistantChat(
            messages = thread.visibleMessages, proposal = thread.pending?.view,
            reports = thread.reports, unsent = thread.unsent,
        )
    }

    private fun committed(plan: AssistantPlan, input: Experiment, run: ExecutionSnapshot?): Boolean {
        val draft = plan.reply.draft
        val changesProfile = plan.base.assistant != draft.assistant
        val changesPoints = plan.base.breakpoints != draft.breakpoints
        val sameRevision = plan.base.sameInputs(draft) && plan.reply.run == WizardRun.None &&
            (changesProfile xor changesPoints)
        val updated = input.revision == plan.base.revision + if (sameRevision) 0 else 1
        val sameVersion = when (plan.reply.run) {
            WizardRun.None -> plan.runId == run?.id &&
                input.sameProposalInputs(draft.copy(revision = input.revision))
            WizardRun.Publish -> run != null && run.id == plan.trialId
            else -> false
        }
        val applied = plan.reply.applyResult
        val installed = applied == null || run != null && applied in run.appliedResults
        return updated && sameVersion && installed
    }

    suspend fun clearReports(id: String) {
        save(id, thread.withoutReports())
    }

    private fun AssistantThread.withoutReports(): AssistantThread = copy(
        reports = mapOf(), pending = null, discussion = null, generation = null,
        messages = messages.map { it.copy(reportId = null, reportIds = listOf()) },
    )

    private suspend fun save(id: String, value: AssistantThread) {
        check(state.current?.id == id) { "Эксперимент изменился." }
        withContext(NonCancellable) {
            dao.saveAssistant(id, Json.encodeToString(value))
            thread = value
            update {
                it.copy(
                    messages = if (it.running && value.generation != null) it.messages else value.visibleMessages,
                    proposal = value.pending?.view,
                    reports = value.reports, unsent = value.unsent,
                )
            }
        }
    }

    suspend fun answer(action: SkillAction.Answer) {
        val owner = delegation.owner(action.request) ?: client
        if (action.request in chat.requests) owner.answer(action.request, action.option, action.values)
    }

    suspend fun handles(action: SkillAction): Boolean = when {
        chat.pendingReset != null -> {
            if (action is SkillAction.ConfirmCriteria) confirmReset(action.confirm)
            true
        }
        action is Assistant && state.pendingCriteria != null -> true
        action is Assistant -> {
            if (state.preparation == null || action == Assistant.Toggle || action == Assistant.Stop) dispatch(action)
            else update { it.copy(error = "Подтвердите или отмените подготовку эксперимента.") }
            true
        }
        action is SkillAction.Answer && action.request in chat.requests -> {
            answer(action)
            true
        }
        else -> chat.running && !action.allowedDuringDiscussion()
    }

    private fun SkillAction.allowedDuringDiscussion() = when (this) {
        is SkillAction.Answer, is SkillAction.Navigate, SkillAction.Stop,
        is SkillAction.LoadReportImages, is SkillAction.ViewImage,
        SkillAction.ConfirmPreparation, SkillAction.CancelPreparation, is SkillAction.TogglePreparationPath -> true
        else -> false
    }

    private suspend fun confirmReset(confirmed: Boolean) {
        val id = chat.pendingReset ?: return
        mutable.update { it.copy(pendingCriteria = null, assistant = it.assistant.copy(pendingReset = null)) }
        if (confirmed) work(Assistant.Approve(id), resetConfirmed = true)
    }

    private fun requestReset(id: String): Boolean {
        val plan = thread.pending ?: return false
        val publishing = plan.reply.run == WizardRun.Start || plan.reply.run == WizardRun.Publish
        val clearsHistory = plan.view.clearsHistory && state.history.isNotEmpty()
        return if (plan.view.id == id && clearsHistory && publishing) {
            mutable.update {
                it.copy(pendingCriteria = plan.reply.draft, assistant = it.assistant.copy(pendingReset = id))
            }
            true
        } else false
    }

    private suspend fun dispatch(action: Assistant) {
        when (action) {
            Assistant.Toggle -> mutable.update { it.copy(assistantOpen = !it.assistantOpen) }
            Assistant.Stop -> turn?.cancel()
            else -> work(action)
        }
    }

    private fun canStart(action: Assistant, input: Experiment): Boolean {
        val settings = state.settingsOpen || state.projectSettingsOpen || state.loadingProfiles.isNotEmpty()
        val occupied = (state.busy != null || state.blocked) && !state.seriesRunning
        val blocked = occupied && action !is Assistant.Reject
        val invalid = if (action is Assistant.Send) {
            input.id != action.experiment || action.text.isBlank() && action.files.isEmpty()
        } else false
        val ready = !chat.running && !settings
        return ready && !blocked && !invalid
    }

    private suspend fun work(action: Assistant, resetConfirmed: Boolean = false) = coroutineScope {
        val job = lock.withLock {
            val input = state.current ?: return@coroutineScope
            if (!canStart(action, input)) return@coroutineScope
            if (!resetConfirmed && action is Assistant.Approve && requestReset(action.id)) return@coroutineScope
            update { it.copy(running = true, error = null, status = "Готовлю ответ…", activity = listOf()) }
            launch(dispatcher, start = CoroutineStart.LAZY) {
                runCatching { handle(input, action) }.onFailure { cause ->
                    if (cause !is Exception) throw cause
                    val text = if (cause is CancellationException) "Работа агента остановлена."
                    else cause.message?.redactSecrets()?.take(MaxAssistantError) ?: "Не удалось выполнить действие."
                    update { it.copy(error = text) }
                }
            }.also { turn = it }
        }
        val lifetime = scope.coroutineContext.job.invokeOnCompletion { job.cancel() }
        try {
            job.start()
            job.join()
        } finally {
            lifetime.dispose()
            withContext(NonCancellable) {
                job.join()
                turn = null
                update {
                    it.copy(running = false, requests = listOf(), activity = listOf(),
                        status = null, messages = thread.visibleMessages)
                }
            }
        }
    }

    private suspend fun handle(input: Experiment, action: Assistant) {
        if (action !is Assistant.Reject) thread = thread.withCurrentProfile(input)
        val pending = thread.pending
        if (action is Assistant.Reject) {
            if (pending?.view?.id != action.id) return
            save(input.id, thread.reject(pending))
            if (pending.trialId != null) dao.discardTrial(pending.trialId)
            return
        }
        if (pending != null) {
            check(input.sameProposalInputs(pending.base) && state.run?.id == pending.runId) {
                "Эксперимент изменился. Отклоните устаревшее предложение и повторите запрос."
            }
        }
        try {
            when (action) {
                is Assistant.Send -> send(input, action)
                is Assistant.Approve -> if (pending?.view?.id == action.id) approve(input, pending)
                is Assistant.Edit -> if (pending?.view?.id == action.id) edit(input, pending, action)
                else -> Unit
            }
        } finally {
            withContext(NonCancellable) { checkRecovery(input) }
        }
    }

    private suspend fun checkRecovery(input: Experiment) {
        if (input.project != ":unbound:" && !state.seriesRunning && state.current?.id == input.id) {
            val path = state.projects.firstOrNull { it.id == input.project }?.path
            if (path != null && dao.guardFor(path) != null) {
                mutable.update { it.copy(blocked = true, retry = SkillAction.Check) }
                update { it.copy(error = "Восстановление не подтверждено. Проверьте рабочую папку.") }
            }
        }
    }

    private suspend fun edit(input: Experiment, pending: AssistantPlan, action: Assistant.Edit) {
        val edited = AssistantDiff.edit(pending, action)
        val previous = pending.trialId?.let { dao.trial(it) }
        val files = thread.context.flatMap { it.files }
        val next = tools.plan(input, edited, previous, pending.firstMessage, files)
        save(input.id, thread.copy(pending = next))
        if (next.trialId == null && previous != null) dao.discardTrial(previous.id)
    }

    private suspend fun send(input: Experiment, action: Assistant.Send) {
        val request = AssistantMessage(text = action.text.trim(), user = true, files = action.files)
        if (thread.generation != null && request.files.isEmpty() &&
            request.text == AssistantThread.Generation.Resume
        ) {
            respond(input, request)
            return
        }
        val setup = AssistantSetup.next(thread.setup, request.text)
        save(input.id, thread.copy(
            messages = thread.messages + request, unsent = null, generation = null, setup = setup,
        ))
        try {
            respond(input, request)
        } finally {
            val children = chat.activity.filter { it.subagent != null }
            if (children.isNotEmpty() && thread.messages.lastOrNull()?.id == request.id) {
                val saved = request.copy(activity = children)
                save(input.id, thread.copy(messages = thread.messages.dropLast(1) + saved))
            }
            if (request.files.isNotEmpty() && thread.messages.lastOrNull()?.id == request.id) {
                save(input.id, thread.recoverUnansweredFiles())
            }
        }
    }

    private suspend fun respond(input: Experiment, request: AssistantMessage) {
        val outcome = thread.generation?.let { tools.resumeGeneration(input, thread, it) }
            ?: tools.respond(input, thread, request)
        currentCoroutineContext().ensureActive()
        check(state.current?.sameProposalInputs(input) == true) { "Настройки изменились во время ответа." }
        val events = chat.activity.filterNot { it.kind == "message" || it.kind == "connection" }
        val answer = outcome.answer.copy(activity = events)
        val prior = thread.pending?.trialId ?: thread.discussion?.trialId
        val next = thread.copy(
            messages = thread.messages + answer, pending = outcome.plan, discussion = outcome.discussion,
            generation = null,
            setup = thread.setup.takeIf { outcome.plan != null || outcome.discussion != null || '?' in answer.text },
            reports = thread.reports + outcome.reports,
        )
        save(input.id, next)
        val retained = outcome.plan?.trialId ?: outcome.discussion?.trialId
        if (prior != null && prior != retained) dao.discardTrial(prior)
    }

    private suspend fun approve(base: Experiment, plan: AssistantPlan) {
        status("Проверяю подтверждённые изменения")
        val reply = plan.reply
        tools.profiles.validate(base, reply.draft)
        val original = dao.list().single { it.id == base.id }
        check(original == base && dao.currentRun(base.id)?.id == plan.runId) {
            "Эксперимент изменился. Обновите предложение."
        }
        val changed = base.followSourcePromptForDraft(reply.draft).versionEditsFrom(base)
        val reset = !base.rubric.sameCriteria(changed.rubric)
        check(!reset || plan.view.clearsHistory) { "Подтвердите изменение критериев заново." }
        check(changed.hypotheses.map { it.id }.containsAll(
            base.hypotheses.filter { it.id in base.drafts || it.id in base.proposals }.map { it.id },
        )) { "Сначала завершите открытые черновики." }
        applyApproved(base, changed, plan)
        withContext(NonCancellable) {
            val latest = dao.list().single { it.id == base.id }
            refresh(latest)
            val text = when (reply.run) {
                WizardRun.Start, WizardRun.Publish -> "Изменения приняты. Отчёт сохранён."
                WizardRun.Stop -> "Серия остановлена."
                else -> "Изменения применены."
            }
            val published = state.run.takeIf { reply.run == WizardRun.Start || reply.run == WizardRun.Publish }
            val confirmation = AssistantMessage(text = text, activity = chat.activity)
            val retained = if (reset) thread.withoutReports().copy(pending = thread.pending) else thread
            save(base.id, retained.complete(confirmation, published))
        }
    }

    private suspend fun applyApproved(base: Experiment, changed: Experiment, plan: AssistantPlan) {
        val reply = plan.reply
        when (reply.run) {
            WizardRun.Start -> {
                val savesVersion = changed.hypotheses.any { next ->
                    base.hypotheses.none { it.id == next.id && it.version == next.version }
                }
                if (savesVersion) startSavedVersion(changed, plan) else acceptSeries(changed, plan)
            }
            WizardRun.Publish -> acceptSeries(changed, plan)
            WizardRun.None -> {
                if (reply.applyResult != null) {
                    control(reply.run, plan.runId, reply.applyResult)
                } else if (changed.sameInputs(base) && changed.assistant == base.assistant) {
                    check(changed.breakpoints != base.breakpoints) { "Предложение не содержит изменений." }
                    withContext(NonCancellable) { dao.saveDrafts(base.copy(breakpoints = changed.breakpoints)) }
                } else if (changed.sameInputs(base) && changed.breakpoints == base.breakpoints) {
                    check(changed.assistant != base.assistant) { "Предложение не содержит изменений." }
                    withContext(NonCancellable) { dao.saveAssistantProfile(base, checkNotNull(changed.assistant)) }
                } else {
                    withContext(NonCancellable) { dao.save(changed.copy(revision = base.revision + 1)) }
                }
            }
            else -> control(reply.run, plan.runId, null)
        }
    }

    private fun Experiment.followSourcePromptForDraft(candidate: Experiment): Experiment {
        val retained = candidate.copy(drafts = drafts, proposals = proposals)
            .followSourcePrompt(prompt).applyThroughSettings(this)
        return candidate.copy(
            drafts = retained.drafts.filterValues { !retained.isSeedDraft(it) || candidate.hypotheses.isEmpty() },
            proposals = retained.proposals,
            generationInputs = candidate.generationInputsAfterEdit(this),
        )
    }

    /** Commit the approved edit before execution. A failed run can be retried without another version. */
    private suspend fun startSavedVersion(changed: Experiment, plan: AssistantPlan) {
        val saved = changed.copy(revision = changed.revision + 1)
        val reply = plan.reply.copy(draft = saved.forSnapshot())
        val pending = withContext(NonCancellable) {
            dao.save(saved)
            refresh(saved)
            val retained = if (plan.view.clearsHistory) thread.withoutReports() else thread
            val receipt = AssistantMessage(text = "Версия сохранена.", appliedDiff = plan.view.appliedDiff())
            val remaining = plan.copy(
                base = saved.forSnapshot(), reply = reply, runId = state.run?.id,
                firstMessage = retained.messages.size,
                view = AssistantDiff.review(saved, reply, plan.skipped, null),
            )
            save(saved.id, retained.copy(messages = retained.messages + receipt, pending = remaining))
            remaining
        }
        acceptSeries(saved, pending)
    }

    private suspend fun acceptSeries(changed: Experiment, plan: AssistantPlan) {
        val path = project(changed)
        check(changed.runInWorktree || workspace.executionFingerprint(path, plan.fingerprint) == plan.fingerprint) {
            "Файлы проекта изменились после просмотра. Подготовьте предложение заново."
        }
        val trial = if (plan.reply.run == WizardRun.Publish) {
            checkNotNull(plan.trialId?.let { dao.trial(it) }) { "Проба устарела. Повторите проверку." }
        } else {
            val completed = tools.run(changed, plan.skipped)
            // A publication error must not cause a second charged execution on retry.
            val ready = plan.reply.copy(run = WizardRun.Publish)
            val updated = plan.copy(
                trialId = completed.id, reply = ready,
                view = AssistantDiff.review(plan.base, ready, plan.skipped, completed),
            )
            save(changed.id, thread.copy(pending = updated))
            completed
        }
        status("Сохраняю проверенные результаты")
        currentCoroutineContext().ensureActive()
        trials.publish(changed, path, trial, plan.reply.applyResult)
    }
}
