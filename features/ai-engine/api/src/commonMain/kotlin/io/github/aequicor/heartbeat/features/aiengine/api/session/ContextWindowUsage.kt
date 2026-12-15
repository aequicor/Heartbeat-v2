package io.github.aequicor.heartbeat.features.aiengine.api.session

public data class ContextWindowUsage(
    val used: Long,
    val size: Long,
    val cost: Double? = null,
    val currency: String? = null,
)
