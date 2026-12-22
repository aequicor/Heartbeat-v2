package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlinx.serialization.Serializable

@Serializable
internal data class DelegatedTask(val task: String, val effort: String = "")
