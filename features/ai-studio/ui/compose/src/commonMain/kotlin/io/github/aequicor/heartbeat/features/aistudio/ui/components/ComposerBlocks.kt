package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The field keeps the full Markdown. Only complete blocks in its layout window can become previews. */
internal class ComposerBlocks(
    internal val state: TextFieldState,
    private val density: Density,
) {
    internal val previews = mutableStateMapOf<Int, ComposerBlockPreview>()
    private var previousText = state.text.toString()
    private val positions = mutableMapOf<Int, Int>()
    internal var editing by mutableStateOf<Int?>(null)
        private set

    fun decorate(source: String, decorations: List<MarkdownDecoration>, window: TextRange): List<MarkdownDecoration> {
        val blocks = decorations.embeddedBlocks(source, window, partial = true)
        if (blocks.isEmpty()) return decorations
        val result = mutableListOf<MarkdownDecoration>()
        var index = 0
        for (block in blocks) {
            while (index < decorations.size && decorations[index].construct.first < block.start) {
                result += decorations[index++]
            }
            while (index < decorations.size && decorations[index].construct.first < block.end) index++
            // A large block can be collapsed only after its entire interval enters
            // the window. A diagnostic needs just the row after the source.
            val ready = preview(block)?.takeIf { it.error != null || block.within(window) }
            result += block.layoutDecorations(source, ready, density)
        }
        result.addAll(decorations.subList(index, decorations.size))
        return result
    }

    fun hasFocus(decorations: List<MarkdownDecoration>): Boolean {
        val selection = state.selection
        return selection.collapsed && editing != selection.end &&
            decorations.any { it.block != null && it.construct.first == selection.end && rendered(it) }
    }

    fun expandSelection(selection: TextRange, decorations: List<MarkdownDecoration>): TextRange {
        var start = selection.min
        var end = selection.max
        for (decoration in decorations) {
            val span = decoration.styleRange
            if (decoration.block == null || span == null || !rendered(decoration)) continue
            if (start <= span.last && end > span.first) {
                start = minOf(start, span.first)
                end = maxOf(end, span.last + 1)
            }
        }
        return if (selection.reversed) TextRange(end, start) else TextRange(start, end)
    }

    // Word and paragraph commands edit raw offsets and bypass InputTransformation.
    // Stop at the same block edges as a pointer selection in the rendered preview.
    fun atomicRange(next: TextRange, decorations: List<MarkdownDecoration>): TextRange {
        val caret = state.selection.end
        if (next.end == caret) return next
        val forward = next.end > caret
        val span = decorations.asSequence()
            .filter { it.block != null && rendered(it) }
            .mapNotNull { it.styleRange }
            .filter {
                if (forward) caret <= it.first && next.end > it.first else caret > it.last && next.end <= it.last
            }
            .minByOrNull { if (forward) it.first else -it.last }
        val edge = when {
            span == null -> next.end
            forward -> span.last + 1
            else -> span.first
        }
        return if (next.collapsed) TextRange(edge) else TextRange(next.start, edge)
    }

    private fun rendered(decoration: MarkdownDecoration): Boolean {
        val start = decoration.construct.first
        val result = previews[start]
        return start != editing && result != null && result.error == null
    }

    internal fun preview(block: ComposerBlock): ComposerBlockPreview? =
        previews[block.start]?.takeIf { it.source == block.source && block.start != editing }

    internal fun edit(block: ComposerBlock, offset: Int? = null) {
        val target = offset ?: (block.start + (positions[block.start] ?: 0))
        editing = block.start
        state.edit { selection = TextRange(target.coerceIn(block.start, block.end)) }
    }

    private fun leave(block: ComposerBlock) {
        positions[block.start] = state.selection.end - block.start
        editing = null
        state.edit { selection = TextRange(block.start) }
    }

    fun onKey(
        event: KeyEvent,
        decorations: List<MarkdownDecoration>,
        preview: ComposerDraftProjection,
        layout: () -> TextLayoutResult?,
    ): Boolean {
        if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
        val blocks = decorations.embeddedBlocks(state.text.toString(), preview.window, partial = true)
        val selected = state.selection
        val current = blocks.firstOrNull { selected.end in it.start..it.end }
        return when {
            current != null && event.key == Key.Escape && editing == current.start -> {
                leave(current)
                true
            }
            current != null && event.key == Key.F2 -> {
                edit(current, selected.end.takeIf { it > current.start })
                true
            }
            event.key == Key.DirectionDown || event.key == Key.DirectionUp ->
                layout()?.let { moveVertically(event, blocks, preview, it) } ?: false
            else -> false
        }
    }

    private fun moveVertically(
        event: KeyEvent,
        blocks: List<ComposerBlock>,
        projection: ComposerDraftProjection,
        layout: TextLayoutResult,
    ): Boolean {
        val selection = state.selection
        val down = event.key == Key.DirectionDown
        val offset = projection.displayOffset(selection.end, selection)
        val line = layout.getLineForOffset(offset)
        val next = line + if (down) 1 else -1
        val visible = blocks.filter { preview(it)?.let { result -> result.error == null } == true }
        fun row(block: ComposerBlock) = layout.getLineForOffset(projection.displayOffset(block.start, selection))
        val here = visible.firstOrNull { row(it) == line }
        val target = visible.firstOrNull { row(it) == next }
        val newSelection = when {
            event.isShiftPressed && here != null && selection.collapsed ->
                if (down) here.range else TextRange(here.end, here.start)
            target != null -> selection.toBlock(target, down, event.isShiftPressed)
            here == null -> return false
            else -> selection.pastBlock(next, event.isShiftPressed, layout, projection)
        }
        state.edit { this.selection = newSelection }
        return true
    }

    internal fun sync(blocks: List<ComposerBlock>, selection: TextRange, focused: Boolean) {
        val text = state.text.toString()
        val changed = text != previousText
        if (changed && positions.isNotEmpty()) {
            val shifted = positions.moved(previousText, text)
            positions.clear()
            positions.putAll(shifted)
        }
        previousText = text
        val current = blocks.firstOrNull { it.keepsEdit(selection, editing) }
        if (!focused || current?.start != editing) editing = null
        if (current != null && focused && selection.collapsed) {
            val offset = selection.end - current.start
            if (offset > 0 && (selection.end < current.end || changed)) editing = current.start
            if (editing != null) positions[current.start] = offset
        }
        previews.keys.retainAll(blocks.map { it.start }.toSet())
    }
}

