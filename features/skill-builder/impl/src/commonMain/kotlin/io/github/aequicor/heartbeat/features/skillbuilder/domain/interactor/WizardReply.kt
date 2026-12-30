package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlinx.serialization.Serializable

/** The model cannot populate this directly. Only scoped, validated edits may become a draft. */
@Serializable
internal data class WizardReply(
    val kind: WizardKind,
    val message: String,
    val draft: Experiment,
    val options: List<String> = listOf(),
    val run: WizardRun = WizardRun.None,
    val applyResult: String? = null,
    val skipPromptOnly: Boolean = false,
    val reasons: Map<String, String> = mapOf(),
    val target: String? = null,
    val catalogEngine: String? = null,
    val catalogModel: String? = null,
    val append: Boolean = false,
    val tasks: List<DelegatedTask> = listOf(),
)
