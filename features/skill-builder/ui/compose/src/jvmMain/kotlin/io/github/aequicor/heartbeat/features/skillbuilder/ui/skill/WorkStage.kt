package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity

internal const val AssessmentPhase = "Оценка"

internal enum class WorkStage(val label: String) {
    Execution("Исполнение"),
    Assessment("Оценка"),
}

internal fun ProgressFeed.eventsFor(stage: WorkStage?): List<Activity> = when {
    !stageTabs -> events
    stage == WorkStage.Assessment -> events.filter { it.phase == AssessmentPhase }
    else -> events.filter { it.phase != AssessmentPhase }
}

internal fun ProgressFeed.initialWorkStage(): WorkStage {
    if (!stageTabs) return WorkStage.Execution
    val execution = eventsFor(WorkStage.Execution)
    val assessment = eventsFor(WorkStage.Assessment)
    return if (evaluating || (execution.isEmpty() && assessment.isNotEmpty())) {
        WorkStage.Assessment
    } else {
        WorkStage.Execution
    }
}
