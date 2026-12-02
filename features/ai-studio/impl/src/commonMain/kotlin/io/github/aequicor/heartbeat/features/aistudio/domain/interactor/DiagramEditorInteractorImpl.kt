package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramDirective
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramDocument
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramEdit
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramElement
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramKind
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramNote
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramRelation

internal class DiagramEditorInteractorImpl : DiagramEditorInteractor {

    override fun read(source: String): Result<DiagramDocument> = runCatching {
        val elements = mutableListOf<DiagramElement>()
        val relations = mutableListOf<DiagramRelation>()
        val notes = mutableListOf<DiagramNote>()
        val directives = mutableListOf<DiagramDirective>()
        val containers = mutableListOf<Int>()
        val lines = source.split('\n')
        var index = 0
        while (index < lines.size) {
            val line = lines[index].trim()
            val note = notePattern.matchEntire(line)
            val element = elementPattern.matchEntire(line)
            val relation = relationPattern.matchEntire(line)
            when {
                note != null -> {
                    val (side, anchor, inline) = note.destructured
                    val closing = if (inline.isEmpty()) {
                        (index + 1..lines.lastIndex).firstOrNull { lines[it].trim().equals("end note", true) }
                    } else null
                    if (inline.isEmpty() && closing == null) {
                        directives += DiagramDirective(index, lines[index], containers.lastOrNull())
                    } else {
                        val text = if (closing == null) inline else lines.subList(index + 1, closing).joinToString("\n") { it.trim() }
                        notes += DiagramNote(index, anchor, side, text, closing ?: index)
                        index = closing ?: index
                    }
                }
                element != null -> {
                    val (type, quoted, bare, alias, stereotype, color, opens) = element.destructured
                    val label = quoted.ifEmpty { bare }.replace("\\\"", "\"")
                    elements += DiagramElement(
                        index, alias.ifEmpty { label }, label, type, color.ifEmpty { null },
                        stereotype.ifEmpty { null }, containers.lastOrNull(), elements.size,
                    )
                    if (opens.isNotEmpty()) containers += index
                }
                relation != null -> {
                    val (from, arrow, to, label) = relation.destructured
                    relations += DiagramRelation(index, from, to, arrow, label, arrowColor.find(arrow)?.value,
                        if ("--" in arrow || "dashed" in arrow) "Пунктирная" else "Сплошная", "bold" in arrow)
                }
                else -> {
                    directives += DiagramDirective(index, lines[index], containers.lastOrNull())
                    if (line == "}" && containers.isNotEmpty()) containers.removeAt(containers.lastIndex)
                }
            }
            index++
        }
        val kind = elements.firstNotNullOfOrNull { elementKinds[it.type] } ?: DiagramKind.Unknown
        DiagramDocument(kind, elements, relations, notes, directives, source)
    }

    override fun apply(document: DiagramDocument, edit: DiagramEdit): Result<DiagramDocument> = runCatching {
        if (edit is DiagramEdit.ReplaceSource) return read(edit.source)
        val lines = document.source.split('\n').toMutableList()
        val ending = if ("\r\n" in document.source) "\r" else ""
        fun insert(line: String) {
            val end = lines.indexOfLast { it.trim().equals("@enduml", true) }
            require(end >= 0) { "Добавьте @enduml в конце исходника" }
            lines.add(end, line + ending)
        }
        fun replace(index: Int, text: String) {
            val previous = lines[index]
            lines[index] = previous.takeWhile { it == ' ' || it == '\t' } + text + if (previous.endsWith('\r')) "\r" else ""
        }
        fun element(index: Int) = document.elements.first { it.id == index }
        fun relation(index: Int) = document.relations.first { it.id == index }
        fun note(index: Int) = document.notes.first { it.id == index }
        fun remove(indices: Iterable<Int>) = indices.toSet().sortedDescending().forEach { lines.removeAt(it) }
        when (edit) {
            is DiagramEdit.AddElement -> {
                require(edit.type in elementKinds && (document.kind == DiagramKind.Unknown || elementKinds[edit.type] == document.kind)) {
                    "Этот тип элемента недоступен для текущей схемы"
                }
                val name = elementName(edit.name, document)
                val alias = generateSequence(document.elements.size + 1) { it + 1 }.map { "element" + it }
                    .first { candidate -> document.elements.none { it.name == candidate } }
                insert(edit.type + " " + quotedName(name) + " as " + alias)
            }
            is DiagramEdit.RemoveElement -> {
                val target = element(edit.id)
                require(document.elements.size > 1) { "Нельзя удалить последний элемент" }
                require(document.elements.none { it.containerId == target.id } && !lines[target.id].trimEnd().endsWith('{')) {
                    "Удалите контейнер вручную в исходнике"
                }
                val related = document.relations.filter { it.from == target.name || it.to == target.name }.map { it.id }
                val attached = document.notes.filter { it.anchorId == target.name }.flatMap { it.id..it.lastLine }
                remove(listOf(target.id) + related + attached)
            }
            is DiagramEdit.RenameElement -> {
                val target = element(edit.id)
                val name = elementName(edit.name, document, target.id)
                replace(target.id, declaration(target, name, target.color, lines[target.id]))
            }
            is DiagramEdit.MoveElement -> {
                val target = element(edit.id)
                require(document.kind == DiagramKind.Sequence) { "Порядок определяется исходником" }
                val other = document.elements.getOrNull(target.order + edit.offset)
                if (other != null && other.containerId == target.containerId) {
                    val declaration = lines[target.id]
                    lines[target.id] = lines[other.id]
                    lines[other.id] = declaration
                }
            }
            is DiagramEdit.SetElementColor -> {
                val target = element(edit.id)
                replace(target.id, declaration(target, target.display, checkedColor(edit.color), lines[target.id]))
            }
            is DiagramEdit.AddRelation -> {
                require(edit.from != edit.to) { "Выберите разные компоненты" }
                require(document.relations.none { it.from == edit.from && it.to == edit.to && it.label == edit.label }) {
                    "Такая связь уже существует"
                }
                require(document.elements.any { it.name == edit.from } && document.elements.any { it.name == edit.to })
                insert(relationText(edit.from, edit.to, edit.arrow, edit.label, edit.color))
            }
            is DiagramEdit.UpdateRelation -> {
                val target = relation(edit.id)
                replace(target.id, relationText(target.from, target.to, edit.arrow, edit.label, edit.color))
            }
            is DiagramEdit.RemoveRelation -> lines.removeAt(edit.id)
            is DiagramEdit.SetNote -> {
                require(document.elements.any { it.name == edit.anchor })
                val text = edit.text.trim()
                require(text.isNotEmpty() && '\n' !in text && '\r' !in text) { "Введите текст метки в одну строку" }
                val current = edit.id?.let(::note)
                val newLine = "note " + (current?.side ?: "over") + " " + edit.anchor + " : " + text
                if (current == null) insert(newLine) else {
                    replace(current.id, newLine)
                    remove(current.id + 1..current.lastLine)
                }
            }
            is DiagramEdit.RemoveNote -> note(edit.id).let { remove(it.id..it.lastLine) }
            is DiagramEdit.MoveNote -> {
                require(document.elements.any { it.name == edit.anchor })
                val target = note(edit.id)
                replace(target.id, "note " + target.side + " " + edit.anchor +
                    if (target.lastLine == target.id) " : " + target.text else "")
            }
            is DiagramEdit.ReplaceSource -> error("Handled before editing lines")
        }
        read(lines.joinToString("\n")).getOrThrow()
    }

