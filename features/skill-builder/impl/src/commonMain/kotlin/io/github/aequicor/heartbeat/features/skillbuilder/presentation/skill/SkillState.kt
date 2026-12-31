package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.canResumeWith
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReportInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

public data class SkillState(
    val projects: List<Project> = listOf(),
    val experiments: List<Experiment> = listOf(),
    val archivedProjects: List<Project> = listOf(),
    val folderName: FolderName? = null,
    val current: Experiment? = null,
    val engines: Map<String, String> = mapOf(),
    val projectFiles: List<String>? = null,
    val before: Map<String, String?> = mapOf(),
    val writeEngine: String? = null,
    val choices: Map<Stage, Choices> = mapOf(),
    val settingsOpen: Boolean = false,
    val settingsReadOnly: Boolean = false,
    val loadingProfiles: Set<Stage> = setOf(),
    val profileErrors: Map<Stage, String> = mapOf(),
    val savingProfiles: Boolean = false,
    val profileSaveError: String? = null,
    val runningStage: Stage? = null,
    val run: ExecutionSnapshot? = null,
    val manualChanges: Map<String, String>? = null,
    val reviewConflict: String? = null,
    val earlierRuns: List<ExecutionSnapshot> = listOf(),
    val pendingCriteria: Experiment? = null,
    val versionPreview: VersionPreview? = null,
    val step: Step = Step.Inputs,
    val pinnedStep: Step? = null,
    val seriesRunning: Boolean = false,
    /** A new series is being started and has no snapshot yet; the previous one is not its results. */
    val seriesStarting: Boolean = false,
    val reviewingDrafts: Boolean = false,
    val activeEnvironment: String? = null,
    val activeRepeat: Int = 0,
    val activeVariant: Hypothesis? = null,
    val refinementPrompt: String? = null,
    val automaticEdit: AutomaticEdit? = null,
    val comparedResult: String? = null,
    val requestedResult: String? = null,
    val reviewEditor: Hypothesis? = null,
    val chats: Map<String, DraftChat> = mapOf(),
    val phase: Phase? = null,
    val busy: String? = null,
    val failure: ExecutionResult.Failure? = null,
    val retry: SkillAction? = null,
    internal val generationRetry: SkillAction? = null,
    val retainedWorktree: String? = null,
    val log: List<String> = listOf(),
    val activity: List<ExecutionResult.Activity> = listOf(),
    val subagents: List<Subagent> = listOf(),
    val liveArtifacts: ExecutionResult.Artifacts? = null,
    val deliveryMessage: String? = null,
    val deliveryUnknown: Boolean = false,
    val requests: List<AgentRequest> = listOf(),
    val requestReceipt: Pair<String, String>? = null,
    val image: String? = null,
    val imageExecution: String? = null,
    val reportImages: ReportImages? = null,
    val blocked: Boolean = false,
    val retainedPatchHash: String? = null,
    val promptLibrary: Map<PromptStage, Map<String, String>> = mapOf(),
    val agentWorkLayout: AgentWorkLayout = AgentWorkLayout(),
    val projectSettings: ProjectSettings = ProjectSettings(),
    val projectSettingsOpen: Boolean = false,
    val projectSettingsSaving: Boolean = false,
    val projectSettingsError: String? = null,
    val preparation: Preparation? = null,
    val seriesPreparation: SeriesPreparation? = null,
    val assistantOpen: Boolean = false,
    val assistant: AssistantChat = AssistantChat(),
) {

    public data class VersionPreview(
        val experiment: String,
        val revision: Long,
        val variant: Hypothesis,
        val fingerprint: String,
        val before: Map<String, String?>,
    )

    public val history: List<ExecutionSnapshot>
        get() = listOfNotNull(run) + earlierRuns.filter { it.id != run?.id && it.inputs.id == current?.id }

    public val executionCount: Int get() = history.sumOf { it.results.size }

    val configuring: Stage? get() = loadingProfiles.firstOrNull()

    public data class AssistantChat(
        val messages: List<AssistantMessage> = listOf(),
        val proposal: AssistantProposal? = null,
        val running: Boolean = false,
        val activity: List<ExecutionResult.Activity> = listOf(),
        val error: String? = null,
        val status: String? = null,
        val requests: List<AgentRequest> = listOf(),
        val receipt: Pair<String, String>? = null,
        val reports: Map<String, AssistantReport> = mapOf(),
        val unsent: AssistantMessage? = null,
        internal val pendingReset: String? = null,
    )

    /** Frozen source for a chat citation. Never resolves through the currently selected variant. */
    @Serializable
    public data class AssistantReport(
        val executionId: String,
        val label: String,
        val number: Int,
        val criteria: List<String>,
        val evidence: List<String>,
        val markdown: String,
        val quality: Double?,
    )

    @Serializable
    public data class AssistantMessage(
        val id: String = Uuid.random().toString(),
        val text: String,
        val user: Boolean = false,
        val files: List<PromptAttachment> = listOf(),
        val options: List<String> = listOf(),
        val rejected: Boolean = false,
        val activity: List<ExecutionResult.Activity> = listOf(),
        val reportId: String? = null,
        val reportIds: List<String> = listOf(),
        internal val appliedDiff: String = "",
    )

    @Serializable
    public data class AssistantProposal(
        val id: String,
        val changes: List<AssistantChange>,
        val summary: String,
        val evidence: String? = null,
        val clearsHistory: Boolean = false,
    )

    @Serializable
    public data class AssistantChange(
        val id: String,
        val title: String,
        val before: String,
        val after: String,
        val reason: String = "",
        val editable: Boolean = false,
        val action: Boolean = false,
        val editor: String = after,
    )

    public val canDiscussRunHypotheses: Boolean
        get() = seriesRunning && !current?.hypotheses.isNullOrEmpty()

    public val hasRunDrafts: Boolean
        get() = current?.let { input -> input.hypotheses.any { it.id in input.drafts } } == true

    public val reportMatchesInputs: Boolean get() = run?.matchesReportInputs(current) == true

    public val savedForNextRun: Boolean get() = run != null && current?.resumeSnapshotId == run.id

    val canSaveProfiles: Boolean
        get() = settingsOpen && !settingsReadOnly && busy == null && !savingProfiles &&
            loadingProfiles.isEmpty() && profileErrors.isEmpty() &&
            Stage.entries.all { choices[it]?.isReady == true } &&
            choices[Stage.Assistant]?.validSubagentEffort == true

    public data class AgentWorkLayout(
        val expandedWidthDp: Float = DefaultExpandedWidthDp,
        val chatFraction: Float = DefaultChatFraction,
    ) {

        public companion object {
            public const val DefaultExpandedWidthDp: Float = 1440f
            public const val DefaultChatFraction: Float = 0.60f
        }
    }

    /** A run-scoped view of the same draft and response used by the hypothesis editor. */
    public data class AutomaticEdit(
        val parent: Hypothesis,
        val feedback: String,
        val proposal: Hypothesis? = null,
    )

    public data class DraftChat(
        val experiment: String,
        val instruction: String,
        val running: Boolean = true,
        val events: List<ExecutionResult.Activity> = listOf(),
        val requests: List<AgentRequest> = listOf(),
        val receipt: Pair<String, String>? = null,
        val error: String? = null,
    )

    /** Candidate exclusions proposed by the preparation agent and awaiting operator confirmation. */
    public data class Preparation(
        val experiment: String,
        val candidates: List<String>,
        val selected: Set<String>,
        val next: Next = Next.Execute,
        val quickId: String? = null,
    ) {

        public enum class Next { Generate, Regenerate, Execute, Assistant }
    }

    /** Live shared preparation: project research performed once for every worker of the series being started. */
    public data class SeriesPreparation(val prompt: String)

    public val waiting: ExecutionResult?
        get() = run?.results?.lastOrNull()?.takeIf { it.review == ExecutionResult.Review.Waiting }

    public val editingResult: ExecutionResult?
        get() = run?.results?.lastOrNull()?.takeIf { it.review == ExecutionResult.Review.Editing }

    public val editedHypothesis: Hypothesis?
        get() = editingResult?.let { run?.variantFor(it) }

    public val canRestartRevision: Boolean
        get() {
            val previous = editedHypothesis ?: return false
            return current?.hypotheses.orEmpty().any {
                it.changesExecution(previous) && it.version > previous.version && it.parentVersion == previous.version
            }
        }

    public fun canCompleteAssessment(row: ExecutionResult): Boolean {
        val snapshot = run ?: return false
        return row.missingGrades && row in snapshot.results && snapshot.applied.isEmpty() && !blocked &&
            !seriesRunning && snapshot.canResumeWith(current) && row.levels.size == snapshot.rubric.criteria.size
    }

    public val queuePlan: Experiment?
        get() = run?.inputs?.takeIf {
            seriesRunning || savedForNextRun || waiting != null || editingResult != null ||
                !seriesStarting && it.quickHypothesisId != null && it.sameInputs(current)
        }

    public fun visibleRepeats(environment: String): Int? = run?.visibleRepeats(environment)

    public val recommendation: SeriesRecommendation?
        get() = if (busy == null && !blocked) run?.recommendation() else null

    /** An advisory result for the whole series. The selected cell and the apply confirmation are independent. */
    public data class SeriesRecommendation(
        val leader: ExecutionVersion?,
        val verdict: Verdict,
        val score: Double? = null,
        val gain: Double? = null,
        val gains: List<String> = listOf(),
        val concerns: List<String> = listOf(),
        val declines: List<String> = listOf(),
        val regressions: Int = 0,
        val passed: Int = 0,
        val excluded: Int = 0,
    ) {

        public enum class Verdict {
            Insufficient, Unconfirmed, Failed, Regressions, Decline, AlreadyApplied, CheckBaseline, KeepBaseline,
            Repeat, CheckTransfer, Review,
        }
    }

    public data class Continuation(val label: String, val action: SkillAction)

    public data class FolderName(val directory: String, val suggested: String, val error: String)

    public data class Project(val id: String, val name: String, val path: String)

    public data class ReportImages(
        val execution: String,
        val images: Map<String, String>?,
        val illustrations: Map<String, String> = mapOf(),
        val saving: Boolean = false,
        val error: String? = null,
    )

    public enum class Stage(val label: String) {
        Generation("Гипотезы"),
        Criteria("Критерии"),
        Preparation("Подготовка"),
        Execution("Исполнение"),
        Assessment("Оценка"),
        Assistant("Агент эксперимента");

        public fun profile(input: Experiment): EngineProfile = when (this) {
            Generation -> input.generationProfile
            Criteria -> input.criteriaProfile
            Preparation -> input.preparationProfile
            Execution -> input.executionProfile
            Assessment -> input.assessmentProfile
            Assistant -> input.assistantProfile
        }
    }

    public data class Choices(
        val profile: EngineProfile,
        val models: Map<String, String>,
        val efforts: Map<String, String>,
        val modes: Map<String, String> = mapOf(),
        val options: List<Option> = listOf(),
        val warning: String? = null,
        val supportsMode: Boolean = false,
        internal val supportsWrite: Boolean = false,
        val modelProviders: Map<String, String> = mapOf(),
    ) {

        public fun modelLabel(id: String): String? {
            val name = models[id] ?: return null
            return modelProviders[id]?.let { "$it · $name" } ?: name
        }

        val isReady: Boolean get() = !supportsMode || profile.mode.isNotBlank()

        val validSubagentEffort: Boolean get() = profile.subagentEffort.isBlank() || profile.subagentEffort in efforts
    }

    public data class Option(
        val id: String,
        val name: String,
        val description: String?,
        val choices: Map<String, String>,
        val toggle: Boolean,
    )

    public enum class Phase(val label: String) {
        Prepare("Подготовка окружения"),
        Execute("Исполнение задачи"),
        Evaluate("Оценка результатов"),
        Restore("Восстановление окружения"),
    }

    public enum class Step { Inputs, Hypotheses, Criteria, Queue, Comparison }
}

