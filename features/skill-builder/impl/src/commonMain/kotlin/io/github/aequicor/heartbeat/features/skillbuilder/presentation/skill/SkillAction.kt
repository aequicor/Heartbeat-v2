package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage

public sealed interface SkillAction {

    public data class Breakpoint(
        val experiment: String,
        val environment: String? = null,
        val position: Int? = null,
        val enabled: Boolean,
    ) : SkillAction

    public data class Review(
        val execution: String,
        val decision: Decision,
        val selected: Set<String> = setOf(),
        val confirmed: Map<String, String>? = null,
    ) : SkillAction {
        public enum class Decision { Inspect, Retry, Evaluate, Skip, Edit, Keep, Restart }
    }

    public sealed interface Assistant : SkillAction {
        public data object Toggle : Assistant
        public data object Stop : Assistant
        public data class Send(
            val experiment: String,
            val text: String,
            val files: List<PromptAttachment> = listOf(),
        ) : Assistant
        public data class Approve(val id: String) : Assistant
        public data class Reject(val id: String) : Assistant
        public data class Edit(
            val id: String,
            val values: Map<String, String>,
            val excluded: Set<String>,
        ) : Assistant
    }

    public data class SelectVersion(val id: String, val version: Int) : SkillAction
    public data class RunVersion(val id: String, val version: Int) : SkillAction
    public data class PreviewVersion(val id: String, val version: Int) : SkillAction
    public data class ApplyVersion(val confirm: Boolean) : SkillAction
    public data class ConfirmCriteria(val confirm: Boolean) : SkillAction

    public data object IndexFiles : SkillAction
    public data object OpenSettings : SkillAction
    public data object CancelSettings : SkillAction
    public data object SaveSettings : SkillAction
    public data object OpenProjectSettings : SkillAction
    public data object CloseProjectSettings : SkillAction
    public data class AddProjectExclusion(
        val path: String,
        val scope: ProjectSettings.SnapshotScope,
    ) : SkillAction
    public data class RemoveProjectExclusion(val path: String) : SkillAction
    public data object SaveProjectSettings : SkillAction
    public data class Configure(
        val stage: SkillState.Stage,
        val selection: EngineProfile? = null,
    ) : SkillAction
    public sealed interface Folder : SkillAction {

        public data class Open(val directory: String, val name: String? = null) : Folder
        public data class Rename(val id: String, val name: String) : Folder
        public data class Archive(val id: String) : Folder
        public data class Restore(val id: String) : Folder
        public data class Delete(val id: String) : Folder
        public data object Cancel : Folder
        public data object Failed : Folder
    }

    public data object Load : SkillAction
    public data class Create(val project: String) : SkillAction
    public data class Select(val id: String) : SkillAction
    public data class Edit(val value: Experiment) : SkillAction
    public data class SavePromptTemplate(
        val stage: PromptStage,
        val name: String,
        val text: String,
    ) : SkillAction
    public data class SaveAgentWorkLayout(
        val expandedWidthDp: Float,
        val chatFraction: Float,
    ) : SkillAction
    public data class Draft(val experiment: String, val value: Hypothesis, val discard: Boolean = false) : SkillAction
    public data class ApproveDraftProposal(val experiment: String, val hypothesis: String) : SkillAction
    public data class RejectDraftProposal(val experiment: String, val hypothesis: String) : SkillAction
    public data class Commit(val experiment: String, val value: Hypothesis) : SkillAction
    public data class Navigate(val step: SkillState.Step, val execution: String? = null) : SkillAction
    public data class Generate(val draft: Hypothesis? = null) : SkillAction
    public data object Regenerate : SkillAction
    public data class SendDraft(val experiment: String, val value: Hypothesis) : SkillAction
    public data class StopDraft(val experiment: String, val hypothesis: String) : SkillAction
    public data class RefineResult(val execution: String, val automatic: Boolean) : SkillAction
    public data class GenerateCriteria(val append: Boolean = false) : SkillAction

    public sealed interface Rubric : SkillAction {

        public data class Add(val draft: CriterionDraft) : Rubric
        public data class Update(val id: String, val draft: CriterionDraft) : Rubric
        public data class Remove(val id: String) : Rubric
        public data class SetWeight(val id: String, val weight: Double) : Rubric
    }

    public data class CompleteAssessment(val execution: String) : SkillAction

    public data object Start : SkillAction
    public data object RunExperiment : SkillAction
    public data class TogglePreparationPath(val path: String) : SkillAction
    public data object ConfirmPreparation : SkillAction
    public data object CancelPreparation : SkillAction
    public data object Stop : SkillAction
    public data object Check : SkillAction
    public data object RestoreProject : SkillAction
    public data object ReleaseProjectLock : SkillAction
    public data object ResumeEvaluation : SkillAction
    public data class Reassess(val snapshot: String) : SkillAction
    public data object ResumeRun : SkillAction
    public data object CheckDelivery : SkillAction
    public data class ChangeConditions(
        val request: AgentRequest,
        val prompt: String,
    ) : SkillAction
    public data class Answer(
        val request: AgentRequest,
        val option: String,
        val values: Map<String, List<String>> = mapOf(),
    ) : SkillAction
    public data class ViewImage(val execution: String?) : SkillAction
    public data class LoadReportImages(val execution: String) : SkillAction
    public data class SaveReportIllustration(
        val execution: String,
        val name: String,
        val sourcePath: String?,
    ) : SkillAction
    public data class Apply(val snapshot: String, val result: String) : SkillAction
}
