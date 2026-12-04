package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.DiagramEditorInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramDocument
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramEdit
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramKind
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MermaidDiagramEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

public class DiagramEditorOutline internal constructor(
    private val document: DiagramDocument,
    private val mermaid: MermaidDiagramEditor? = null,
) {

    public val source: String get() = document.source

    public val supportsReorder: Boolean get() = mermaid == null && document.kind == DiagramKind.Sequence
    public val supportsColor: Boolean get() = mermaid == null
    public val supportsNotes: Boolean get() = mermaid == null || document.kind == DiagramKind.Sequence

    public val elementType: String
        get() = when (document.kind) {
            DiagramKind.Unknown, DiagramKind.Sequence -> "participant"
            DiagramKind.Class -> "class"
            DiagramKind.State -> "state"
            DiagramKind.Activity -> "activity"
            DiagramKind.Component -> "component"
            DiagramKind.Object -> "object"
            DiagramKind.Deployment -> "node"
        }

    public val elements: List<Element> = document.elements.map {
        Element(it.id, it.name, it.display, it.color, it.containerId)
    }

    public val relations: List<Relation> = document.relations.map {
        Relation(it.id, it.from, it.to, it.arrow, it.label, it.color)
    }

    public val notes: List<Note> = document.notes.map { Note(it.id, it.anchorId, it.text) }

    public sealed interface Item {

        public val line: Int
        public val label: String
    }

    public data class Element(
        override val line: Int, val alias: String, override val label: String, val color: String?, val parent: Int?,
    ) : Item

    public data class Relation(
        override val line: Int, val from: String, val to: String, val arrow: String, override val label: String, val color: String?,
    ) : Item

    public data class Note(override val line: Int, val anchor: String, override val label: String) : Item

    public sealed interface Edit {

        public data class Add(val name: String) : Edit

        public data class Rename(val element: Element, val name: String) : Edit

        public data class Color(val element: Element, val color: String?) : Edit

        public data class Reorder(val element: Element, val offset: Int) : Edit

        public data class Remove(val item: Item) : Edit

        public data class ChangeRelation(
            val current: Relation?, val from: String, val to: String, val label: String, val dashed: Boolean?, val color: String?,
        ) : Edit

        public data class ChangeNote(val current: Note?, val anchor: String, val text: String) : Edit
    }

    public suspend fun apply(edit: Edit): Result<String> = withContext(Dispatchers.Default) {
        if (mermaid != null) return@withContext runCatching {
            when (edit) {
                is Edit.Add -> mermaid.addNode(edit.name)
                is Edit.Rename -> mermaid.rename(edit.element.alias, edit.name)
                is Edit.Remove -> when (val item = edit.item) {
                    is Element -> mermaid.removeNode(item.alias)
                    is Relation -> mermaid.removeRelation(item.line)
                    is Note -> mermaid.removeNote(item.line)
                }
                is Edit.ChangeRelation -> mermaid.changeRelation(
                    edit.current?.line, edit.from, edit.to, edit.label, edit.dashed,
                )
                is Edit.ChangeNote -> mermaid.changeNote(edit.current?.line, edit.anchor, edit.text)
                is Edit.Color, is Edit.Reorder -> error("Эта правка доступна через исходник")
            }
        }
        val operation = when (edit) {
            is Edit.Add -> DiagramEdit.AddElement(elementType, edit.name)
            is Edit.Rename -> DiagramEdit.RenameElement(edit.element.line, edit.name)
            is Edit.Color -> DiagramEdit.SetElementColor(edit.element.line, edit.color)
            is Edit.Reorder -> DiagramEdit.MoveElement(edit.element.line, edit.offset)
            is Edit.Remove -> when (val item = edit.item) {
                is Element -> DiagramEdit.RemoveElement(item.line)
                is Relation -> DiagramEdit.RemoveRelation(item.line)
                is Note -> DiagramEdit.RemoveNote(item.line)
            }
            is Edit.ChangeRelation -> {
                val existingArrow = edit.current?.arrow?.replace(Regex("""\[(#[A-Za-z0-9]+)\]"""), "")
                val arrow = when (edit.dashed) {
                    true -> existingArrow?.replace(Regex("-+"), "--") ?: "-->"
                    false -> existingArrow?.replace(Regex("-+"), "-") ?: "->"
                    null -> existingArrow ?: "->"
                }
                edit.current?.let { DiagramEdit.UpdateRelation(it.line, arrow, edit.label, edit.color) }
                    ?: DiagramEdit.AddRelation(edit.from, edit.to, arrow, edit.label, edit.color)
            }
            is Edit.ChangeNote -> DiagramEdit.SetNote(edit.anchor, edit.text, edit.current?.line)
        }
        interactor.apply(document, operation).map { it.source }
    }

    public companion object {

        private val interactor = DiagramEditorInteractorImpl()

        public suspend fun readMermaid(source: String): DiagramEditorOutline? = withContext(Dispatchers.Default) {
            MermaidDiagramEditor.read(source)?.let { DiagramEditorOutline(it.document, it) }
        }

        public suspend fun read(source: String): DiagramEditorOutline? = withContext(Dispatchers.Default) {
            interactor.read(source).getOrNull()?.let(::DiagramEditorOutline)
        }
    }
}
