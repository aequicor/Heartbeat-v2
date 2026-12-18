package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

/** Complete file data used by both the editor and the lazily rendered execution evidence. */
internal class DiffFile(
    val path: String,
    private val before: String?,
    private val after: String?,
    val known: Boolean = true,
) {

    enum class Mode(val label: String) { Unified("Diff"), Before("До"), After("После") }

    sealed interface Row {
        val key: Int
    }

    class Line(
        override val key: Int,
        val kind: Char,
        val text: String,
        val old: Int,
        val new: Int,
        val missingNewline: Boolean,
    ) : Row

    class Hunk(val range: String) : Row {

        override val key = Int.MIN_VALUE
    }

    class Gap(val block: DiffBlock, val expanded: Boolean, val hunk: String?) : Row {

        override val key = -block.start - 1
    }

    val title = when {
        path == "Исходный промпт" -> path
        after == null -> "$path · Удаление"
        known && before == null -> "$path · Создание"
        else -> path
    }
    val lines = numberedLines()
    val added = lines.count { it.kind == '+' }
    val removed = lines.count { it.kind == '-' }
    val digits = (lines.size - minOf(added, removed)).toString().length
    private val blocks = diffBlocks(lines.size) { lines[it].kind == ' ' }
    val highlights = inlineHighlights(lines)

    fun hint(mode: Mode): String? = when {
        !known && after == null -> "Файл будет удалён. Исходное содержимое недоступно."
        !known -> "Исходный файл недоступен для сравнения."
        mode == Mode.Before && before == null -> "Файла не было."
        mode == Mode.After && after == null -> "Файл будет удалён."
        mode == Mode.Before && before.isNullOrEmpty() -> "Пустой файл."
        mode == Mode.After && after.isNullOrEmpty() -> "Пустой файл."
        lines.isEmpty() -> "Пустой файл."
        else -> null
    }

    fun rows(mode: Mode, opened: Set<Int>): List<Row> = when (mode) {
        Mode.Before -> lines.filter { it.kind != '+' }
        Mode.After -> lines.filter { it.kind != '-' }
        Mode.Unified -> buildList {
            if (blocks.firstOrNull()?.foldable == false) {
                add(Hunk(hunkFrom(0, opened)))
            }
            blocks.forEachIndexed { index, block ->
                val visible = !block.foldable || block.start in opened
                if (block.foldable) {
                    val range = if (visible || index == blocks.lastIndex) null else hunkFrom(index + 1, opened)
                    add(Gap(block, visible, range))
                }
                if (visible) addAll(lines.subList(block.start, block.endExclusive))
            }
        }
    }

    private fun numberedLines(): List<Line> {
        var old = 0
        var new = 0
        val original = before.orEmpty()
        val updated = after.orEmpty()
        val newlineChanged = original.endsWith('\n') != updated.endsWith('\n')
        return Hypothesis.diff(original, updated).mapIndexed { index, (kind, value) ->
            if (kind != '+') old++
            if (kind != '-') new++
            val missing = newlineChanged && kind != ' ' && !value.endsWith('\n')
            Line(index, kind, value.removeSuffix("\n").removeSuffix("\r"), old, new, missing)
        }
    }

    /** Unified ranges refer to the following visible hunk, including any gaps manually opened inside it. */
    private fun hunkFrom(index: Int, opened: Set<Int>): String {
        val first = blocks[index].start
        var end = index
        while (end < blocks.size && (!blocks[end].foldable || blocks[end].start in opened)) end++
        val previous = lines.getOrNull(first - 1)
        val last = lines[(blocks.getOrNull(end)?.start ?: lines.size) - 1]
        val old = lineRange(previous?.old ?: 0, last.old)
        val new = lineRange(previous?.new ?: 0, last.new)
        return "@@ -$old +$new @@"
    }

    private fun lineRange(previous: Int, end: Int): String =
        if (end == previous) "$previous,0" else "${previous + 1},${end - previous}"
}
