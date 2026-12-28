package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange

/** Keeps a small, overlapping interval of the document available to the text layout engine. */
internal class ComposerDraftViewport {

    private var scrollRequest by mutableStateOf<ScrollRequest?>(null)
    private var lastSource = ""
    private var sourceGeneration = 0L
    private var lastSelection = TextRange.Zero
    private var lastWindow = TextRange.Zero
    private var pendingAnchor: ScrollAnchor? = null
    private var previousLayout: MeasuredWindow? = null
    private var placementScroll: PlacementScroll? by mutableStateOf(null)
    private var detachedCaret by mutableStateOf<Caret?>(null)

    fun showsCaret(selection: TextRange): Boolean =
        detachedCaret?.let { it.generation != sourceGeneration || it.selection != selection } ?: true

    fun window(source: String, selection: TextRange): TextRange {
        if (source != lastSource) sourceGeneration++
        val requestedWindow = scrollRequest?.takeIf { it.appliesTo(sourceGeneration, selection) }?.window
        val next = when {
            source.length <= WindowCharacters && !source.hasMoreLinesThan(FullWindowLines) ->
                TextRange(0, source.length)
            requestedWindow != null -> requestedWindow
            source == lastSource && selection == lastSelection -> lastWindow
            else -> retainedWindow(source, selection.end) ?: source.windowAround(selection.end)
        }
        return rememberWindow(source, selection, next)
    }

    private fun retainedWindow(source: String, caret: Int): TextRange? {
        val change = source.length - lastSource.length
        if (change !in -EditMargin..EditMargin) return null
        val start = lastWindow.start.coerceAtMost(source.length)
        val end = (lastWindow.end + change).coerceIn(start, source.length)
        val retained = TextRange(start, end)
        val hasBoundedSize = retained.length in 1..(2 * WindowCharacters + EditMargin) &&
            !source.hasMoreLinesThan(FullWindowLines + RetainedLines, retained)
        val hasCaret = (start == 0 || caret > start) && (end == source.length || caret < end)
        val sameOutside = source == lastSource ||
            source.regionMatches(0, lastSource, 0, start) &&
            source.regionMatches(end, lastSource, lastWindow.end, lastSource.length - lastWindow.end)
        return retained.takeIf { hasBoundedSize && hasCaret && sameOutside }
    }

    fun scroll(
        source: String,
        selection: TextRange,
        preview: ComposerDraftProjection,
        layout: TextLayoutResult,
        scroll: Float,
        viewportHeight: Int,
        towardEnd: Boolean,
        navigation: Boolean = false,
    ): Boolean {
        val current = preview.window
        if (viewportHeight <= 0 || current.length == source.length) return false
        if (!navigation) {
            val visible = if (selection.end in current.start..current.end) {
                val rect = layout.getCursorRect(preview.displayOffset(selection.end, selection))
                rect.bottom > scroll && rect.top < scroll + viewportHeight
            } else false
            detachedCaret = if (visible) null else Caret(sourceGeneration, selection)
        }
        val canExtend = if (towardEnd) current.end < source.length else current.start > 0
        val remaining = if (towardEnd) layout.size.height - scroll - viewportHeight else scroll
        val changed = if (canExtend && remaining <= viewportHeight) {
            val line = layout.getLineForVerticalPosition(scroll)
            val sourceOffset = preview.sourceOffset(layout.getLineStart(line), selection)
            val target = source.windowAround(sourceOffset)
            if (target != current) {
                pendingAnchor = ScrollAnchor(sourceGeneration, sourceOffset, layout.getLineTop(line) - scroll, target)
                scrollRequest = ScrollRequest(sourceGeneration, selection, target, navigation)
            }
            target != current
        } else false
        return changed
    }

    fun seek(
        source: String,
        selection: TextRange,
        offset: Int,
        preview: ComposerDraftProjection,
        readLayout: () -> TextLayoutResult?,
        scroll: ScrollState,
    ) {
        val target = source.windowAround(offset)
        detachedCaret = if (selection.end == offset) null else Caret(sourceGeneration, selection)
        pendingAnchor = ScrollAnchor(sourceGeneration, offset, 0f, target)
        scrollRequest = ScrollRequest(sourceGeneration, selection, target, navigation = false)
        if (target == preview.window) {
            restoreAnchor(preview, readLayout, selection, scroll)
            finishPlacement(scroll)
        }
    }

    fun returnToCaret(source: String, selection: TextRange) {
        pendingAnchor = null
        placementScroll = null
        detachedCaret = null
        scrollRequest = ScrollRequest(
            sourceGeneration, selection, source.windowAround(selection.end), navigation = true,
        )
    }

