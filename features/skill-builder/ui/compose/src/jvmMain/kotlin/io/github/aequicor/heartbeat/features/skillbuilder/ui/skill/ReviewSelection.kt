package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision

/** Selection and confirmation belong to one repeat and the exact set of working tree changes shown. */
internal class ReviewSelection(val changes: Map<String, String>) {
    var files: Set<String> by mutableStateOf(setOf())
    var pending: Review? by mutableStateOf(null)
        private set

    fun request(execution: String, decision: Decision, onAction: (SkillAction) -> Unit) {
        val restore = changes.isNotEmpty() && decision !in setOf(Decision.Inspect, Decision.Retry)
        val action = Review(execution, decision, files)
        if (decision == Decision.Keep || restore) {
            pending = action.copy(confirmed = changes)
        } else {
            onAction(action)
        }
    }

    fun dismiss() {
        pending = null
    }
}

@Composable
internal fun ConfirmReviewSelection(selection: ReviewSelection, onAction: (SkillAction) -> Unit) {
    val action = selection.pending ?: return
    ReviewConfirmation(action.decision, selection.changes.keys, action.selected.size, selection::dismiss) {
        selection.dismiss()
        onAction(action)
    }
}
