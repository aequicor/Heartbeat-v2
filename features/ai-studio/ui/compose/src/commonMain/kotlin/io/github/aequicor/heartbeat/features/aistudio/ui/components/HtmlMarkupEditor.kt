package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorToolSettings

internal class HtmlMarkupDraft {
    var marks by mutableStateOf<List<HtmlMarkupNote>>(emptyList())
        private set
    var strokes by mutableStateOf<List<ImageEditAnnotation>>(emptyList())
        private set
    var undone by mutableStateOf<List<ImageEditAnnotation>>(emptyList())
        private set

    fun add(annotation: ImageEditAnnotation) {
        strokes += annotation
        undone = emptyList()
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
        strokes = strokes.dropLast(1)
        undone += last
    }

    fun redo() {
        val last = undone.lastOrNull() ?: return
        undone = undone.dropLast(1)
        strokes += last
    }
}

internal data class HtmlMarkupNote(val number: Int, val target: HtmlMarkupTarget, val comment: String)

internal class HtmlMarkupEditor(val draft: HtmlMarkupDraft) {
    val browser = HtmlMarkupBrowser()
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
