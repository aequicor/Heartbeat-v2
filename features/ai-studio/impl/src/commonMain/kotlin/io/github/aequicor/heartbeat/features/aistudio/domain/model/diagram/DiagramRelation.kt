package io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram

internal data class DiagramRelation(
    val id: Int,
    val from: String,
    val to: String,
    val arrow: String,
    val label: String,
    val color: String?,
    val line: String,
    val bold: Boolean,
)
