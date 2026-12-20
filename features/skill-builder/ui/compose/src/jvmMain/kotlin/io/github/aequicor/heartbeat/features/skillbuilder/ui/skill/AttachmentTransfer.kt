package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferAction
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import java.net.URI
import java.nio.file.Path

private val macOs = System.getProperty("os.name").startsWith("Mac", ignoreCase = true)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberAttachmentTransfer(editor: AttachmentInput.Editor): Modifier {
    val target = remember(editor) {
        object : DragAndDropTarget {

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val references = runCatching { event.awtTransferable.fileReferences() }
                    .onFailure { editor.rejectTransfer() }
                    .getOrNull()
                if (references.isNullOrEmpty()) return false
                editor.importReferences(references)
                // Reporting a successful MOVE can cause the source to delete the originals.
                return event.action != DragAndDropTransferAction.Move
            }
        }
    }
    return Modifier.dragAndDropTarget(
        shouldStartDragAndDrop = {
            !editor.reading && it.awtTransferable.hasFileReferences()
        },
        target = target,
    ).onPreviewKeyEvent { event ->
        if (!event.isPasteShortcut()) return@onPreviewKeyEvent false
        val clipboard = try {
            Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
        } catch (_: Exception) {
            editor.rejectTransfer()
            return@onPreviewKeyEvent false
        }
        editor.paste(clipboard)
    }
}

internal fun KeyEvent.isPasteShortcut(): Boolean =
    type == KeyEventType.KeyDown && key == Key.V && !isAltPressed && !isShiftPressed &&
        if (macOs) isMetaPressed && !isCtrlPressed else isCtrlPressed && !isMetaPressed

internal fun Transferable.hasFileReferences(): Boolean =
    isDataFlavorSupported(DataFlavor.javaFileListFlavor) || fileUriFlavor() != null

internal fun Transferable.fileReferences(): List<String> {
    val listed = if (isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        (getTransferData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty()
            .filterIsInstance<File>().map(File::getAbsolutePath)
    } else {
        listOf()
    }
    val flavor = fileUriFlavor()
    return when {
        listed.isNotEmpty() -> listed
        flavor == null -> listOf()
        else -> flavor.getReaderForText(this).buffered().useLines { lines ->
            lines.mapNotNull { line ->
                try {
                    val uri = URI(line)
                    if (uri.scheme.equals("file", ignoreCase = true)) Path.of(uri).toString() else null
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: java.net.URISyntaxException) {
                    null
                }
            }.toList()
        }
    }
}

private fun Transferable.fileUriFlavor(): DataFlavor? =
    transferDataFlavors.firstOrNull {
        it.isMimeTypeEqual("text/uri-list") || it.isMimeTypeEqual("x-special/gnome-copied-files")
    }
