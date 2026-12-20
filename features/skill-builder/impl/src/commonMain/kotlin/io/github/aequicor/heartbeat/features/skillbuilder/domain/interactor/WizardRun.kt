package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.Serializable

/** Only the review screen may commit one of these intentions. */
@Serializable
internal enum class WizardRun { None, Start, Resume, ResumeEvaluation, Stop, Publish }