private fun ComposerBlock.keepsEdit(selection: TextRange, editing: Int?): Boolean =
    if (selection.collapsed) selection.end in start..end else start == editing && selection.intersects(range)

private fun ComposerBlock.within(window: TextRange) = start >= window.start && end <= window.end

// Retain relative positions inside untouched blocks even when preceding source is edited.
// Shift only the unchanged suffix. A replaced block starts with a fresh position.
private fun Map<Int, Int>.moved(before: String, after: String): MutableMap<Int, Int> {
    val delta = after.length - before.length
    val prefix = before.commonPrefixWith(after).length
    val suffix = before.length - before.commonSuffixWith(after).length
    val result = mutableMapOf<Int, Int>()
    for ((offset, caret) in this) {
        when {
            offset < prefix -> result[offset] = caret
            offset >= suffix -> result[offset + delta] = caret
        }
    }
    return result
}

// Look beyond the small text window only after an intersecting block has a ready
// preview. It costs the layout engine a single glyph regardless of the row count.
// Entering source mode immediately restores the normal bounded editing window.
internal fun ComposerBlocks.layoutWindow(base: TextRange, decorations: List<MarkdownDecoration>): TextRange {
    val source = state.text.toString()
    if (base.length == source.length || previews.isEmpty()) return base
    var start = base.start
    var end = base.end
    for (block in decorations.embeddedBlocks(source, base, partial = true)) {
        val ready = preview(block)
        if (ready == null || ready.error != null) continue
        if (block.start < start) start = source.windowAround(block.start).start
        if (block.end > end) end = source.windowAround(block.end).end
    }
    return TextRange(start, end)
}

private fun TextRange.toBlock(block: ComposerBlock, down: Boolean, extend: Boolean): TextRange {
    val edge = if (extend && down) block.end else block.start
    return if (extend) TextRange(start, edge) else TextRange(edge)
}

private fun TextRange.pastBlock(
    next: Int,
    extend: Boolean,
    layout: TextLayoutResult,
    projection: ComposerDraftProjection,
): TextRange {
    if (next !in 0 until layout.lineCount) return this
    val edge = projection.sourceOffset(layout.getLineStart(next), this)
    return if (extend) TextRange(start, edge) else TextRange(edge)
}

@Composable
internal fun ComposerBlocks.Overlay(
    decorations: List<MarkdownDecoration>,
    projection: ComposerDraftProjection,
    layout: () -> TextLayoutResult?,
    scroll: ScrollState,
    touch: Boolean,
    focused: Boolean,
    editingSelection: TextRange,
    modifier: Modifier = Modifier,
) {
    val blocks = decorations.embeddedBlocks(state.text.toString(), projection.window, partial = true)
    val selection = state.selection
    // A press can move the native caret before release. Keep the preceding editor
    // open until the click or drag is resolved so the hit target stays in place.
    SideEffect { sync(blocks, editingSelection, focused) }
    if (blocks.isEmpty()) return
    val cache = LocalDiagramPreviews.current ?: remember { AuroraDiagramPreviews() }
    val ink = LocalAuroraRichInk.current
    val font = auroraCodeFontFamily()
    Box(modifier.fillMaxSize().clipToBounds()) {
        for (block in blocks) {
            if (editing == block.start) continue
            key(block.start) {
                LaunchedEffect(block.source, cache, font, ink) {
                    val result = block.preparePreview(cache, font, ink)
                    currentCoroutineContext().ensureActive()
                    previews[block.start] = result
                }
                val result = preview(block)?.takeIf {
                    block.within(projection.window) || it.error != null && block.end in projection.window
                }
                if (result != null) {
                    val offset = if (result.error == null) projection.displayOffset(block.start, selection)
                    else projection.displayOffset(block.end, selection) + 1
                    ComposerBlockView(
                        block = block, preview = result, touch = touch,
                        focused = focused && selection.collapsed && selection.end == block.start,
                        selected = !selection.collapsed && selection.intersects(block.range),
                        top = { layout()?.blockTop(offset, scroll.value) },
                        onMeasure = { height ->
                            if (result.height != height) previews[block.start] = result.copy(height = height)
                        },
                        onEdit = { sourceOffset -> edit(block, sourceOffset) },
                    )
                }
            }
        }
    }
}

private fun TextLayoutResult.blockTop(offset: Int, scroll: Int): Float? =
    if (offset > layoutInput.text.length) null else getLineTop(getLineForOffset(offset)) - scroll
