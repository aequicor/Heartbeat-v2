package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonIgnoreUnknownKeys
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val FingerprintOffset = 14695981039346656037uL
private const val FingerprintPrime = 1099511628211uL
private const val FingerprintRadix = 16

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
    /** Maximum number of variants returned by one generation, independent of the saved cards. */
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
    // The preparation agent is independent. Legacy experiments reuse the hypotheses profile.
    val preparation: EngineProfile? = null,
    val hypotheses: List<Hypothesis> = listOf(),
    val drafts: Map<String, Hypothesis> = mapOf(),
    val proposals: Map<String, Hypothesis> = emptyMap(),
    val deferred: Set<String> = setOf(),
    val attachments: Map<String, String> = mapOf(),
    val executorDetails: Details = Details(),
    val evaluatorDetails: Details = Details(),
    val executionMode: String = "",
    val executionOptions: Map<String, String> = mapOf(),
    val templates: PromptTemplates? = null,
    val hypothesisDetails: Details = Details(),
    val criteriaDetails: Details = Details(),
    val preparationDetails: Details = Details(),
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
    val generationInputs: String? = null,
    /** Only populated by publication on a frozen report. Its actual run still excludes these cards. */
    internal val restoreSelection: Set<String> = setOf(),
    /** Side chat only. Experiments saved before this role existed used the hypotheses agent. */
    val assistant: EngineProfile? = null,
) {

    @Serializable
    public data class Details(
        val attachments: Map<String, String> = mapOf(),
        val deferred: Set<String> = setOf(),
        val files: List<PromptAttachment> = listOf(),
    )

    val executionProfile: EngineProfile
        get() = EngineProfile(
            engine, model, effort,
            mode = executionMode.ifBlank { if (writeInProject) "workspace-write" else "" },
            options = executionOptions,
        )

    // Legacy generation inherits model choices but never execution permissions.
    val generationProfile: EngineProfile get() = generation ?: EngineProfile(engine, model, effort)

    val assistantProfile: EngineProfile get() = assistant ?: generationProfile

    /** A dedicated evaluation agent. Legacy experiments evaluate with the execution profile. */
    val assessmentProfile: EngineProfile get() = assessment ?: executionProfile

    /** A dedicated criteria agent. Legacy experiments compose criteria with the hypotheses profile. */
    val criteriaProfile: EngineProfile get() = criteriaAgent ?: generationProfile

    /** A dedicated preparation agent. Legacy experiments prepare with the hypotheses profile. */
    val preparationProfile: EngineProfile get() = preparation ?: generationProfile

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

    public fun withPreparation(profile: EngineProfile): Experiment = copy(preparation = profile)

    public fun withAssistantProfile(profile: EngineProfile): Experiment = copy(assistant = profile)

    internal fun forGeneration(): Experiment = withExecution(generationProfile)

    /** Record the inputs used to produce this batch before any subsequent edits to the proposal. */
    public fun withGeneratedHypotheses(
        variants: List<Hypothesis>,
        profile: EngineProfile = generationProfile,
    ): Experiment {
        val source = if (profile == generationProfile) this else copy(generation = profile)
        return copy(
            hypotheses = variants,
            generationInputs = if (variants.isEmpty()) null else source.inputFingerprint(),
        )
    }

    /** Authoring sessions read the execution profile, so the criteria role is applied for one call. */
    internal fun forCriteria(): Experiment = withExecution(criteriaProfile)

    /** Preparation sessions read the execution profile, so the preparation role is applied for one call. */
    internal fun forPreparation(): Experiment = withExecution(preparationProfile)

    public fun detailsFor(stage: PromptStage): Details = when (stage) {
        PromptStage.Hypotheses, PromptStage.Refinement -> hypothesisDetails
        PromptStage.Criteria -> criteriaDetails
        PromptStage.Preparation -> preparationDetails
        PromptStage.Execution -> executorDetails
        PromptStage.Evaluation -> evaluatorDetails
    }

    public fun withDetails(stage: PromptStage, details: Details): Experiment {
        // Freeze the visible source before adding files so legacy defaults cannot insert an attachment token.
        val visible = if (templates == null && (details.attachments.isNotEmpty() || details.files.isNotEmpty())) {
            prompts
        } else {
            templates
        }
        return when (stage) {
            PromptStage.Hypotheses, PromptStage.Refinement -> copy(hypothesisDetails = details, templates = visible)
            PromptStage.Criteria -> copy(criteriaDetails = details, templates = visible)
            PromptStage.Preparation -> copy(preparationDetails = details, templates = visible)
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
            preparationDetails = Details(),
            promptDetails = Details(),
            expectedDetails = Details(),
        )
    }

    val selected: List<Hypothesis> get() = hypotheses.filter { it.selected }

    /** The profile of the side chat does not participate in execution, evaluation or resumption. */
    public fun sameInputs(other: Experiment?): Boolean =
        other != null && forSnapshot().forEditing() == other.forSnapshot().forEditing().copy(assistant = assistant)

    /** Legacy cards may also contain an unsent message outside the drafts map. */
    internal fun forSnapshot(): Experiment {
        val hasMessages = hypotheses.any { it.draft != null }
        if (drafts.isEmpty() && proposals.isEmpty() && !hasMessages && resumeSnapshotId == null &&
            generationInputs == null
        ) return this
        return copy(
            resumeSnapshotId = null,
            drafts = mapOf(),
            proposals = mapOf(),
            hypotheses = if (hasMessages) hypotheses.map { it.copy(draft = null) } else hypotheses,
            generationInputs = null,
        )
    }

    val defaultThroughRepeatLimit: Int? get() = throughRepeatLimit.takeIf { throughHypothesesEnabled }

    val hasThroughHypotheses: Boolean get() = selected.any { it.throughRepeatLimit != null }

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
        get() {
            val current = templates?.withCurrentHypothesesDefault()?.withUpdatedAgentInstructions(evaluatorRules)
                ?: return PromptTemplates.defaults(this)
            val defaults = PromptTemplates.defaults(this)
            return current.copy(
                criteria = if (current.criteria.isLegacyCriteriaDefault()) defaults.criteria else current.criteria,
                evaluation = if (current.evaluation.isLegacyEvaluationDefault()) defaults.evaluation
                else current.evaluation,
                hypothesesSystem = current.hypothesesSystem ?: defaults.hypothesesSystem,
                refinement = current.refinement ?: defaults.refinement,
                preparation = if (current.preparation.isBlank()) defaults.preparation else current.preparation,
            )
        }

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
            val manual = input.newHypothesis(ManualHypothesisName)
            return input.copy(drafts = mapOf(manual.id to manual))
        }
    }
}

