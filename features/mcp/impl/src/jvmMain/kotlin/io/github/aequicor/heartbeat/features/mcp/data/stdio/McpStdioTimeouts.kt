package io.github.aequicor.heartbeat.features.mcp.data.stdio

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class McpStdioTimeouts(
    val call: Duration = 120.seconds,
    val shutdown: Duration = 5.seconds,
    val idle: Duration = 5.minutes,
    val lifetime: Duration = 1.hours,
) {

    init {
        require(listOf(call, shutdown, idle, lifetime).all { it.isFinite() && it.isPositive() })
    }
}
