package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorToolSettings

internal class HtmlMarkupDraft {
    var marks by mutableStateOf<List<HtmlMarkupNote>>(emptyList())
        private set
    private val drawings = mutableMapOf<IntSize, Drawing>()
    private var drawing by mutableStateOf(Drawing())
    private var drawingViewport: IntSize? = null

    val strokes get() = drawing.strokes
    val undone get() = drawing.undone

    fun useViewport(viewport: IntSize) {
        if (drawingViewport == viewport) return
        drawingViewport = viewport
        drawing = drawings[viewport] ?: Drawing()
    }

    fun add(annotation: ImageEditAnnotation) {
        drawingViewport?.let { drawings[it] = drawing }
        drawing.strokes += annotation
        drawing.undone = emptyList()
    }

    fun saveMark(target: HtmlMarkupTarget, comment: String) {
        val number = (marks.maxOfOrNull(HtmlMarkupNote::number) ?: 0) + 1
        marks += HtmlMarkupNote(number, target, comment)
    }

    fun removeMark(number: Int) {
        marks = marks.filterNot { it.number == number }
    }

    fun undo() {
        val last = strokes.lastOrNull() ?: return
        drawing.strokes = strokes.dropLast(1)
        drawing.undone += last
    }

    fun redo() {
        val last = undone.lastOrNull() ?: return
        drawing.undone = undone.dropLast(1)
        drawing.strokes += last
    }

    private class Drawing {
        var strokes by mutableStateOf<List<ImageEditAnnotation>>(emptyList())
        var undone by mutableStateOf<List<ImageEditAnnotation>>(emptyList())
    }
}

internal data class HtmlMarkupNote(val number: Int, val target: HtmlMarkupTarget, val comment: String)

internal class HtmlMarkupEditor(val draft: HtmlMarkupDraft, val browser: HtmlMarkupBrowser = HtmlMarkupBrowser()) {
    var viewport: IntSize? = null
        private set
    var pageScale = 1f
        private set
    var mode by mutableStateOf(HtmlMarkupMode.View)
        private set
    var choices by mutableStateOf<List<HtmlMarkupTarget>>(emptyList())
    var focus by mutableStateOf<HtmlMarkupTarget?>(null)
    var editing by mutableStateOf<HtmlMarkupTarget?>(null)
    var bounds by mutableStateOf<Map<String, HtmlMarkupTarget>>(emptyMap())
    var settings by mutableStateOf(ImageEditorToolSettings(brushWidth = 4))
    var saving by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)

    init {
        browser.onTargets = { targets ->
            if (mode == HtmlMarkupMode.Markers) {
                bounds = bounds + targets.associateBy(HtmlMarkupTarget::selector)
                if (targets.size == 1) choose(targets.single())
                else {
                    choices = targets
                    focus = targets.firstOrNull()
                }
            }
        }
        browser.onBounds = { bounds = it }
    }

    fun useViewport(size: IntSize, scale: Float = 1f) {
        pageScale = scale
        if (viewport == size) return
        viewport = size
        draft.useViewport(size)
        browser.invalidateTargets()
        bounds = emptyMap()
        choices = emptyList()
        if (editing == null) focus = null
    }

    fun select(mode: HtmlMarkupMode) {
        if (this.mode == mode) return
        this.mode = mode
        dismissPick()
    }

    fun choose(target: HtmlMarkupTarget) {
        editing = target
        choices = emptyList()
        focus = target
    }

    fun dismissPick() {
        editing = null
        choices = emptyList()
        focus = null
    }
}
