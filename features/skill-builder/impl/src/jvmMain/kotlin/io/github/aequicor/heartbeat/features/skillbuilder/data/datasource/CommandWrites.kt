package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import java.nio.file.InvalidPathException
import java.nio.file.Path

private val PathBinding = Regex("""^([a-zA-Z_]\w*)\s*=\s*(.+)$""")
private val LiteralPath = Regex("""^(?:(?:pathlib\.)?Path\(\s*)?['"]([^'"\r\n]+)['"]\s*\)?$""")
private val FileCall = Regex("""^(.+?)\.(?:write_text|write_bytes|unlink|touch)\s*\(""")
private val WriteOpen = Regex("""^(?:with\s+)?open\(([^,]+),\s*(?:mode\s*=\s*)?['"][wax][bt+]*['"]""")
private val Redirect = Regex("""(?m)^\s*(?:cat|printf|echo)\b[^\n;|]*?\s+>>?\s*['"]?([^\s'"<>;&|]+)""")
private val Patch = Regex("""(?m)^\*\*\* (?:Update|Add|Delete|Move to) File: (.+)$""")
private val Ignored = setOf(".git", ".gradle", ".kotlin", ".idea", "build", "node_modules", ".tmp")

/** Some ACP adapters report script edits only as command calls, without a separate edit receipt. */
internal fun ToolCall.commandWrites(directory: Path): Set<String> {
    if (kind != ToolCallKind.EXECUTE) return setOf()
    val commandText = command ?: title
    val cwd = workingDirectory?.let(::safePath) ?: directory
    val script = commandText.replace("\\\"", "\"").replace("'\\''", "'")
    val paths = buildSet {
        if (script.contains("apply_patch")) Patch.findAll(script).forEach { add(it.groupValues[1]) }
        Redirect.findAll(script).forEach { add(it.groupValues[1]) }
        if ("python" in script) addAll(scriptWrites(script))
    }
    return paths.mapNotNull { raw ->
        val file = safePath(raw)?.let { cwd.resolve(it).normalize() }
        file?.takeIf { it != directory && it.startsWith(directory) }
            ?.let { directory.relativize(it) }
            ?.takeIf { path -> path.none { it.toString() in Ignored } }?.toString()
    }.toSet()
}

private fun safePath(text: String): Path? = try {
    Path.of(text)
} catch (_: InvalidPathException) {
    null
}

// Only literal destinations of a write operation qualify. Never infer ownership from a changed Git status.
private fun scriptWrites(script: String): Set<String> = buildSet {
    val bindings = mutableMapOf<String, String>()
    script.lineSequence().flatMap { it.splitToSequence(';') }.forEach { statement ->
        val line = statement.trim()
        val assignment = PathBinding.matchEntire(line)
        if (assignment != null) {
            val (name, expression) = assignment.destructured
            val target = pathExpression(expression, bindings)
            if (target == null) bindings.remove(name) else bindings[name] = target
        } else {
            val call = FileCall.find(line) ?: WriteOpen.find(line)
            call?.let { pathExpression(it.groupValues[1], bindings) }?.let(::add)
        }
    }
}

private fun pathExpression(text: String, bindings: Map<String, String>): String? {
    val value = text.trim()
    val literal = LiteralPath.matchEntire(value)?.groupValues?.get(1)
    if (literal != null) return literal
    val variable = value.substringBefore('/').trim()
    val base = bindings[variable]
    val child = value.substringAfter('/', "").trim()
    return if (base == null || child.isBlank()) base
    else LiteralPath.matchEntire(child)?.let { "$base/${it.groupValues[1]}" }
}