internal const val ManualHypothesisName = "Ручная гипотеза"

internal fun Experiment.isSeedDraft(value: Hypothesis): Boolean =
    value.name == ManualHypothesisName && value.prompt == prompt && value.description.isBlank() &&
        value.files.isEmpty() && value.conversation.isEmpty() && value.attachments.isEmpty() &&
        value.images.isEmpty() && value.fileAttachments.isEmpty() && value.draft == null &&
        !value.generatedByAgent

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
        proposals = proposals.mapValues { it.value.copy(throughRepeatLimit = limit) },
    )
}

/** File-only hypotheses follow edits to the source task. An explicit rewrite belongs to its own variant. */
internal fun Experiment.followSourcePrompt(previous: String): Experiment {
    if (previous == prompt) return this
    val next = prompt
    fun Hypothesis.follow(): Hypothesis = if (prompt == previous) copy(prompt = next) else this
    return copy(
        hypotheses = hypotheses.map { it.follow() },
        drafts = drafts.mapValues { it.value.follow() },
        proposals = proposals.mapValues { it.value.follow() },
    )
}

/** Drop retired per-run settings before starting a new series, preserving historic frozen snapshots. */
internal fun Experiment.forOriginalTask(): Experiment = copy(
    executorRules = "",
    executorDetails = Experiment.Details(),
    templates = templates?.copy(execution = ""),
    verificationPlan = VerificationPlan(),
)

public val Experiment.inputsChangedSinceGeneration: Boolean
    get() = hypotheses.isNotEmpty() && generationInputs != null &&
        generationInputs != inputFingerprint()

