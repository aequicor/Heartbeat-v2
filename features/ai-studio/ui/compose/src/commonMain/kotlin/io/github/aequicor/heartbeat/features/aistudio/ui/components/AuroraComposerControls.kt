package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_attachment_loading
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

@Composable
internal fun AuroraAttachMenu(
    choices: List<File>, files: List<File>, touch: Boolean, onAction: (AiStudioAction) -> Unit,
) {
    val actions = choices.map { file ->
        HbMenuAction(
            file.name, { onAction(AiStudioAction.Attach(file.id)) },
            enabled = files.none { it.id == file.id }, glyph = HbIconGlyph.Document,
        )
    }
    if (touch) {
        AuroraMenu(actions) { trigger, open -> AuroraAttachButton(touch, open, trigger) }
    } else {
        AuroraHeaderMenu(actions) { trigger, open, _ -> AuroraAttachButton(touch, open, trigger) }
    }
}

@Composable
internal fun AuroraAttachButton(
    touch: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    demo: Boolean = true,
    importing: Boolean = false,
) {
    val workspaceInk = AuroraColors.current
    val loading = stringResource(Res.string.chat_attachment_loading)
    var showProgress by remember(importing) { mutableStateOf(false) }
    LaunchedEffect(importing) {
        if (importing) {
            delay(HbMotions.Default.busyIndicatorDelayMs.toLong())
            showProgress = true
        }
    }
    val control = modifier.semantics {
        liveRegion = LiveRegionMode.Polite
        if (importing) stateDescription = loading
    }
    val glyphSize = if (touch) AuroraLayout.LargeGlyph else AuroraLayout.Glyph
    AuroraControl(
        onClick, if (touch) control else control.size(AuroraLayout.DesktopTarget),
        label = if (touch && demo) "Добавить демонстрационное вложение" else "Добавить вложение",
        touch = touch, enabled = enabled && !importing,
        background = if (touch) Color.Transparent else workspaceInk.ComposerAttachment,
        round = touch, horizontalPadding = AuroraLayout.Space,
    ) {
        Box(Modifier.size(glyphSize), contentAlignment = Alignment.Center) {
            if (showProgress) {
                HbProgress()
            } else {
                HbIcon(
                    HbIconGlyph.Plus, tint = if (touch) workspaceInk.Muted else workspaceInk.DesktopPrimaryAction,
                    size = glyphSize,
                )
            }
        }
    }
}
