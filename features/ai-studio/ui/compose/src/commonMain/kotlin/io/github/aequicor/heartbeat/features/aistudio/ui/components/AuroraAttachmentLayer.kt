package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbAppName
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlay
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.ImageEditorLayout
import ru.aequicor.uikit.workspace.WorkspaceColors

@Composable
internal fun AuroraAttachmentLayer(onClose: () -> Unit, content: @Composable () -> Unit) {
    val workspaceInk = WorkspaceColors.current
    ComposeWindowOverlay {
        AttachmentOverlayBackHandler(onClose)
        val caption = HbWindowCaption.current
        Column(Modifier.fillMaxSize()) {
            if (caption.height > Dp.Hairline) {
                Box(
                    Modifier.fillMaxWidth().height(caption.height).background(workspaceInk.ViewerToolbar),
                    contentAlignment = Alignment.Center,
                ) {
                    KitText(HbAppName, style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted))
                }
            }
            Box(
                Modifier.fillMaxWidth().weight(1f).background(workspaceInk.ViewerSurface)
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
            ) { content() }
        }
    }
}

@Composable
internal fun AuroraAttachmentModal(
    onDismiss: () -> Unit,
    onDefaultAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val screenImageEditorRoles = ImageEditorLayout.current
    val dismiss by rememberUpdatedState(onDismiss)
    val defaultAction by rememberUpdatedState(onDefaultAction)
    ComposeWindowOverlay {
        AttachmentOverlayBackHandler(onDismiss)
        val focus = remember { FocusRequester() }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(focus) { focus.requestFocus() }
        Box(
            Modifier.fillMaxSize().padding(top = HbWindowCaption.current.height)
                .background(screenImageEditorRoles.Scrim)
                .focusRequester(focus).onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent { event ->
                    when {
                        event.key == Key.Escape && event.type == KeyEventType.KeyDown -> {
                            dismiss()
                            true
                        }
                        focused && event.isAttachmentConfirmKey() && defaultAction != null -> {
                            if (event.type == KeyEventType.KeyUp) defaultAction?.invoke()
                            true
                        }
                        else -> false
                    }
                }.focusable()
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

internal fun KeyEvent.isAttachmentConfirmKey(): Boolean =
    (key == Key.Enter || key == Key.NumPadEnter) && !isAltPressed && !isCtrlPressed && !isMetaPressed && !isShiftPressed

@Composable
internal expect fun AttachmentOverlayBackHandler(onClose: () -> Unit)
