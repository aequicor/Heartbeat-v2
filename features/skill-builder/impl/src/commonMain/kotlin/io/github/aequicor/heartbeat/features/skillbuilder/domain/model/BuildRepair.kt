package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** One compiler-guided intervention. The original worker response, patch and first checks remain auditable. */
@Serializable
public data class BuildRepair(
    val original: ExecutionResult.Artifacts,
    val path: String,
    val diagnostic: String,
    val status: Status,
    val reason: String,
    val retest: List<VerificationOutcome> = emptyList(),
    val paths: List<String> = listOf(path),
) {

    public enum class Status { Accepted, Rejected, Unavailable }

    public val accepted: Boolean get() = status == Status.Accepted
}
