package io.github.aequicor.heartbeat.features.acp.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MaxJsonNodes = 64
private const val MaxPathLength = 512
private val PatchFile = Regex("""(?m)^\*\*\* (?:Add|Update|Delete) File: (.+?)\s*$""")
private val PatchMove = Regex("""(?m)^\*\*\* Move to: (.+?)\s*$""")

/**
 * DSH reports `apply_patch` as an edit tool without `locations` or `file_path`. The affected paths
 * exist only in the patch text, so journal ownership must be reconstructed from it.
 */
internal fun JsonElement?.patchPaths(): List<String> = buildSet {
    collectPatchPaths(this@patchPaths, this, 0)
}.toList()

private fun collectPatchPaths(element: JsonElement?, target: MutableSet<String>, depth: Int) {
    if (element == null || depth > MaxJsonNodes) return
    when (element) {
        is JsonPrimitive -> if (element.isString) target.addAll(element.content.patchPathsFromText())
        is JsonObject -> element.values.forEach { collectPatchPaths(it, target, depth + 1) }
        is JsonArray -> element.forEach { collectPatchPaths(it, target, depth + 1) }
        else -> Unit
    }
}

private fun String.patchPathsFromText(): List<String> {
    // A double-encoded payload can still contain literal \n sequences.
    val text = replace("\\n", "\n")
    return listOf(PatchFile, PatchMove).flatMap { pattern ->
        pattern.findAll(text).mapNotNull { match ->
            match.groupValues[1].trim().trim('"', '\'').takeIf {
                it.isNotBlank() && it.length <= MaxPathLength && it.none(Char::isISOControl)
            }
        }
    }
}
