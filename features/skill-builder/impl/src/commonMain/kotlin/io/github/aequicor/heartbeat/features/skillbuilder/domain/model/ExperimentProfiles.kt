package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

internal fun Experiment.withExecution(profile: EngineProfile): Experiment = copy(
    engine = profile.engine,
    model = profile.model,
    effort = profile.effort,
    generation = generationProfile,
    executionMode = profile.mode,
    executionOptions = profile.options,
    writeInProject = profile.requiresGuard,
)

internal fun Experiment.withCriteriaProfile(profile: EngineProfile): Experiment = copy(criteriaAgent = profile)

internal fun Experiment.withPreparation(profile: EngineProfile): Experiment = copy(preparation = profile)

internal fun Experiment.forGeneration(): Experiment = withExecution(generationProfile)

/** Authoring sessions read the execution profile, so the criteria role is applied for one call. */
internal fun Experiment.forCriteria(): Experiment = withExecution(criteriaProfile)

/** Preparation sessions read the execution profile, so the preparation role is applied for one call. */
internal fun Experiment.forPreparation(): Experiment = withExecution(preparationProfile)

internal fun Experiment.forRole(evaluating: Boolean): Experiment {
    if (!evaluating) return forStage(PromptStage.Execution)
    val evaluation = forStage(PromptStage.Evaluation)
    // The evaluator keeps its own engine, model, effort and access while sharing the frozen run.
    return evaluation.withExecution(evaluation.assessmentProfile)
}

internal fun Experiment.forStage(stage: PromptStage): Experiment {
    val transport = if (stage == PromptStage.Execution) {
        mapOf(PromptAttachments.Prompt to promptDetails).transport()
    } else stageAttachments(stage).transport()
    return copy(
        attachments = transport.attachments,
        deferred = transport.deferred,
        executorDetails = Experiment.Details(),
        evaluatorDetails = Experiment.Details(),
        hypothesisDetails = Experiment.Details(),
        criteriaDetails = Experiment.Details(),
        preparationDetails = Experiment.Details(),
        promptDetails = Experiment.Details(),
        expectedDetails = Experiment.Details(),
    )
}