    fun restoreAnchor(
        preview: ComposerDraftProjection,
        readLayout: () -> TextLayoutResult?,
        selection: TextRange,
        scroll: ScrollState,
    ) {
        val layout = readLayout() ?: return
        val previous = previousLayout
        previousLayout = MeasuredWindow(sourceGeneration, preview, layout, selection)
        val anchor = pendingAnchor
            ?: previous?.reflowAnchor(sourceGeneration, preview, layout, selection, scroll)
            ?: return
        if (anchor.generation != sourceGeneration) {
            pendingAnchor = null
        } else if (anchor.window.start >= preview.window.start && anchor.window.end <= preview.window.end) {
            pendingAnchor = null
            val offset = preview.displayOffset(anchor.sourceOffset, selection)
            val target = layout.getLineTop(layout.getLineForOffset(offset)) - anchor.screenY
            scroll.dispatchRawDelta(target - scroll.value)
            if (detachedCaret != null && selection.end in preview.window) {
                val top = target.coerceIn(0f, (layout.size.height - scroll.viewportSize).coerceAtLeast(0).toFloat())
                val caret = layout.getCursorRect(preview.displayOffset(selection.end, selection))
                if (caret.bottom > top && caret.top < top + scroll.viewportSize) detachedCaret = null
            }
            // If the previous slice was shorter, Compose has not installed the new maximum yet.
            placementScroll = if (target > scroll.maxValue) PlacementScroll(sourceGeneration, target) else null
        }
    }

    fun finishPlacement(scroll: ScrollState) {
        val pending = placementScroll ?: return
        placementScroll = null
        if (pending.generation == sourceGeneration) scroll.dispatchRawDelta(pending.offset - scroll.value)
    }

    private fun rememberWindow(source: String, selection: TextRange, window: TextRange): TextRange {
        lastSource = source
        lastSelection = selection
        lastWindow = window
        return window
    }

    // Reflow can hide a long URL above the clicked letter. Compare that same
    // source position in the previous and current layouts, never two caret positions.
    private class MeasuredWindow(
        val generation: Long,
        val projection: ComposerDraftProjection,
        val layout: TextLayoutResult,
        val selection: TextRange,
    ) {
        fun reflowAnchor(
            currentGeneration: Long,
            next: ComposerDraftProjection,
            measured: TextLayoutResult,
            caret: TextRange,
            scroll: ScrollState,
        ): ScrollAnchor? {
            val sameSource = generation == currentGeneration && projection.window == next.window
            val changed = layout.layoutInput.text.text != measured.layoutInput.text.text
            if (!sameSource || !changed || !caret.collapsed) return null
            val offset = projection.displayOffset(caret.end, selection).coerceIn(0, layout.layoutInput.text.length)
            val y = layout.getLineTop(layout.getLineForOffset(offset)) - scroll.value
            return if (y >= 0f && y < scroll.viewportSize) {
                ScrollAnchor(generation, caret.end, y, projection.window)
            } else null
        }
    }

    private data class Caret(val generation: Long, val selection: TextRange)

    private data class ScrollAnchor(
        val generation: Long,
        val sourceOffset: Int,
        val screenY: Float,
        val window: TextRange,
    )

    private data class PlacementScroll(val generation: Long, val offset: Float)

    private data class ScrollRequest(
        val generation: Long,
        val selection: TextRange,
        val window: TextRange,
        val navigation: Boolean,
    ) {
        fun appliesTo(currentGeneration: Long, currentSelection: TextRange): Boolean =
            generation == currentGeneration && accepts(currentSelection)

        private fun accepts(current: TextRange): Boolean =
            selection == current || navigation && current.end in window
    }
}

private const val WindowCharacters = 3_072
private const val WindowLines = 30
private const val FullWindowLines = 2 * WindowLines
private const val RetainedLines = 4
private const val EditMargin = 256

private fun String.hasMoreLinesThan(count: Int, range: TextRange = TextRange(0, length)): Boolean {
    var end = range.start - 1
    repeat(count) {
        end = indexOf('\n', end + 1)
        if (end < 0 || end >= range.end) return false
    }
    return end + 1 < range.end
}

internal fun String.windowAround(offset: Int): TextRange =
    TextRange(windowStart(offset), windowEnd(offset))

private fun String.windowStart(offset: Int): Int {
    var start = offset
    var lines = 0
    while (start > 0 && offset - start < WindowCharacters && lines < WindowLines) {
        if (this[--start] == '\n') lines++
    }
    if (start > 0 && this[start] == '\n') start++
    // Prefer whole source lines. Exceptionally long physical lines still get a bounded window.
    if (start > 0 && this[start - 1] != '\n') {
        val newline = indexOf('\n', start)
        if (newline in start until offset) start = newline + 1
    }
    return if (splitsCharacter(start)) start - 1 else start
}

private fun String.windowEnd(offset: Int): Int {
    var end = offset
    var lines = 0
    while (end < length && end - offset < WindowCharacters && lines < WindowLines) {
        if (this[end++] == '\n') lines++
    }
    if (end in 1 until length && this[end - 1] != '\n') {
        val newline = lastIndexOf('\n', end - 1)
        if (newline >= offset) end = newline + 1
    }
    return if (splitsCharacter(end)) end + 1 else end
}

private fun String.splitsCharacter(offset: Int): Boolean {
    val previous = getOrNull(offset - 1)
    val next = getOrNull(offset)
    val surrogate = previous?.isHighSurrogate() == true && next?.isLowSurrogate() == true
    return surrogate || previous == '\r' && next == '\n'
}
