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

// The mode ids ACP agents use for a dialog that only reads. Nothing here names an agent.
private val ReadModes = setOf("read-only", "read_only", "readonly", "plan", "ask")

internal fun String.isReadMode(): Boolean = this in ReadModes
