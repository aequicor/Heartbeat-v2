package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Rect

internal class PlantUmlGeometry(
    val elements: Map<String, Rect>,
    val rows: Map<Pair<String, String>, Rect>,
    val edges: Map<Pair<String, String>, Edge>,
) {

    data class Edge(val path: String, val bounds: Rect, val dashed: Boolean)
}
