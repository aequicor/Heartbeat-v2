package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import java.awt.Cursor
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val CopyFeedbackMillis = 1_800L
private const val PercentScale = 100

@Composable
internal fun AttachmentPicture(
    image: ImageBitmap,
    name: String,
    dispatchers: SkillDispatchers,
    modifier: Modifier = Modifier,
    thumbnail: Boolean = false,
) {
    var open by remember(image) { mutableStateOf(false) }
    Image(
        image,
        if (thumbnail) "Открыть изображение $name" else "Предпросмотр вложения $name",
        modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClickLabel = "На весь экран") { open = true },
        contentScale = if (thumbnail) ContentScale.Crop else ContentScale.Fit,
    )
    if (open) {
        AttachmentViewer(image, name, dispatchers) { open = false }
    }
}

@Composable
internal fun ImageCopyAction(image: ImageBitmap, dispatchers: SkillDispatchers) {
    val (status, copy) = rememberImageCopy(image, dispatchers)
    if (status.isNotEmpty()) SkillText(status, size = 12)
    SkillIcon(HbIconGlyph.Copy, "Копировать изображение", copy)
}

@Composable
private fun rememberImageCopy(image: ImageBitmap, dispatchers: SkillDispatchers): Pair<String, () -> Unit> {
    val scope = rememberCoroutineScope()
    var status by remember(image) { mutableStateOf("") }
    return status to {
        if (status.isEmpty()) scope.launch {
            status = "Копирование…"
            status = try {
                withContext(dispatchers.io) { copyPicture(image, Toolkit.getDefaultToolkit().systemClipboard) }
                "Скопировано"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                "Не удалось скопировать"
            }
            delay(CopyFeedbackMillis)
            status = ""
        }
    }
}

internal fun copyPicture(image: ImageBitmap, clipboard: Clipboard) {
    val pixels = IntArray(image.width * image.height)
    image.readPixels(pixels)
    val original = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
    original.setRGB(0, 0, image.width, image.height, pixels, 0, image.width)
    clipboard.setContents(object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor

        override fun getTransferData(flavor: DataFlavor): Any {
            if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
            return original
        }
    }, null)
}

@Composable
private fun AttachmentViewer(image: ImageBitmap, name: String, dispatchers: SkillDispatchers, onClose: () -> Unit) {
    val authoringInk = Tokens.current
    val view = remember(image) { PictureViewport(image.width, image.height) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val (status, copy) = rememberImageCopy(image, dispatchers)
        Column(
            Modifier.fillMaxSize().background(authoringInk.Canvas).onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    it.key == Key.Escape -> onClose()
                    it.key == Key.C && (it.isCtrlPressed || it.isMetaPressed) -> copy()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }.focusRequester(focus).focusable(),
        ) {
            SideEffect(Unit) { focus.requestFocus() }
            Row(
                Modifier.align(Alignment.CenterHorizontally).padding(Layout.Space),
                horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkillIcon(HbIconGlyph.Minus, "Уменьшить") { view.zoom(1 / ZoomStep) }
                SkillButton("${(view.scale * PercentScale).roundToInt()}%", { view.zoom(0f) })
                SkillIcon(HbIconGlyph.Plus, "Увеличить") { view.zoom(ZoomStep) }
                SkillIcon(HbIconGlyph.Copy, "Копировать изображение", copy)
                SkillIcon(HbIconGlyph.Close, "Закрыть просмотр", onClose)
            }
            Box(Modifier.fillMaxSize()) {
                PictureCanvas(image, name, view)
                if (status.isNotEmpty()) {
                    SkillText(
                        status,
                        Modifier.align(Alignment.BottomCenter).background(authoringInk.Canvas).padding(Layout.Space),
                        size = 12,
                    )
                }
            }
        }
    }
}

private const val ZoomStep = 1.25f

@Composable
private fun PictureCanvas(image: ImageBitmap, name: String, view: PictureViewport) {
    val move = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)) }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged(view::resize)
            .pointerHoverIcon(if (view.scale > 1f) move else PointerIcon.Default)
            .pointerInput(view) {
                detectDragGestures { change, delta ->
                    change.consume()
                    view.pan(delta)
                }
            }.pointerInput(view) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.first()
                        view.zoom(ZoomStep.pow(-change.scrollDelta.y), change.position)
                        change.consume()
                    }
                }
            },
    ) {
        Image(
            image, name,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = view.scale
                scaleY = view.scale
                translationX = view.offset.x
                translationY = view.offset.y
            },
            contentScale = ContentScale.Fit,
        )
    }
}
