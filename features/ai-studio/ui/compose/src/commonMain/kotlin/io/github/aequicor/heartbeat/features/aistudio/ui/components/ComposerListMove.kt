package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** The target row, existing children and both numbering runs are resolved before editing. */
internal class ComposerListMove(
    private val document: ComposerListDocument,
    private val row: ComposerListItem,
    selection: TextRange,
) {
    private val parent = document.parentOf(row)
    private val group = document.siblings(row).dropWhile { it !== row }
        .takeWhile { it === row || it.line < selection.max }
    private val changes = ComposerListChanges(document)

    fun indent(buffer: TextFieldBuffer, preferred: ComposerListStyle?) {
        val previous = document.previousSibling(row) ?: return
        val last = document.items.lastOrNull { document.parentOf(it) === previous }
        val target = targetStyle(last, preferred)
        if (target != ComposerListStyle.Path || previous.number != null) {
            attach(buffer, previous, last, target)
        }
    }

    private fun attach(
        buffer: TextFieldBuffer,
        previous: ComposerListItem,
        last: ComposerListItem?,
        target: ComposerListStyle,
    ) {
        val depth = previous.depth + previous.indentSize
        val delimiter = last?.marker?.lastOrNull()?.takeIf { last.style == target } ?: target.delimiter
        val path = if (target == ComposerListStyle.Path) previous.token else ""
        val start = last?.takeIf { it.style == target }?.number ?: 0
        if (target.format(start + group.size) == null) {
            document.overflow = last ?: previous
            return
        }
        for ((index, item) in group.withIndex()) {
            val marker = if (target.ordered && item.style.ordered) {
                pathPrefix(path) + checkNotNull(target.format(start + index + 1)) + delimiter
            } else item.marker
            changes.rewrite(item, marker, depth)
        }
        document.renumber(group.last(), -group.size, buffer)
        changes.applyTo(buffer)
    }

    private fun targetStyle(last: ComposerListItem?, preferred: ComposerListStyle?) = when {
        !row.style.ordered -> row.style
        last?.style?.ordered == true -> last.style
        preferred == ComposerListStyle.Path || row.style == ComposerListStyle.Path -> ComposerListStyle.Path
        preferred != null -> preferred
        else -> ComposerListStyle.automatic(row.level + 1)
    }

    fun outdent(buffer: TextFieldBuffer) {
        val owner = parent ?: return
        val start = owner.number
        for ((index, item) in group.withIndex()) {
            val marker = if (start != null && item.style.ordered) {
                owner.numbered(start + index + 1)
            } else item.marker
            changes.rewrite(item, marker, owner.depth)
        }
        if (start != null && row.style.ordered) {
            if (owner.style.format(start + group.size) == null) {
                document.overflow = owner
                return
            }
            document.renumber(owner, group.size, buffer)
        }
        val last = group.last()
        val marker = if (start != null && last.style.ordered) owner.numbered(start + group.size) else last.marker
        adoptTail(last, owner, marker)
        if (document.overflow == null) changes.applyTo(buffer)
    }

    // Keep linear order. The siblings after the lifted row are now its children.
    private fun adoptTail(last: ComposerListItem, owner: ComposerListItem, marker: String) {
        val current = document.items.lastOrNull { document.parentOf(it) === last }
        val depth = owner.depth + marker.length + last.space.length
        val siblings = document.siblings(last).dropWhile { it !== last }.drop(1)
        var previous = last
        var next = current?.number ?: 0
        var continuous = true
        for (child in siblings) {
            if (document.previousSibling(child) !== previous) break
            continuous = continuous && child.followsSibling(previous)
            val number = if (continuous) ++next else child.number
            val label = child.adoptedMarker(marker, number)
            changes.rewrite(child, label, depth)
            previous = child
        }
    }
}

internal fun ComposerListDocument.siblings(row: ComposerListItem): List<ComposerListItem> {
    val parent = parentOf(row)
    return items.filter { parentOf(it) === parent && row.quote == it.quote && row.depth == it.depth }
}

private fun ComposerListItem.followsSibling(other: ComposerListItem): Boolean =
    style == other.style && marker.last() == other.marker.last() && number == other.number?.plus(1)

private fun ComposerListItem.adoptedMarker(owner: String, value: Int?): String = when {
    !style.ordered -> marker
    style == ComposerListStyle.Path && value != null -> "${owner.dropLast(1)}.$value."
    value != null -> numbered(value)
    else -> marker
}
