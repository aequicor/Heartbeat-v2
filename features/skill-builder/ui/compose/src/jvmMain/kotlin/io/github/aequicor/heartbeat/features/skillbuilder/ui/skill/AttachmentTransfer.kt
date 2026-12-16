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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberAttachmentTransfer(editor: AttachmentInput.Editor): Modifier {
    val target = remember(editor) {
        object : DragAndDropTarget {

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val received = editor.receive { event.awtTransferable }
                // Reporting a successful MOVE can cause the source to delete the original.
                return received && event.action != DragAndDropTransferAction.Move
            }
        }
    }
    return Modifier.dragAndDropTarget(
        shouldStartDragAndDrop = {
            !editor.reading && it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
        },
        target = target,
    ).onPreviewKeyEvent { event ->
        val paste = event.key == Key.V && (event.isMetaPressed || event.isCtrlPressed)
        paste && event.type == KeyEventType.KeyDown && editor.receive {
            Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
        }
    }
}

private fun AttachmentInput.Editor.receive(source: () -> Transferable?): Boolean {
    val file = try {
        val data = source()
        if (onImage != null && data?.isDataFlavorSupported(DataFlavor.imageFlavor) == true) {
            val image = data.getTransferData(DataFlavor.imageFlavor) as? java.awt.Image ?: return false
            openImage("Снимок.png") { encodeChatImage(image) }
            return true
        }
        if (data?.isDataFlavorSupported(DataFlavor.javaFileListFlavor) != true) return false
        val items = data.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
        items?.singleOrNull() as? File
    } catch (_: IOException) {
        null
    } catch (_: UnsupportedFlavorException) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: SecurityException) {
        null
    }
    if (file != null) open(file) else rejectTransfer()
    return true
}
