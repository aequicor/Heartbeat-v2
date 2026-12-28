package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

private const val MillisPerMinute = 60_000L
private const val DefaultCommandMinutes = 10

/** Time limits for a tool call whose input carries no limit of its own. */
internal data class ToolCallLimits(
    val commandMillis: Long = DefaultCommandMinutes * MillisPerMinute,
    val toolMillis: Long = 2 * MillisPerMinute,
    /** A stage is stopped instead of the next interruption after this many. */
    val interruptions: Int = 3,
)
