package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import kotlinx.coroutines.launch
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout

internal data class AttachmentRevealAction(val menuItem: HbMenuAction, val error: String?)

@Composable
internal fun rememberAttachmentRevealAction(file: File): AttachmentRevealAction? {
    val sourceUri = file.htmlSourceUri?.takeIf { it.startsWith("file:", ignoreCase = true) }
    val opener = LocalAttachmentFolderOpener.current
        ?.takeIf { it.isAvailable && (file.canDeferReading || sourceUri != null) && !file.htmlVersionEvicted }
        ?: return null
    val scope = rememberCoroutineScope()
    var failed by remember(file.openId, file.originalUri, file.managedCopyPath) { mutableStateOf(false) }
    var opening by remember(file.openId, file.originalUri, file.managedCopyPath) { mutableStateOf(false) }
    val action = HbMenuAction(
        label = "Показать в папке",
        enabled = !opening,
        onClick = {
            if (!opening) {
                opening = true
                scope.launch {
                    try {
                        val sourceShown = sourceUri != null && opener.reveal(sourceUri, null).isSuccess
                        failed = !sourceShown && opener.reveal(file.originalUri, file.managedCopyPath).isFailure
                    } finally {
                        opening = false
                    }
                }
            }
        },
        leadingIcon = { tint -> HbIcon(HbIconGlyph.FolderOpen, size = WorkspaceLayout.Glyph, tint = tint) },
    )
    return AttachmentRevealAction(action, "Не удалось показать файл в папке".takeIf { failed })
}

@Composable
internal fun AttachmentRevealButton(reveal: AttachmentRevealAction?, modifier: Modifier = Modifier) {
    val workspaceInk = WorkspaceColors.current
    val action = reveal?.menuItem ?: return
    HbTooltip(action.label, modifier, enabled = action.enabled) {
        AuroraHeaderButton(action.label, action.onClick, verticalInset = Dp.Hairline, enabled = action.enabled) {
            Box(Modifier.size(WorkspaceLayout.DesktopTarget), contentAlignment = Alignment.Center) {
                HbIcon(HbIconGlyph.FolderOpen, size = WorkspaceLayout.Glyph, tint = workspaceInk.DesktopInk)
            }
        }
    }
}
