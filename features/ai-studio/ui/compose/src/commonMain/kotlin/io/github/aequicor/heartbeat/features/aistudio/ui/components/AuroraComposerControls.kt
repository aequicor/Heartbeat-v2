package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.chat_attachment_loading
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Modifier.auroraComposerSurface(): Modifier {
    val shape = RoundedCornerShape(AuroraLayout.DesktopComposerRadius)
    val shell = dropShadow(
        shape,
        Shadow(AuroraLayout.ComposerShadowRadius, AuroraColors.ComposerShadow,
            offset = DpOffset(Dp.Hairline, AuroraLayout.ComposerShadowOffset)),
    ).dropShadow(
        shape,
        Shadow(AuroraLayout.ComposerContactRadius, AuroraColors.ComposerContactShadow,
            offset = DpOffset(Dp.Hairline, AuroraLayout.Stroke)),
    )
    val background = Modifier.auroraFloatingBlur(shape).background(AuroraColors.ComposerSurface, shape)
        .background(AuroraColors.ComposerSheen, shape)
    return shell.then(background).padding(AuroraLayout.FrameStroke + AuroraLayout.Stroke)
}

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
        background = if (touch) Color.Transparent else AuroraColors.ComposerAttachment,
        round = touch, horizontalPadding = AuroraLayout.Space,
    ) {
        Box(Modifier.size(glyphSize), contentAlignment = Alignment.Center) {
            if (showProgress) {
                HbProgress()
            } else {
                HbIcon(
                    HbIconGlyph.Plus, tint = if (touch) AuroraColors.Muted else AuroraColors.DesktopPrimaryAction,
                    size = glyphSize,
                )
            }
        }
    }
}

@Composable
internal fun AuroraSendControl(working: Boolean, enabled: Boolean, touch: Boolean, editing: Boolean = false, onClick: () -> Unit) {
    val prominent = working || enabled
    val label = if (working) "Остановить работу" else if (editing) "Применить изменения" else "Отправить сообщение"
    val targetFace = auroraSendFace(working, enabled, touch)
    val animatedFace by animateColorAsState(targetFace, tween(HbMotions.Default.smallStateChangeMs), label = "Send face")
    val face = if (HbTheme.motion == HbMotionPreference.Reduced) targetFace else animatedFace
    val size = if (touch) AuroraLayout.SendCircle else AuroraLayout.DesktopTarget
    val glyphColor = when {
        !touch -> AuroraColors.DesktopOnPrimaryAction
        !prominent -> AuroraColors.Primary
        else -> AuroraColors.Pearl
    }
    AuroraControl(
        onClick, label = label, enabled = enabled, touch = touch,
        background = Color.Transparent,
        focus = if (touch) AuroraColors.Primary else AuroraColors.Pearl,
        horizontalPadding = if (touch) AuroraLayout.Space else Dp.Hairline,
    ) {
        Box(
            Modifier.size(size).background(face, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(
                if (working) HbIconGlyph.Stop else if (editing) HbIconGlyph.Check else HbIconGlyph.ArrowUp,
                tint = glyphColor,
                size = AuroraLayout.Glyph,
            )
        }
    }
}

private fun auroraSendFace(working: Boolean, enabled: Boolean, touch: Boolean): Color = when {
    touch -> if (working || enabled) AuroraColors.Primary else AuroraColors.Lavender
    working -> AuroraColors.Primary
    else -> AuroraColors.ComposerSend
}
