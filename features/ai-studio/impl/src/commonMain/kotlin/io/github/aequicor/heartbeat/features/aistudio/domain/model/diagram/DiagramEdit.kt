package io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram

internal sealed interface DiagramEdit {

    data class AddElement(val type: String, val name: String) : DiagramEdit

    data class RemoveElement(val id: Int) : DiagramEdit

    data class RenameElement(val id: Int, val name: String) : DiagramEdit

    data class MoveElement(val id: Int, val offset: Int) : DiagramEdit

    data class SetElementColor(val id: Int, val color: String?) : DiagramEdit

    data class AddRelation(val from: String, val to: String, val arrow: String, val label: String, val color: String?) : DiagramEdit

    data class UpdateRelation(val id: Int, val arrow: String, val label: String, val color: String?) : DiagramEdit

    data class RemoveRelation(val id: Int) : DiagramEdit

    data class SetNote(val anchor: String, val text: String, val id: Int?) : DiagramEdit

    data class RemoveNote(val id: Int) : DiagramEdit

    data class MoveNote(val id: Int, val anchor: String) : DiagramEdit

    data class ReplaceSource(val source: String) : DiagramEdit
}
