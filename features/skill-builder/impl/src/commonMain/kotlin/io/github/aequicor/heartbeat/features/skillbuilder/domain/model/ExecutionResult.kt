package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

@Serializable
public data class ExecutionResult(
    val id: String,
    val environment: String,
    val number: Int,
    val response: String = "",
    val scores: List<Double?> = listOf(),
    val levels: List<Int?> = listOf(),
    val weightedScore: Double? = null,
    val gate: Gate? = null,
    val evidence: List<String> = listOf(),
    val regressions: List<String> = listOf(),
    val restored: Boolean = false,
    val log: List<String> = listOf(),
    val artifacts: Artifacts? = null,
    val checks: List<String> = listOf(),
    val verification: Verification = Verification.NotRequired,
    val activity: List<Activity> = listOf(),
    val unmatchedScores: List<Double?> = listOf(),
    val reportMarkdown: String = "",
    val screenshotAvailable: Boolean? = null,
) {

    public enum class Verification { NotRequired, CompileFailed, Unavailable, Verified, Assessed }

    @Serializable
    public data class Activity(
        val id: String,
        val phase: String,
        val kind: String,
        val title: String,
        val detail: String = "",
        val status: String = "",
        val time: String = "",
        val files: List<String> = listOf(),
    )

    @Serializable
    public data class Artifacts(
        val changedFiles: List<String> = listOf(),
        val implementationDiff: String = "",
        val configurationBefore: Map<String, String?> = mapOf(),
        val sha256: String? = null,
        val missing: List<String> = listOf(),
        val omittedFiles: Boolean = false,
    )

    val hasUnmatchedFeedback: Boolean
        get() = unmatchedScores.isNotEmpty() || evidence.isNotEmpty() && evidence.size != scores.size

    val quality: Double?
        get() = weightedScore ?: legacyQuality

    private val legacyQuality: Double?
        get() = when (verification) {
            Verification.CompileFailed -> 0.0
            Verification.Unavailable -> null
            else -> scores.takeIf { it.isNotEmpty() && !hasUnmatchedFeedback }
                ?.takeIf { it.all { value -> value == 0.0 || value == 0.5 || value == 1.0 } }
                ?.filterNotNull()?.average()?.times(100)
        }
}
