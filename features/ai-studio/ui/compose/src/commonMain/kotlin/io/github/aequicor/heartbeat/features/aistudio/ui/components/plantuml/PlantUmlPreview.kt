package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor.Mark
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AttachmentOverlayBackHandler
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraText
import io.github.aequicor.heartbeat.features.aistudio.ui.components.RenderedDiagram
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditDocument
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorCanvas
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorMarkForm
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorTool
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorToolSettings
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorViewport
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.pixelCenter
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.DiagramEditorLayout as Editor
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun PlantUmlPreview(
    preview: RenderedDiagram?,
    document: ImageEditDocument?,
    status: String?,
    onRetry: (() -> Unit)?,
    viewport: ImageEditorViewport,
    onViewport: (ImageEditorViewport) -> Unit,
    marking: Boolean,
    editedMark: Pair<Int?, Mark>?,
    onSelectMark: (Pair<Int?, Mark>?) -> Unit,
    onMarks: (List<Mark>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val screenDiagramEditorRoles = Editor.current
    Box(
        modifier.fillMaxSize().background(screenDiagramEditorRoles.PreviewSurface).padding(Editor.PreviewInset),
        contentAlignment = Alignment.Center,
    ) {
        if (preview != null && document != null) {
            val settings = remember { ImageEditorToolSettings() }
            val marks = document.description.marks
            ImageEditorCanvas(
                original = preview.bitmap,
                document = document,
                tool = ImageEditorTool.Mark.takeIf { marking && status == null },
                settings = settings,
                crop = null,
                viewport = viewport,
                onViewport = onViewport,
                onPan = { onViewport(viewport.copy(pan = viewport.pan + it)) },
                onCrop = {},
                onAnnotation = {},
                onPoint = {
                    val point = Mark(
                        it.x.toInt().coerceIn(0, document.size.width - 1),
                        it.y.toInt().coerceIn(0, document.size.height - 1),
                        "",
                    )
                    onSelectMark(null to point)
                },
                onMark = { index -> marks.getOrNull(index)?.let { onSelectMark(index to it) } },
                onZoomAnchor = {},
                modifier = Modifier.fillMaxSize(),
            ) { bounds, _ ->
                if (editedMark != null && bounds.width > 0f) {
                    PlantUmlMarkForm(editedMark, bounds, document, preview, onMarks) { onSelectMark(null) }
                }
            }
        }
        if (status != null && editedMark == null) {
            PlantUmlStatus(
                status = status, onRetry = onRetry,
                modifier = Modifier.align(if (preview == null) Alignment.Center else Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun PlantUmlMarkForm(
    editedMark: Pair<Int?, Mark>,
    bounds: Rect,
    document: ImageEditDocument,
    preview: RenderedDiagram,
    onMarks: (List<Mark>) -> Unit,
    onClose: () -> Unit,
) {
    val (index, mark) = editedMark
    val marks = document.description.marks
    AttachmentOverlayBackHandler(onClose)
    ImageEditorMarkForm(
        anchor = bounds.pixelCenter(mark.x, mark.y, document.size),
        mark = mark,
        editing = index != null,
        onSave = { edit ->
            val updated = if (index == null) marks + edit else marks.mapIndexed { i, old ->
                if (i == index) edit else old
            }
            onMarks(updated)
            onClose()
        },
        onDelete = {
            onMarks(marks.filterIndexed { i, _ -> i != index })
            onClose()
        },
        onCancel = onClose,
        displayedPixel = IntOffset(
            (mark.x * preview.logicalSize.width / document.size.width).roundToInt(),
            (mark.y * preview.logicalSize.height / document.size.height).roundToInt(),
        ),
    )
}

@Composable
private fun PlantUmlStatus(status: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val screenDiagramEditorRoles = Editor.current
    Row(
        modifier
            .background(
                if (onRetry == null) {
                    screenDiagramEditorRoles.PreviewStatusSurface
                } else screenDiagramEditorRoles.PreviewErrorSurface,
                workspaceShapes.rounded(Editor.PreviewStatusRadius),
            )
            .padding(Editor.PreviewStatusInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuroraText(
            status, Modifier.weight(1f, fill = false), small = true,
            color = if (onRetry == null) workspaceInk.DesktopWorkMuted else workspaceInk.Error,
        )
        if (onRetry != null) PlantUmlButton("Повторить", onClick = onRetry)
    }
}
