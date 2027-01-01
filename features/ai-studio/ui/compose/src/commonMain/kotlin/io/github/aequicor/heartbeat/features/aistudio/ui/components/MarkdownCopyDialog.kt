package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.CopyDialog
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun MarkdownCopyDialog(
    id: String,
    dialog: CopyDialog,
    writing: Boolean,
    onAction: (Action) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val close = { onAction(Action.CloseCopy(id)) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(Viewer.DialogMargin).widthIn(max = Viewer.DialogWidth).fillMaxWidth()
                .background(workspaceInk.ViewerSurface, workspaceShapes.rounded(Layout.SmallRadius))
                .padding(Viewer.DialogInset),
        ) {
            KitText(if (dialog.created) "Копия сохранена" else "Сохранить копию",
                style = HbTypography.Label.copy(fontWeight = FontWeight.SemiBold,
                    color = workspaceInk.DesktopInk, fontSize = Viewer.DialogTitle))
            Spacer(Modifier.height(Layout.ChromeInset))
            KitText(if (dialog.created) "${dialog.name} · текущая сессия" else "Новое вложение в текущей сессии",
                style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted))
            Spacer(Modifier.height(Viewer.SectionGap))
            if (!dialog.created) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                KitText("Имя файла", style = HbTypography.Metadata.copy(color = workspaceInk.DesktopInk))
                AuroraEditor(
                    dialog.name, { onAction(Action.EditCopyName(id, it)) },
                    modifier = Modifier.fillMaxWidth().padding(top = Layout.ControlGap)
                        .border(Layout.Stroke, workspaceInk.HeaderOutline, workspaceShapes.rounded(Viewer.FieldRadius))
                        .padding(horizontal = Layout.ContentInset, vertical = Layout.ChromeInset).focusRequester(focus)
                        .semantics { contentDescription = "Имя файла" },
                    textStyle = HbTypography.Label.copy(color = workspaceInk.DesktopInk),
                    singleLine = true,
                    readOnly = writing,
                    cursorBrush = SolidColor(workspaceInk.DesktopInk),
                )
                dialog.error?.let {
                    KitText(it, Modifier.padding(top = Layout.ControlGap),
                        style = HbTypography.Metadata.copy(color = workspaceInk.Error))
                }
                Spacer(Modifier.height(Viewer.SectionGap))
            }
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space, androidx.compose.ui.Alignment.End)) {
                if (!dialog.created) MarkdownCopyButton("Отмена", primary = false, enabled = !writing, onClick = close)
                MarkdownCopyButton(
                    if (dialog.created) "Готово" else "Сохранить копию", primary = true, enabled = !writing,
                    onClick = if (dialog.created) close else ({ onAction(Action.ConfirmCopy(id)) }),
                )
            }
        }
    }
}

@Composable
private fun MarkdownCopyButton(text: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val workspaceInk = Colors.current
    val screenViewerRoles = Viewer.current
    val fill = if (primary && enabled) screenViewerRoles.Primary else workspaceInk.ViewerToolbar
    val ink = if (primary && enabled) workspaceInk.DesktopOnPrimaryAction else workspaceInk.DesktopInk
    AuroraControl(onClick, label = text, enabled = enabled,
        background = fill, round = false, minimumTarget = Viewer.ActionHeight) {
        KitText(text, style = HbTypography.Label.copy(color = ink, fontSize = Viewer.ActionSize))
    }
}