internal fun SkillState.autoStep(target: SkillState.Step): SkillState.Step = pinnedStep ?: target

internal fun SkillState.acceptsDraftChat(experiment: String): Boolean =
    busy != null && !settingsOpen && !projectSettingsOpen && current?.id == experiment

internal fun SkillState.accepts(action: SkillAction): Boolean = when {
    preparation != null -> action.isPreparationAction()
    seriesRunning -> when (action) {
        is SkillAction.Commit,
        is SkillAction.ApproveDraftProposal,
        is SkillAction.RejectDraftProposal -> true
        is SkillAction.Draft -> current?.hypotheses?.any { it.id == action.value.id } == true
        is SkillAction.Navigate, is SkillAction.ViewImage, is SkillAction.LoadReportImages,
        is SkillAction.SaveAgentWorkLayout -> true
        else -> false
    }
    busy == null && !settingsOpen && !projectSettingsOpen && loadingProfiles.isEmpty() -> true
    else -> when (action) {
        is SkillAction.Navigate, is SkillAction.ViewImage, is SkillAction.LoadReportImages,
        is SkillAction.Edit, is SkillAction.Draft, is SkillAction.Commit,
        is SkillAction.ApproveDraftProposal, is SkillAction.RejectDraftProposal,
        is SkillAction.Rubric, is SkillAction.SavePromptTemplate, is SkillAction.SaveAgentWorkLayout -> true
        else -> false
    }
}

private fun SkillAction.isPreparationAction() = when (this) {
    is SkillAction.TogglePreparationPath, SkillAction.ConfirmPreparation, SkillAction.CancelPreparation -> true
    else -> false
}
