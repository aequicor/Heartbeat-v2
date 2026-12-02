package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

/** Read-only index of recognized declarations in one revision of a mixed PlantUML document. */
public class PlantUmlNavigation private constructor(public val roots: List<Row>) {

    public data class Row(
        val id: String,
        val label: String,
        val kind: Kind,
        val line: Int? = null,
        val reference: String? = null,
        val detail: String = "",
        val endpoints: List<String> = emptyList(),
        val children: List<Row> = emptyList(),
    )

    public enum class Kind { Group, Container, Element, Field, Relation }

    public val byId: Map<String, Row> = sequence {
        val pending = ArrayDeque(roots)
        while (pending.isNotEmpty()) {
            val row = pending.removeFirst()
            yield(row)
            pending.addAll(row.children)
        }
    }.associateBy(Row::id)

    public companion object {

        private val block = Regex("""(?i)^@start(\w+)\b""")
        private val declaration = Regex(
            """^(actor|usecase|node|component|package|rectangle|entity|map|class|interface|object|state|database|folder|artifact|frame|cloud)\s+(?:"([^"]+)"|([\w.]+))(?:\s+as\s+([\w.]+))?""",
            RegexOption.IGNORE_CASE,
        )
        private val field = Regex("""^\*?\s*([\w.]+)\s*:\s*(.+)$""")
        private val relation = Regex("""^([\w.]+)\s+([<>xo*|{}.+\-\[\]a-zA-Z]+)\s+([\w.]+)(?:\s*:\s*(.+))?$""")
        private val mixedDirective = Regex("""(?im)^\s*allow_?mixing\s*(?:'.*)?$""")

        public fun isSourceMode(source: String): Boolean {
            val starts = source.lineSequence().map { it.trimStart() }.mapNotNull { block.find(it)?.groupValues?.get(1) }.toList()
            if (starts.size > 1 || starts.any { !it.equals("uml", true) } || mixedDirective.containsMatchIn(source)) return true
            val kinds = source.lineSequence().mapNotNull { declaration.find(it.trim())?.groupValues?.get(1)?.lowercase() }.toSet()
            return "usecase" in kinds || "map" in kinds || "entity" in kinds ||
                listOf(setOf("class", "interface", "object"), setOf("state"), setOf("node", "component"))
                    .count { family -> kinds.any(family::contains) } > 1
        }

        public fun read(source: String): PlantUmlNavigation {
            val stack = mutableListOf<Declaration>()
            val root = mutableListOf<Declaration>()
            val relations = mutableListOf<Pair<Int, MatchResult>>()
            var comment = false
            source.lineSequence().forEachIndexed { index, raw ->
                val text = raw.trim()
                if (text.startsWith("/'")) comment = true
                if (comment) {
                    if (text.endsWith("'/")) comment = false
                    return@forEachIndexed
                }
                if (text.startsWith("}")) {
                    stack.removeLastOrNull()
                    return@forEachIndexed
                }
                val parent = stack.lastOrNull()
                val matched = declaration.find(text)
                if (matched != null) {
                    val (type, quoted, bare, alias) = matched.destructured
                    val name = quoted.ifEmpty { bare }
                    val key = alias.ifEmpty { bare.ifEmpty { name } }
                    val location = listOfNotNull(parent?.row?.reference, key).joinToString(".")
                    val kind = if (text.endsWith("{")) Kind.Container else Kind.Element
                    val entry = Declaration(type.lowercase(), key, Row("$type:$location", name, kind, index, location))
                    (parent?.children ?: root).add(entry)
                    if (kind == Kind.Container) stack.add(entry)
                } else if (parent?.type == "map" && "=>" in text) {
                    parent.addField(text.substringBefore("=>").trim(), text.substringAfter("=>").trim(), index)
                } else if (parent?.type == "entity") {
                    field.matchEntire(text)?.let { match ->
                        val (label, type) = match.destructured
                        parent.addField(label, Regex("<<(PK|FK)>>").find(type)?.groupValues?.get(1) ?: type.trim(), index)
                    }
                } else {
                    relation.matchEntire(text)?.takeUnless { "[hidden]" in it.groupValues[2] }?.let { relations.add(index to it) }
                }
            }
            val declarations = root.flatMap(Declaration::flatten)
            val unique = declarations.groupBy { it.alias }.mapNotNull { (alias, entries) ->
                entries.singleOrNull()?.let { alias to it }
            }.toMap()
            val uniqueIds = declarations.groupingBy { it.row.id }.eachCount()
            fun materialize(entry: Declaration): Row? =
                entry.row.takeIf { uniqueIds[it.id] == 1 }?.copy(children = entry.children.mapNotNull(::materialize))
            fun group(id: String, title: String, children: List<Row>) = Row(id, title, Kind.Group, children = children)
            fun entries(types: Set<String>) = declarations.filter { it.type in types }.mapNotNull(::materialize)
            val links = relations.mapNotNull { (line, match) ->
                val (from, arrow, to, label) = match.destructured
                val first = unique[from] ?: return@mapNotNull null
                val second = unique[to] ?: return@mapNotNull null
                if (first.row.reference?.substringBefore('.') == second.row.reference?.substringBefore('.')) return@mapNotNull null
                val reverse = '<' in arrow && '>' !in arrow
                val start = if (reverse) second else first
                val end = if (reverse) first else second
                Row("edge:${start.row.id}:${end.row.id}:$arrow:$label", start.row.label, Kind.Relation, line,
                    detail = "→ ${end.row.label}", endpoints = listOfNotNull(start.row.reference, end.row.reference))
            }.groupBy(Row::id).values.mapNotNull { it.singleOrNull() }
            val systems = root.filter { it.type in setOf("node", "component", "package", "rectangle", "database", "folder", "artifact", "frame", "cloud") }
                .filterNot { entry -> entry.children.isNotEmpty() &&
                    entry.children.all { it.type in setOf("usecase", "actor", "entity", "map") } }
                .mapNotNull(::materialize)
            return PlantUmlNavigation(listOf(
                group("roles", "Роли", entries(setOf("actor"))),
                group("cases", "Варианты использования", entries(setOf("usecase"))),
                group("systems", "Системы", systems),
                group("data", "ER-модель", entries(setOf("entity"))),
                group("tables", "Таблицы правил", entries(setOf("map"))),
                group("links", "Связи между ветками", links),
                group("elements", "Элементы", entries(setOf("class", "interface", "object", "state"))),
            ).filter { it.children.isNotEmpty() })
        }
    }

    private class Declaration(val type: String, val alias: String, val row: Row) {

        val children = mutableListOf<Declaration>()

        fun addField(label: String, value: String, line: Int) {
            children.add(Declaration("field", label, Row(
                "${row.id}:$label", label, Kind.Field, line,
                reference = row.reference, detail = value,
            )))
        }

        fun flatten(): List<Declaration> = listOf(this) + children.flatMap(Declaration::flatten)
    }
}
