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
    /** The repeat has a committed outcome and is no longer pending in the queue. */
    val restored: Boolean = false,
    val log: List<String> = listOf(),
    val artifacts: Artifacts? = null,
    val checks: List<String> = listOf(),
    val verification: Verification = Verification.NotRequired,
    val activity: List<Activity> = listOf(),
    val unmatchedScores: List<Double?> = listOf(),
    val reportMarkdown: String = "",
    val screenshotAvailable: Boolean? = null,
    val failure: Failure? = null,
    /** Exact version used in a through run, including the configuration reviewed for application. */
    val variant: Hypothesis? = null,
    val outcomes: List<VerificationOutcome> = listOf(),
    val elapsedMillis: Long? = null,
    val charges: List<Charge> = listOf(),
    /** Private checkpoint, removed atomically when evidence is committed to the evaluator report. */
    val assessmentReady: Boolean = false,
    val pendingImages: Map<String, String> = mapOf(),
    val pendingCaptions: Map<String, String> = mapOf(),
    val buildRepair: BuildRepair? = null,
    val review: Review? = null,
    val feedback: String = "",
    /** The workspace was recovered even though this repeat still needs an assessment. */
    internal val recoveredAfterInterruption: Boolean = false,
) {

    public val workspaceRestored: Boolean get() = restored || recoveredAfterInterruption

    public enum class Review { Waiting, Skipped, Editing, Kept }

    /** One entry per agent turn, even when the provider did not publish a price. */
    @Serializable
    public data class Charge(val amount: Double? = null, val currency: String? = null)

    public enum class Verification { NotRequired, CompileFailed, Unavailable, Verified, Assessed }

    /**
     * A durable explanation of why a repeat stopped. The message is user-facing, while [technical]
     * keeps the exception chain for diagnostics. Both are redacted before they are stored.
     */
    @Serializable
    public data class Failure(
        val stage: Stage = Stage.Unknown,
        val kind: Kind = Kind.Error,
        val message: String = "",
        val hint: String? = null,
        val technical: String = "",
        val at: String = "",
        val retryable: Boolean = true,
    ) {

        public enum class Stage(public val label: String) {
            Prepare("Подготовка окружения"),
            Execute("Исполнение"),
            Evaluate("Оценка"),
            Capture("Сохранение артефактов"),
            Save("Запись результата"),
            Restore("Восстановление окружения"),
            Generation("Генерация гипотез"),
            Criteria("Составление критериев"),
            Settings("Настройки"),
            Operation("Операция"),
            Unknown("Неизвестный этап"),
        }

        public enum class Kind { Error, Cancelled, Interrupted }

        public val logLine: String
            get() = when (kind) {
                Kind.Cancelled -> "Остановлено · ${stage.label}: $message"
                Kind.Error -> "Ошибка · ${stage.label}: $message"
                Kind.Interrupted -> "Прервано · ${stage.label}: $message"
            }
    }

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
        val subagent: Subagent? = null,
    )

    @Serializable
    public data class Artifacts(
        val changedFiles: List<String> = listOf(),
        val implementationDiff: String = "",
        val configurationBefore: Map<String, String?> = mapOf(),
        val sha256: String? = null,
        val missing: List<String> = listOf(),
        val omittedFiles: Boolean = false,
        /** Context hunks for assessment. Null when implementationDiff already contains hunks or for legacy data. */
        val compactDiff: String? = null,
        val compactOmitted: Boolean = false,
    )

    /** Retain failed first attempts for review without holding a corrected result against the agent. */
    val finalOutcomes: List<VerificationOutcome> get() = outcomes.associateBy { it.label }.values.toList()

    val hasUnmatchedFeedback: Boolean
        get() = unmatchedScores.isNotEmpty() || evidence.isNotEmpty() && evidence.size != scores.size

    val missingGrades: Boolean
        get() = restored && review == null && failure == null && verification == Verification.Assessed &&
            levels.isNotEmpty() && levels.any { it == null } && evidence.size == levels.size && artifacts != null

    val quality: Double?
        get() = weightedScore ?: legacyQuality

    /** Older executors saved the patch on failure before setting assessmentReady. */
    internal val hasSavedChanges: Boolean
        get() = artifacts != null && !artifacts.sha256.isNullOrBlank() &&
            artifacts.changedFiles.isNotEmpty() && artifacts.implementationDiff.isNotBlank()

    val interrupted: Boolean
        get() = failure != null || legacyInterrupted

    /**
     * Releases before the failure field was introduced stored the generic interrupted evidence.
     * Keep that run explainable without inventing a stage or a technical cause.
     */
    val legacyInterrupted: Boolean
        get() = failure == null && !restored && evidence.isNotEmpty() &&
            evidence.all { it == LegacyInterruptedEvidence }

    val displayFailure: Failure?
        get() = failure ?: if (legacyInterrupted) {
            Failure(
                stage = Failure.Stage.Unknown,
                kind = Failure.Kind.Interrupted,
                message = LegacyInterruptedEvidence,
                hint = "Причина не сохранилась в этой версии. Повторите запуск: новая версия " +
                    "запишет этап, сообщение и технические детали.",
            )
        } else null

    private val legacyQuality: Double?
        get() = when (verification) {
            Verification.CompileFailed -> 0.0
            Verification.Unavailable -> null
            else -> scores.takeIf { it.isNotEmpty() && !hasUnmatchedFeedback }
                ?.takeIf { it.all { value -> value == 0.0 || value == 0.5 || value == 1.0 } }
                ?.filterNotNull()?.average()?.times(100)
        }
}

private const val LegacyInterruptedEvidence = "Проверка прервана. Доказательства неполные"

internal fun ExecutionResult.Artifacts.matchesReplay(actual: ExecutionResult.Artifacts): Boolean =
    this == actual || this == ExecutionResult.Artifacts() && actual.copy(missing = listOf()) == this
