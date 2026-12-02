package io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram

internal data class DiagramNote(
    val id: Int,
    val anchorId: String,
    val side: String,
    val text: String,
    val lastLine: Int,
)
