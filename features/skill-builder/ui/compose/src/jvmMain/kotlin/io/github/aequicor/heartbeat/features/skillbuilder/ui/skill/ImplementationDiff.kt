package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult

/** Each file contributes rows to the surrounding list. The saved diff and its digest are never rewritten. */
internal class ImplementationDiff(artifacts: ExecutionResult.Artifacts?) {

    private val patch = artifacts?.implementationDiff.orEmpty().removeSuffix("\n")
    internal val files = implementationFiles(patch, artifacts?.changedFiles.orEmpty())
    private val sections = files.map { Section(it) }
    val empty: Boolean get() = patch.isEmpty()
    val unlisted = if (files.isEmpty()) {
        val lines = patch.lineSequence().toSet()
        artifacts?.changedFiles.orEmpty().filterNot { name ->
            "--- a/$name" in lines || "+++ b/$name" in lines || "diff --git a/$name b/$name" in lines
        }
    } else listOf()

    private class Section(val file: DiffFile) {

        val state = DiffViewState(DiffFile.Mode.Unified)
        val rows by derivedStateOf { file.rows(state.mode, state.opened) }
    }

    fun appendTo(list: LazyListScope) {
        if (!empty && sections.isEmpty()) {
            // Older or incomplete evidence may not contain paired whole-file sections.
            list.items(patch.lines()) { line ->
                if (line.startsWith("--- a/") || line.startsWith("+++ b/") || line.startsWith("@@ ")) {
                    DisableSelection { SkillCode(line) }
                } else {
                    SkillCode(line, line.startsWith('+'), line.startsWith('-'))
                }
            }
        }
        sections.forEachIndexed { index, section ->
            val file = section.file
            val state = section.state
            val prefix = "diff-$index"
            list.item(key = "$prefix-title") { DiffHeader(file, state) }
            if (state.expanded) {
                val mode = state.mode
                val hint = file.hint(mode)
                if (hint != null) list.item(key = "$prefix-hint") { DiffHint(hint) }
                list.items(section.rows, key = { "$prefix-${it.key}" }) { row ->
                    DiffRow(file, row, mode) {
                        (row as? DiffFile.Gap)?.let { state.toggleContext(it.block.start) }
                    }
                }
            }
        }
    }
}

/** Captures store complete old lines followed by complete new lines, not a ready-made unified patch. */
private fun implementationFiles(patch: String, names: List<String>): List<DiffFile> {
    val lines = patch.lines()
    val headers = lines.indices.filter { index ->
        val line = lines[index]
        line.startsWith("--- a/") && lines.getOrNull(index + 1) == "+++ b/${line.removePrefix("--- a/")}"
    }
    if (headers.firstOrNull() != 0 || headers.map { lines[it].removePrefix("--- a/") } != names) return listOf()
    val files = headers.mapIndexedNotNull { file, start ->
        val end = headers.getOrNull(file + 1) ?: lines.size
        val body = lines.subList(start + 2, end)
        val split = body.indexOfFirst { !it.startsWith('-') }.takeIf { it >= 0 } ?: body.size
        val additions = body.subList(split, body.size)
        if (additions.any { !it.startsWith('+') }) return@mapIndexedNotNull null
        val original = body.subList(0, split).joinToString("\n") { it.drop(1) }
        val updated = additions.joinToString("\n") { it.drop(1) }
        DiffFile(names[file], original, updated)
    }
    return files.takeIf { it.size == names.size }.orEmpty()
}

@Composable
internal fun rememberImplementationDiff(artifacts: ExecutionResult.Artifacts?): ImplementationDiff =
    remember(artifacts?.sha256, artifacts?.implementationDiff, artifacts?.changedFiles) {
        ImplementationDiff(artifacts)
    }
