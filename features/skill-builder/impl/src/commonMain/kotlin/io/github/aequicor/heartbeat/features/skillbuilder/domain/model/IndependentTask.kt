package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Pin the operator-selected prompt and rubric. A later edit must not silently broaden the task. */
internal fun Experiment.freezeTransfer(experiments: List<Experiment>): Experiment {
    val source = experiments.singleOrNull { it.id == transferId && it.project == project && it.id != id }
    check(source != null && transferRevision == source.revision) {
        "Другая задача изменилась. Выберите её заново в расширенных настройках."
    }
    check(source.prompt.isNotBlank() && prompt.trim() != source.prompt.trim() && source.rubric.criteria.isNotEmpty()) {
        "Для независимой проверки нужна другая задача с критериями."
    }
    return source.forOriginalTask().copy(
        id = id, generation = null, criteriaAgent = null, preparation = null, assessment = assessmentProfile,
        assistant = null,
        hypotheses = listOf(), drafts = mapOf(), transferId = null, transferRevision = null,
        hypothesisDetails = Experiment.Details(), criteriaDetails = Experiment.Details(),
        preparationDetails = Experiment.Details(),
        taskChecks = listOf(), templates = null, evaluatorRules = "", rules = "",
    ).withExecution(executionProfile)
}
