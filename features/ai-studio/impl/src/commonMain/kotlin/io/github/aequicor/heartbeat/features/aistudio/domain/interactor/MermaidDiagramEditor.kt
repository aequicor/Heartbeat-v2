package io.github.aequicor.heartbeat.features.aistudio.domain.interactor

import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramDocument
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramElement
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramKind
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramNote
import io.github.aequicor.heartbeat.features.aistudio.domain.model.diagram.DiagramRelation

/** Structured commands accept complete statements from a small, losslessly editable Mermaid subset. */
internal class MermaidDiagramEditor private constructor(
    val document: DiagramDocument,
    private val nodes: List<Node>,
    private val flowLinks: Map<Int, Pair<Node, Node>>,
) {

    private val sequence = document.kind == DiagramKind.Sequence

    fun addNode(label: String): String {
        val value = componentLabel(label)
        val alias = generateSequence(document.elements.size + 1) { it + 1 }
            .map { "node" + it }.first { candidate -> nodes.none { it.alias == candidate } }
        return insert(if (sequence) "participant $alias as ${sequenceLabel(value)}" else "$alias[${flowLabel(value)}]")
    }

    fun rename(alias: String, label: String): String {
        val value = componentLabel(label)
        val target = nodes.lastOrNull { it.alias == alias && it.label != null } ?: nodes.first { it.alias == alias }
        val replacement = if (sequence) {
            "${target.raw.takeWhile { !it.isWhitespace() }} $alias as ${sequenceLabel(value)}"
        } else {
            val shape = target.raw.removePrefix(alias)
            val (open, close) = shapes.firstOrNull { (a, b) -> shape.startsWith(a) && shape.endsWith(b) }
                ?: ("[" to "]")
            alias + open + flowLabel(value) + close
        }
        return change(target.line) { it.replaceRange(target.range, replacement) }
    }

    private fun componentLabel(label: String): String = label.trim().also {
        require(it.isNotEmpty() && it.none(Char::isISOControl)) { "Введите имя компонента" }
    }

    fun removeNode(alias: String): String {
        require(document.elements.size > 1) { "Нельзя удалить последний компонент" }
        require(document.relations.none { it.from == alias || it.to == alias } &&
            document.notes.none { it.anchorId == alias }) { "Сначала удалите связи и метки компонента" }
        val removed = nodes.filter { it.alias == alias }.map(Node::line).toSet()
        return document.source.split('\n').filterIndexed { index, _ -> index !in removed }.joinToString("\n")
    }

    fun changeRelation(line: Int?, from: String, to: String, label: String, dashed: Boolean?): String {
        require(document.elements.any { it.name == from } && document.elements.any { it.name == to }) {
            "Выберите компоненты связи"
        }
        require(label.none(Char::isISOControl)) { "Введите подпись в одну строку" }
        val arrow = when (dashed) {
            true -> if (sequence) "-->>" else "-.->"
            false -> if (sequence) "->>" else "-->"
            null -> document.relations.firstOrNull { it.id == line }?.arrow ?: if (sequence) "->>" else "-->"
        }
        val text = if (sequence) {
            "$from$arrow$to: ${sequenceLabel(label.trim())}"
        } else {
            val (start, end) = flowLinks[line] ?: (null to null)
            val suffix = if (label.isBlank()) "" else "|${flowLabel(label.trim())}|"
            "${start?.raw ?: from} $arrow$suffix ${end?.raw ?: to}"
        }
        return if (line == null) insert(text) else replace(line, text)
    }

    fun changeNote(line: Int?, alias: String, label: String): String {
        require(sequence && document.elements.any { it.name == alias })
        val value = label.trim()
        require(value.isNotEmpty() && value.none(Char::isISOControl)) { "Введите текст метки в одну строку" }
        val side = document.notes.firstOrNull { it.id == line }?.side ?: "over"
        val text = "Note $side $alias: ${sequenceLabel(value)}"
        return if (line == null) insert(text) else replace(line, text)
    }

    fun removeRelation(line: Int): String {
        val pair = flowLinks[line] ?: return change(line) { null }
        return change(line) { previous ->
            val indent = previous.takeWhile { it == ' ' || it == '\t' }
            val content = listOf(pair.first, pair.second).distinctBy(Node::raw)
                .joinToString(lineEnding) { indent + it.raw }
            content + if (previous.endsWith('\r')) "\r" else ""
        }
    }

    fun removeNote(line: Int): String = change(line) { null }

    private val lineEnding get() = if ("\r\n" in document.source) "\r\n" else "\n"

    private fun insert(text: String): String {
        val lines = document.source.split('\n').toMutableList()
        val index = lines.indexOfLast { it.isNotBlank() } + 1
        val previous = lines[index - 1]
        if (index == lines.size) return document.source + lineEnding + text
        lines.add(index, text + if (previous.endsWith('\r')) "\r" else "")
        return lines.joinToString("\n")
    }

    private fun replace(line: Int, text: String): String = change(line) { previous ->
        previous.takeWhile { it == ' ' || it == '\t' } + text + if (previous.endsWith('\r')) "\r" else ""
    }

    private fun change(line: Int, update: (String) -> String?): String {
        val lines = document.source.split('\n').toMutableList()
        val replacement = update(lines[line])
        if (replacement == null) lines.removeAt(line) else lines[line] = replacement
        return lines.joinToString("\n")
    }

    private data class Node(
        val line: Int, val alias: String, val label: String?, val raw: String, val range: IntRange,
    )

    companion object {

        private const val Identifier = "[A-Za-z_][A-Za-z0-9_]*"
        private const val FlowArrow = "(?:-->|-\\.->|==>|---)"
        private const val SequenceArrow = "(?:-->>|->>|-->|->|--x|-x|--\\)|-\\))"
        private val shapes = listOf("((" to "))", "([" to "])", "[" to "]", "(" to ")", "{" to "}")
        private val label = """"[^"\r\n]*"|[^\[\](){}"<>|;]+"""
        private val flowShape = shapes.joinToString("|", "(?:", ")") { (a, b) ->
            Regex.escape(a) + "(?:$label)" + Regex.escape(b)
        }
        private val flowNode = "($Identifier)($flowShape)?"
        private val nodePattern = Regex(flowNode)
        private val flowHeader = Regex("(?:flowchart|graph)\\s+(?:TB|TD|BT|RL|LR)")
        private val flowRelation = Regex("($flowNode)\\s*($FlowArrow)\\s*(?:\\|($label)\\|\\s*)?($flowNode)")
        private val participant = Regex("(?:actor|participant)\\s+($Identifier)(?:\\s+as\\s+(.*))?")
        private val message = Regex("($Identifier)\\s*($SequenceArrow)\\s*($Identifier)\\s*:\\s*(.*)")
        private val note = Regex(
            "note\\s+(over|left of|right of)\\s+($Identifier)\\s*:\\s*(.*)", RegexOption.IGNORE_CASE,
        )
        private val sequenceEntity = Regex("#(?:35|59);")
        private val reserved = setOf("end", "subgraph", "direction", "style", "class", "classDef", "click", "linkStyle")

        fun read(source: String): MermaidDiagramEditor? {
            if (source.length > 32_768) return null
            val lines = source.split('\n')
            val headerIndex = lines.indexOfFirst { it.isNotBlank() && !it.trimStart().startsWith("%%") }
            val header = lines.getOrNull(headerIndex)?.trim()?.removeSuffix(";") ?: return null
            val sequence = header == "sequenceDiagram"
            if (!sequence && !flowHeader.matches(header)) return null
            val nodes = mutableListOf<Node>()
            val relations = mutableListOf<DiagramRelation>()
            val notes = mutableListOf<DiagramNote>()
            val flowLinks = mutableMapOf<Int, Pair<Node, Node>>()
            for (index in headerIndex + 1 until lines.size) {
                val raw = lines[index]
                val statement = raw.trim().let { if (sequence) it else it.removeSuffix(";").trimEnd() }
                if (statement.isBlank() || statement.startsWith("%%")) continue
                val offset = raw.indexOf(statement)
                if (sequence) {
                    if (';' in statement.replace(sequenceEntity, "")) return null
                    val actor = participant.matchEntire(statement)
                    val link = message.matchEntire(statement)
                    val annotation = note.matchEntire(statement)
                    when {
                        actor != null -> {
                            val name = actor.groups[2]?.value?.let(::decodeSequenceLabel)
                            nodes += actor.toNode(index, offset, name)
                        }
                        link != null -> {
                            relations += relation(index, link.groupValues[1], link.groupValues[2],
                                link.groupValues[3], decodeSequenceLabel(link.groupValues[4]))
                        }
                        annotation != null -> notes += DiagramNote(index, annotation.groupValues[2],
                            annotation.groupValues[1], decodeSequenceLabel(annotation.groupValues[3]), index)
                        else -> return null
                    }
                } else {
                    val link = flowRelation.matchEntire(statement)
                    val node = nodePattern.matchEntire(statement)
                    when {
                        link != null -> {
                            val start = flowNode(index, link.groups[1]!!, offset)
                            val end = flowNode(index, link.groups[6]!!, offset)
                            nodes += start
                            nodes += end
                            flowLinks[index] = start to end
                            relations += relation(index, start.alias, link.groupValues[4], end.alias,
                                decodeFlowLabel(link.groupValues[5]))
                        }
                        node != null -> nodes += flowNode(index, node.groups[0]!!, offset)
                        else -> return null
                    }
                }
            }
            if (!sequence && nodes.any { it.alias in reserved }) return null
            val aliases = nodes.mapTo(mutableSetOf(), Node::alias)
            if (sequence && (aliases.size != nodes.size ||
                    relations.any { it.from !in aliases || it.to !in aliases } ||
                    notes.any { it.anchorId !in aliases })) return null
            val elements = nodes.groupBy(Node::alias).entries.mapIndexed { order, (alias, occurrences) ->
                val chosen = occurrences.lastOrNull { it.label != null } ?: occurrences.first()
                DiagramElement(chosen.line, alias, chosen.label ?: alias, "", null, null, null, order)
            }
            val kind = if (sequence) DiagramKind.Sequence else DiagramKind.Activity
            return MermaidDiagramEditor(DiagramDocument(kind, elements, relations, notes, emptyList(), source),
                nodes, flowLinks)
        }

        private fun relation(line: Int, from: String, arrow: String, to: String, label: String) =
            DiagramRelation(line, from, to, arrow, label, null, "", false)

        private fun flowNode(line: Int, group: MatchGroup, offset: Int): Node {
            val match = nodePattern.matchEntire(group.value) ?: error("Invalid node")
            val shape = match.groupValues[2]
            val boundaries = shapes.firstOrNull { (a, b) -> shape.startsWith(a) && shape.endsWith(b) }
            val name = boundaries?.let { (a, b) -> decodeFlowLabel(shape.removePrefix(a).removeSuffix(b)) }
            return match.toNode(line, offset + group.range.first, name)
        }

        private fun MatchResult.toNode(line: Int, offset: Int, label: String?) =
            Node(line, groupValues[1], label, value, (range.first + offset)..(range.last + offset))

        private fun flowLabel(text: String): String = buildString {
            append('"')
            for (character in text) append(when (character) {
                '"' -> "#quot;"
                '|' -> "#124;"
                ';' -> "#59;"
                '#' -> "#35;"
                else -> character.toString()
            })
            append('"')
        }

        private fun decodeFlowLabel(text: String): String =
            Regex("#(?:quot|124|59|35);").replace(text.trim().removeSurrounding("\"")) {
                when (it.value) {
                    "#quot;" -> "\""
                    "#124;" -> "|"
                    "#59;" -> ";"
                    else -> "#"
                }
            }

        private fun sequenceLabel(text: String): String = buildString {
            for (character in text) append(when (character) {
                '#' -> "#35;"
                ';' -> "#59;"
                else -> character.toString()
            })
        }

        private fun decodeSequenceLabel(text: String): String =
            sequenceEntity.replace(text) { if (it.value == "#35;") "#" else ";" }
    }
}
