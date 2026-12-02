package io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram

internal data class DiagramElement(
    val id: Int,
    val name: String,
    val display: String,
    val type: String,
    val color: String?,
    val stereotype: String?,
    val containerId: Int?,
    val order: Int,
)
