package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** A child session snapshot stored with its parent's turn or execution. */
@Serializable
public data class Subagent(
    val id: String,
    val title: String,
    val description: String? = null,
    val activity: Activity = Activity.Unknown,
    val events: List<ExecutionResult.Activity> = listOf(),
    val profile: EngineProfile? = null,
    val effortOverridden: Boolean = false,
) {

    public enum class Activity { Running, RequiresAction, Idle, Unknown, Failed, Cancelled }

    internal fun event(phase: String): ExecutionResult.Activity = ExecutionResult.Activity(
        id = "subagent:$id", phase = phase, kind = "subagent", title = title, subagent = this,
    )
}