/** Saving an edit keeps the inputs used to create the cards, including for legacy cards without a marker. */
internal fun Experiment.generationInputsAfterEdit(previous: Experiment): String? = when {
    hypotheses.isEmpty() -> null
    generationInputs != null -> generationInputs
    previous.hypotheses.isEmpty() -> null
    else -> previous.generationInputs ?: previous.inputFingerprint()
}

internal fun Experiment.inputFingerprint(): String {
    val snapshot = buildJsonObject {
        put("rules", rules)
        put("executorRules", executorRules)
        put("evaluatorRules", evaluatorRules)
        put("prompt", prompt)
        put("expected", expected)
        put("examples", examples)
        put("limit", limit)
        put("criteriaLimit", criteriaLimit)
        put("repeats", repeats)
        put("skipBaseline", skipBaseline)
        put("conflictPolicy", conflictPolicy.name)
        put("throughHypothesesEnabled", throughHypothesesEnabled)
        put("throughRepeatLimit", throughRepeatLimit)
        put("transferId", transferId?.let(::JsonPrimitive) ?: JsonNull)
        put("transferRevision", transferRevision?.let(::JsonPrimitive) ?: JsonNull)
        put("engine", engine)
        put("model", model)
        put("effort", effort)
        put("executionMode", executionMode)
        put("executionOptions", executionOptions.fingerprintJson())
        put("writeInProject", writeInProject)
        put("generation", generation?.fingerprintJson() ?: JsonNull)
        put("criteriaAgent", criteriaAgent?.fingerprintJson() ?: JsonNull)
        put("preparation", preparation?.fingerprintJson() ?: JsonNull)
        put("assessment", assessment?.fingerprintJson() ?: JsonNull)
        put("templates", templates?.fingerprintJson() ?: JsonNull)
        put("attachments", attachments.fingerprintJson())
        put("deferred", deferred.sorted().let { names ->
            buildJsonArray { names.forEach { add(JsonPrimitive(it)) } }
        })
        put("promptDetails", promptDetails.fingerprintJson())
        put("expectedDetails", expectedDetails.fingerprintJson())
        put("hypothesisDetails", hypothesisDetails.fingerprintJson())
        put("criteriaDetails", criteriaDetails.fingerprintJson())
        put("preparationDetails", preparationDetails.fingerprintJson())
        put("executorDetails", executorDetails.fingerprintJson())
        put("evaluatorDetails", evaluatorDetails.fingerprintJson())
    }
    return snapshot.toString().fingerprint()
}

private fun Map<String, String>.fingerprintJson(): JsonObject = buildJsonObject {
    entries.sortedBy { it.key }.forEach { (key, value) -> put(key, value) }
}

private fun EngineProfile.fingerprintJson(): JsonObject = buildJsonObject {
    put("engine", engine)
    put("model", model)
    put("effort", effort)
    put("mode", mode)
    put("options", options.fingerprintJson())
}

private fun PromptTemplates.fingerprintJson(): JsonObject = buildJsonObject {
    put("hypotheses", hypotheses)
    put("criteria", criteria)
    put("execution", execution)
    put("evaluation", evaluation)
    put("hypothesesSystem", hypothesesSystem.orEmpty())
    put("refinement", refinement.orEmpty())
    put("preparation", preparation)
}

private fun Experiment.Details.fingerprintJson(): JsonObject = buildJsonObject {
    put("attachments", attachments.fingerprintJson())
    put("deferred", deferred.sorted().let { names ->
        buildJsonArray { names.forEach { add(JsonPrimitive(it)) } }
    })
    put("files", buildJsonArray {
        files.forEach { file ->
            add(buildJsonObject {
                put("id", file.id)
                put("name", file.name)
                put("mimeType", file.mimeType?.let(::JsonPrimitive) ?: JsonNull)
                put("sizeBytes", file.sizeBytes)
                put("managedPath", file.managedPath)
                put("description", file.description?.let(::JsonPrimitive) ?: JsonNull)
                put("deferred", file.deferred)
            })
        }
    })
}

private fun String.fingerprint(): String {
    var hash = FingerprintOffset
    for (byte in encodeToByteArray()) {
        hash = (hash xor byte.toUByte().toULong()) * FingerprintPrime
    }
    return hash.toString(FingerprintRadix)
}
