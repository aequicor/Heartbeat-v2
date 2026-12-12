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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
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
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraViewer as Viewer
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.CopyDialog

@Composable
internal fun MarkdownCopyDialog(
    id: String,
    dialog: CopyDialog,
    writing: Boolean,
    onAction: (Action) -> Unit,
) {
    val close = { onAction(Action.CloseCopy(id)) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(Viewer.DialogMargin).widthIn(max = Viewer.DialogWidth).fillMaxWidth()
                .background(Colors.ViewerSurface, RoundedCornerShape(Layout.SmallRadius)).padding(Viewer.DialogInset),
        ) {
            BasicText(if (dialog.created) "Копия сохранена" else "Сохранить копию",
                style = HbTypography.Label.copy(fontWeight = FontWeight.SemiBold,
                    color = Colors.DesktopInk, fontSize = Viewer.DialogTitle))
            Spacer(Modifier.height(Layout.ChromeInset))
            BasicText(if (dialog.created) "${dialog.name} · текущая сессия" else "Новое вложение в текущей сессии",
                style = HbTypography.Metadata.copy(color = Colors.DesktopWorkMuted))
            Spacer(Modifier.height(Viewer.SectionGap))
            if (!dialog.created) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                BasicText("Имя файла", style = HbTypography.Metadata.copy(color = Colors.DesktopInk))
                BasicTextField(
                    dialog.name, { onAction(Action.EditCopyName(id, it)) },
                    modifier = Modifier.fillMaxWidth().padding(top = Layout.ControlGap)
                        .border(Layout.Stroke, Colors.HeaderOutline, RoundedCornerShape(Viewer.FieldRadius))
                        .padding(horizontal = Layout.ContentInset, vertical = Layout.ChromeInset).focusRequester(focus)
                        .semantics { contentDescription = "Имя файла" },
                    textStyle = HbTypography.Label.copy(color = Colors.DesktopInk),
                    singleLine = true,
                    readOnly = writing,
                    cursorBrush = SolidColor(Colors.DesktopInk),
                )
                dialog.error?.let {
                    BasicText(it, Modifier.padding(top = Layout.ControlGap),
                        style = HbTypography.Metadata.copy(color = Colors.Error))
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
    val fill = if (primary && enabled) Viewer.Primary else Colors.ViewerToolbar
    val ink = if (primary && enabled) Colors.DesktopOnPrimaryAction else Colors.DesktopInk
    AuroraControl(onClick, label = text, enabled = enabled,
        background = fill, round = false, minimumTarget = Viewer.ActionHeight) {
        BasicText(text, style = HbTypography.Label.copy(color = ink, fontSize = Viewer.ActionSize))
    }
}
