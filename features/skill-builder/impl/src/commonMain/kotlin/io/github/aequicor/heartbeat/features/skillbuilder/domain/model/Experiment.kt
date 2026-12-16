package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonIgnoreUnknownKeys

// Older experiments and frozen inputs may contain retired preferences.
@OptIn(ExperimentalSerializationApi::class)
@JsonIgnoreUnknownKeys
@Serializable
public data class Experiment(
    val project: String,
    val id: String = Uuid.random().toString(),
    val name: String = "Новый эксперимент",
    val revision: Long = 0,
    val rules: String = "",
    val executorRules: String = "",
    val evaluatorRules: String = "",
    val prompt: String = "",
    val expected: String = "",
    val limit: Int = 2,
    // Persist even the default. Older records omit this field when there were two repeats.
    @EncodeDefault
    val repeats: Int = 1,
    // A previously authorised copy is not permission to change the selected project.
    @kotlinx.serialization.SerialName("writeInCopy")
    private val legacyCopyPermission: Boolean = false,
    val writeInProject: Boolean = false,
    val skipBaseline: Boolean = false,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.Stop,
    val platform: String = "",
    val engine: String = "",
    val model: String = "",
    val effort: String = "",
    val generation: EngineProfile? = null,
    // The evaluation agent is independent from the executor. Legacy experiments reuse the execution profile.
    val assessment: EngineProfile? = null,
    val rubric: Rubric = Rubric(),
    val criteriaLimit: Int = 12,
    // The criteria agent is independent. Legacy experiments reuse the hypotheses profile.
    val criteriaAgent: EngineProfile? = null,
    val hypotheses: List<Hypothesis> = listOf(),
    val drafts: Map<String, Hypothesis> = mapOf(),
    val deferred: Set<String> = setOf(),
    val attachments: Map<String, String> = mapOf(),
    val executorDetails: Details = Details(),
    val evaluatorDetails: Details = Details(),
    val executionMode: String = "",
    val executionOptions: Map<String, String> = mapOf(),
    val templates: PromptTemplates? = null,
    val hypothesisDetails: Details = Details(),
    val criteriaDetails: Details = Details(),
    val promptDetails: Details = Details(attachments, deferred),
    val expectedDetails: Details = Details(),
    val verificationPlan: VerificationPlan = VerificationPlan(),
    val examples: String = "",
    val taskChecks: List<TaskCheck> = listOf(),
    val transferId: String? = null,
    val transferRevision: Long? = null,
    val throughHypothesesEnabled: Boolean = true,
    val throughRepeatLimit: Int = Hypothesis.DefaultThroughRepeatLimit,
    // Only a confirmation during this specific run may advance the editable revision without invalidating resume.
    internal val resumeSnapshotId: String? = null,
) {

    @Serializable
    public data class Details(
        val attachments: Map<String, String> = mapOf(),
        val deferred: Set<String> = setOf(),
    )

    val executionProfile: EngineProfile
        get() = EngineProfile(
            engine, model, effort,
            mode = executionMode.ifBlank { if (writeInProject) "workspace-write" else "" },
            options = executionOptions,
        )

    // Legacy generation inherits model choices but never execution permissions.
    val generationProfile: EngineProfile get() = generation ?: EngineProfile(engine, model, effort)

    /** A dedicated evaluation agent. Legacy experiments evaluate with the execution profile. */
    val assessmentProfile: EngineProfile get() = assessment ?: executionProfile

    /** A dedicated criteria agent. Legacy experiments compose criteria with the hypotheses profile. */
    val criteriaProfile: EngineProfile get() = criteriaAgent ?: generationProfile

    val remainingCriteria: Int
        get() = (criteriaLimit - rubric.criteria.size).coerceAtLeast(0)

    /** The evaluator's write access. Legacy experiments follow the execution profile. */
    val assessmentWrites: Boolean get() = assessmentProfile.requiresGuard

    public fun withExecution(profile: EngineProfile): Experiment = copy(
        engine = profile.engine,
        model = profile.model,
        effort = profile.effort,
        generation = generationProfile,
        executionMode = profile.mode,
        executionOptions = profile.options,
        writeInProject = profile.requiresGuard,
    )

    public fun withAssessment(profile: EngineProfile): Experiment = copy(assessment = profile)

    public fun withCriteriaProfile(profile: EngineProfile): Experiment = copy(criteriaAgent = profile)

    internal fun forGeneration(): Experiment = withExecution(generationProfile)

    /** Authoring sessions read the execution profile, so the criteria role is applied for one call. */
    internal fun forCriteria(): Experiment = withExecution(criteriaProfile)

    public fun detailsFor(stage: PromptStage): Details = when (stage) {
        PromptStage.Hypotheses -> hypothesisDetails
        PromptStage.Criteria -> criteriaDetails
        PromptStage.Execution -> executorDetails
        PromptStage.Evaluation -> evaluatorDetails
    }

    public fun withDetails(stage: PromptStage, details: Details): Experiment {
        // Freeze the visible source before adding files so legacy defaults cannot insert an attachment token.
        val visible = if (templates == null && details.attachments.isNotEmpty()) prompts else templates
        return when (stage) {
            PromptStage.Hypotheses -> copy(hypothesisDetails = details, templates = visible)
            PromptStage.Criteria -> copy(criteriaDetails = details, templates = visible)
            PromptStage.Execution -> copy(executorDetails = details, templates = visible)
            PromptStage.Evaluation -> copy(evaluatorDetails = details, templates = visible)
        }
    }

    public fun forRole(evaluating: Boolean): Experiment {
        if (!evaluating) return forStage(PromptStage.Execution)
        val evaluation = forStage(PromptStage.Evaluation)
        // The evaluator keeps its own engine, model, effort and access while sharing the frozen run.
        return evaluation.withExecution(evaluation.assessmentProfile)
    }

    /** Only unchanged pre-v3 files keep their legacy binding to the stage attachment placeholder. */
    public fun withPromptDetails(details: Details): Experiment {
        val legacy = attachments.filter { (name, content) ->
            details.attachments[name] == content && (name in deferred) == (name in details.deferred)
        }
        return copy(promptDetails = details, attachments = legacy, deferred = deferred.intersect(legacy.keys))
    }

    public fun forStage(stage: PromptStage): Experiment {
        val transport = if (stage == PromptStage.Execution) {
            mapOf(PromptAttachments.Prompt to promptDetails).transport()
        } else stageAttachments(stage).transport()
        return copy(
            attachments = transport.attachments,
            deferred = transport.deferred,
            executorDetails = Details(),
            evaluatorDetails = Details(),
            hypothesisDetails = Details(),
            criteriaDetails = Details(),
            promptDetails = Details(),
            expectedDetails = Details(),
        )
    }

    val selected: List<Hypothesis> get() = hypotheses.filter { it.selected }

    /** Unconfirmed conversations never invalidate a repeat or become part of its execution settings. */
    public fun sameInputs(other: Experiment?): Boolean = other != null && forSnapshot() == other.forSnapshot()

    /** Legacy cards may also contain an unsent message outside the drafts map. */
    internal fun forSnapshot(): Experiment {
        val hasMessages = hypotheses.any { it.draft != null }
        if (drafts.isEmpty() && !hasMessages && resumeSnapshotId == null) return this
        return copy(
            resumeSnapshotId = null,
            drafts = emptyMap(),
            hypotheses = if (hasMessages) hypotheses.map { it.copy(draft = null) } else hypotheses,
        )
    }

    val defaultThroughRepeatLimit: Int? get() = throughRepeatLimit.takeIf { throughHypothesesEnabled }

    val hasThroughHypotheses: Boolean get() = selected.any { it.throughRepeatLimit != null }

    val remainingGeneration: Int get() = (limit - hypotheses.count { it.generatedByAgent }).coerceAtLeast(0)

    val executionVariants: List<Hypothesis?>
        get() = buildList {
            if (!skipBaseline) add(null)
            addAll(selected)
        }

    val total: Int get() = executionVariants.size * repeats

    public fun render(
        stage: PromptStage,
        context: PromptContext = PromptContext(),
        preview: Boolean = false,
    ): PromptMessage = if (stage == PromptStage.Execution) {
        taskMessage(context.variant, preview)
    } else renderPrompt(stage, context, preview)

    // Resolve the editable source without rewriting stored templates or frozen snapshots.
    public val prompts: PromptTemplates
        get() = templates?.withCurrentHypothesesDefault() ?: PromptTemplates.defaults(this)

    public companion object {

        public const val MaxCriteria: Int = 50

        internal fun fresh(project: String, engine: String, previous: Experiment? = null): Experiment {
            val defaults = Experiment(project, engine = engine)
            val input = if (previous == null || previous.project != project) defaults else defaults.copy(
                limit = previous.limit,
                criteriaLimit = previous.criteriaLimit,
                repeats = previous.repeats,
                skipBaseline = previous.skipBaseline,
                conflictPolicy = previous.conflictPolicy,
                // Only the three editable instructions carry over. Execution uses the new task or its variant.
                templates = previous.prompts.copy(execution = ""),
                throughHypothesesEnabled = previous.throughHypothesesEnabled,
                throughRepeatLimit = previous.throughRepeatLimit,
            )
            val manual = input.newHypothesis("Ручная гипотеза")
            return input.copy(drafts = mapOf(manual.id to manual))
        }
    }
}

