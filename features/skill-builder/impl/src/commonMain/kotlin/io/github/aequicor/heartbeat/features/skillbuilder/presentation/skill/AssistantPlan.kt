package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlinx.serialization.Serializable

/** The actual executable data stays in the store. The UI can only address an existing review revision. */
@Serializable
internal data class AssistantPlan(
    val view: AssistantProposal,
    val base: Experiment,
    val reply: WizardReply,
    val firstMessage: Int,
    val runId: String?,
    val trialId: String?,
    val skipped: Set<String>,
    val fingerprint: String?,
)
