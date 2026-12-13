package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

private const val ContextLines = 3
private const val MinimumHiddenLines = 3

/** Indices always refer to the complete diff, even while a range is folded. */
internal data class DiffBlock(val start: Int, val endExclusive: Int, val foldable: Boolean) {

    val count: Int get() = endExclusive - start
}

internal fun diffBlocks(lines: List<Pair<Char, String>>): List<DiffBlock> =
    diffBlocks(lines.size) { lines[it].first == ' ' }

internal fun diffBlocks(size: Int, isUnchanged: (Int) -> Boolean): List<DiffBlock> = buildList {
    var visible = 0
    var cursor = 0
    while (cursor < size) {
        if (!isUnchanged(cursor)) {
            cursor++
            continue
        }
        val start = cursor
        while (cursor < size && isUnchanged(cursor)) cursor++
        val from = if (start == 0) start else start + ContextLines
        val to = if (cursor == size) cursor else cursor - ContextLines
        if (to - from >= MinimumHiddenLines) {
            if (visible < from) add(DiffBlock(visible, from, foldable = false))
            add(DiffBlock(from, to, foldable = true))
            visible = to
        }
    }
    if (visible < size) add(DiffBlock(visible, size, foldable = false))
}
