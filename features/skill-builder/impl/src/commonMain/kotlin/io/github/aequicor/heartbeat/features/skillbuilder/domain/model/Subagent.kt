package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Live view of a child session launched by the executing agent. */
public data class Subagent(
    val id: String,
    val title: String,
    val description: String? = null,
    val activity: Activity = Activity.Unknown,
    val events: List<ExecutionResult.Activity> = listOf(),
) {

    public enum class Activity { Running, RequiresAction, Idle, Unknown }
}
