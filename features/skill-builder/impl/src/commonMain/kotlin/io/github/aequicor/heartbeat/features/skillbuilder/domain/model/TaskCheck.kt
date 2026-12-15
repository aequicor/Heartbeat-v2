package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** A bounded observation defined before execution. No executable or shell syntax is accepted. */
@Serializable
public data class TaskCheck(
    val title: String,
    val path: String,
    val text: String,
    val count: Int,
    val counterexample: Boolean = false,
    val fixture: String = "",
    val click: String = "",
    /** The planner could not reproduce this required condition using trusted project fixtures. */
    val uncovered: Boolean = false,
) {

    val label: String
        get() = when {
            uncovered -> "Нет сценария · $title"
            counterexample -> "Контрпример · $title"
            else -> "Сценарий · $title"
        }
}
