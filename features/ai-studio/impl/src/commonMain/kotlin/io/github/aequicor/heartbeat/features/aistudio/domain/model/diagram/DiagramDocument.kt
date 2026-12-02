package io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram

internal data class DiagramDocument(
    val kind: DiagramKind,
    val elements: List<DiagramElement>,
    val relations: List<DiagramRelation>,
    val notes: List<DiagramNote>,
    val directives: List<DiagramDirective>,
    val source: String,
)
