package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.Serializable

@Serializable
internal enum class WizardKind {

    Answer, Question, Read, GenerateHypotheses, GenerateCriteria, Trial, Proposal, Delegate,
}
