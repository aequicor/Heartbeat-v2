package io.github.aequicor.heartbeat.features.skillbuilder.data.mapper

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

private const val ContextLines = 3

/** Null denotes an absent file. Empty files still need creation or deletion metadata without a hunk. */
internal fun toCompactPatch(
    path: String,
    before: String?,
    after: String?,
    executable: Boolean = false,
): String = buildString {
    if (before == after) return@buildString
    append(toPatchHeader(path, created = before == null, deleted = after == null, executable = executable))
    val lines = Hypothesis.diff(before.orEmpty(), after.orEmpty())
    var old = 0
    var new = 0
    var cursor = 0
    for (range in lines.toHunks()) {
        val skipped = range.first - cursor
        old += skipped
        new += skipped
        val body = lines.subList(range.first, range.last + 1)
        val removed = body.count { it.first != '+' }
        val added = body.count { it.first != '-' }
        val oldStart = if (removed == 0) old else old + 1
        val newStart = if (added == 0) new else new + 1
        appendLine("@@ -$oldStart,$removed +$newStart,$added @@")
        for ((kind, line) in body) {
            append(kind).append(line)
            if (!line.endsWith('\n')) appendLine("\n\\ No newline at end of file")
        }
        old += removed
        new += added
        cursor = range.last + 1
    }
}

private fun toPatchHeader(path: String, created: Boolean, deleted: Boolean, executable: Boolean): String = buildString {
    // This delimiter is necessary after creating or deleting an empty file: it has no hunk to close it.
    appendLine("diff --git a/$path b/$path")
    if (created || deleted) {
        val mode = if (executable) "100755" else "100644"
        appendLine(if (created) "new file mode $mode" else "deleted file mode $mode")
    }
    appendLine(if (created) "--- /dev/null" else "--- a/$path")
    appendLine(if (deleted) "+++ /dev/null" else "+++ b/$path")
}

private fun List<Pair<Char, String>>.toHunks(): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    for (index in indices) {
        if (this[index].first == ' ') continue
        val start = (index - ContextLines).coerceAtLeast(0)
        val end = (index + ContextLines).coerceAtMost(lastIndex)
        val previous = ranges.lastOrNull()
        if (previous == null || start > previous.last + 1) ranges.add(start..end)
        else ranges[ranges.lastIndex] = previous.first..end
    }
    return ranges
}