    private fun elementName(value: String, document: DiagramDocument, except: Int? = null): String {
        val name = value.trim()
        require(name.isNotEmpty() && name.none { it.isISOControl() }) { "Введите имя компонента" }
        require(document.elements.none { it.id != except && (it.display == name || it.name == name) }) {
            "Компонент с таким именем уже существует"
        }
        return name
    }

    private fun declaration(element: DiagramElement, label: String, color: String?, previous: String): String =
        element.type + " " + quotedName(label) + " as " + element.name +
            (element.stereotype?.let { " " + it } ?: "") + (color?.let { " " + it } ?: "") +
            if (previous.trimEnd().endsWith('{')) " {" else ""

    private fun relationText(from: String, to: String, arrow: String, label: String, color: String?): String {
        require(arrow.isNotBlank() && arrow.none { it.isWhitespace() })
        require('\n' !in label && '\r' !in label) { "Введите подпись в одну строку" }
        val displayArrow = checkedColor(color)?.let { tint ->
            val head = arrow.indexOfLast { it == '-' || it == '.' || it == '=' }
            if (head < 0) arrow else arrow.substring(0, head + 1) + "[" + tint + "]" + arrow.substring(head + 1)
        } ?: arrow
        return from + " " + displayArrow + " " + to + if (label.isNotBlank()) " : " + label.trim() else ""
    }

    private fun checkedColor(value: String?): String? {
        val color = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        require(colorPattern.matches(color)) { "Укажите цвет PlantUML, например #E5D9F5" }
        return color
    }

    private fun quotedName(name: String): String = "\"" + name.replace("\"", "\\\"") + "\""

    private companion object {

        val elementKinds = mapOf(
            "participant" to DiagramKind.Sequence, "actor" to DiagramKind.Sequence, "boundary" to DiagramKind.Sequence,
            "control" to DiagramKind.Sequence, "entity" to DiagramKind.Sequence, "database" to DiagramKind.Sequence,
            "collections" to DiagramKind.Sequence, "queue" to DiagramKind.Sequence,
            "class" to DiagramKind.Class, "interface" to DiagramKind.Class, "enum" to DiagramKind.Class,
            "state" to DiagramKind.State, "activity" to DiagramKind.Activity, "component" to DiagramKind.Component,
            "package" to DiagramKind.Component, "rectangle" to DiagramKind.Component,
            "object" to DiagramKind.Object, "node" to DiagramKind.Deployment,
        )
        val elementPattern = Regex(
            """(participant|actor|boundary|control|entity|database|collections|queue|class|interface|enum|state|activity|component|package|rectangle|object|node)\s+(?:"((?:\\.|[^"])*)"|([\w.]+))(?:\s+as\s+([\w.]+))?(?:\s+(<<[^>]+>>))?(?:\s+(#[\w]+))?\s*(\{)?""",
        )
        val relationPattern = Regex("""([\w.]+)\s*([<ox*|]?(?:[-.=]+)(?:\[[^\]]+])?(?:[-.=]*)(?:[<>ox*|]+)?)\s*([\w.]+)(?:\s*:\s*(.*))?""")
        val notePattern = Regex("""note\s+(over|left of|right of)\s+([\w.]+)(?:\s*:\s*(.*))?""", RegexOption.IGNORE_CASE)
        val colorPattern = Regex("#[A-Za-z0-9]+")
        val arrowColor = Regex("#[A-Za-z0-9]+")
    }
}