public fun Experiment.newHypothesis(name: String = ""): Hypothesis =
    Hypothesis(name, prompt, throughRepeatLimit = defaultThroughRepeatLimit)

/** Individual card overrides survive unrelated edits, including changes to the ordinary repeat count. */
public fun Experiment.applyThroughSettings(previous: Experiment): Experiment {
    if (throughHypothesesEnabled == previous.throughHypothesesEnabled &&
        throughRepeatLimit == previous.throughRepeatLimit
    ) return this
    val limit = defaultThroughRepeatLimit
    return copy(
        hypotheses = hypotheses.map { it.copy(throughRepeatLimit = limit) },
        drafts = drafts.mapValues { it.value.copy(throughRepeatLimit = limit) },
    )
}

/** File-only hypotheses follow edits to the source task. An explicit rewrite belongs to its own variant. */
internal fun Experiment.followSourcePrompt(previous: String): Experiment {
    if (previous == prompt) return this
    val next = prompt
    fun Hypothesis.follow(): Hypothesis = if (prompt == previous) copy(prompt = next) else this
    return copy(hypotheses = hypotheses.map { it.follow() }, drafts = drafts.mapValues { it.value.follow() })
}

/** Drop retired per-run settings before starting a new series, preserving historic frozen snapshots. */
internal fun Experiment.forOriginalTask(): Experiment = copy(
    executorRules = "",
    executorDetails = Experiment.Details(),
    templates = templates?.copy(execution = ""),
    verificationPlan = VerificationPlan(),
)
