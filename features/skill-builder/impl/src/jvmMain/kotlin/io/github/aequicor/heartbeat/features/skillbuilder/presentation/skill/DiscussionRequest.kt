package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.refinementFeedback
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

internal data class DiscussionRequest(val instruction: String, val context: String)

internal fun SkillState.discussionRequest(draft: Hypothesis, review: ExecutionResult?): DiscussionRequest {
    val manual = editingResult?.takeIf { it.environment == draft.id }
    val instruction = when {
        review == null -> draft.draft.orEmpty().trim()
        manual?.id == review.id -> "Доработай гипотезу по результату ручной проверки повтора №${manual.number}."
        else -> "Доработай гипотезу по отчёту исполнения №${review.number}."
    }
    val source = review ?: manual ?: return DiscussionRequest(instruction, instruction)
    if (review != null) check(draft.id !in checkNotNull(current).drafts)
    val snapshot = history.single { source in it.results }
    val feedback = snapshot.copy(results = listOf(source)).refinementFeedback(draft)
    return DiscussionRequest(instruction, feedback)
}
