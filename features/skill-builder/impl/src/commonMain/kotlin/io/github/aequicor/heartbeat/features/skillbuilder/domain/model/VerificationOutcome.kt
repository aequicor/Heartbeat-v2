package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** Checks and control tasks are evidence. Ratings are produced independently of this record. */
@Serializable
public data class VerificationOutcome(
    val label: String,
    val passed: Boolean?,
    val detail: String,
    val attempt: Int = 1,
    val control: Boolean = false,
    val target: String? = null,
) {

    public companion object {

        public const val Automatic: String = "Автопроверка"
        public const val Transfer: String = "Другая задача"
    }

    val summary: String
        get() = label + " · " + when (passed) {
            true -> "пройдено"
            false -> "не пройдено"
            null -> "нет подтверждения"
        }
}
