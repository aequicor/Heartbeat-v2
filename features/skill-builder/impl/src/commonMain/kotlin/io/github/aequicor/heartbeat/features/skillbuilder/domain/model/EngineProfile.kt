package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

@Serializable
public data class EngineProfile(
    val engine: String,
    val model: String = "",
    val effort: String = "",
    val mode: String = "",
    val options: Map<String, String> = mapOf(),
    /** Used by the experiment assistant only. An empty value inherits the assistant's effort. */
    val subagentEffort: String = "",
) {

    internal val requiresGuard: Boolean get() = mode.isNotBlank() && !mode.isReadMode()
}

internal fun String.isReadMode(): Boolean = this == "read-only" || this == "read_only" || this == "readonly"
