@file:JvmName("LegacyAuroraComposerControlsKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun Modifier.auroraComposerSurface(): Modifier {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val shape = workspaceShapes.rounded(AuroraLayout.DesktopComposerRadius)
    val shell = dropShadow(
        shape,
        Shadow(AuroraLayout.ComposerShadowRadius, workspaceInk.ComposerShadow,
            offset = DpOffset(Dp.Hairline, AuroraLayout.ComposerShadowOffset)),
    ).dropShadow(
        shape,
        Shadow(AuroraLayout.ComposerContactRadius, workspaceInk.ComposerContactShadow,
            offset = DpOffset(Dp.Hairline, AuroraLayout.Stroke)),
    )
    val background = Modifier.auroraFloatingBlur(shape).background(workspaceInk.ComposerSurface, shape)
        .background(workspaceInk.ComposerSheen, shape)
    return shell.then(background).padding(AuroraLayout.FrameStroke + AuroraLayout.Stroke)
}

@Composable
internal fun AuroraSendControl(working: Boolean, enabled: Boolean, touch: Boolean, editing: Boolean = false, onClick: () -> Unit) {
    val workspaceInk = AuroraColors.current
    val prominent = working || enabled
    val label = if (working) "Остановить работу" else if (editing) "Применить изменения" else "Отправить сообщение"
    val targetFace = auroraSendFace(working, enabled, touch)
    val animatedFace by animateColorAsState(targetFace, tween(HbMotions.Default.smallStateChangeMs), label = "Send face")
    val face = if (HbTheme.motion == HbMotionPreference.Reduced) targetFace else animatedFace
    val size = if (touch) AuroraLayout.SendCircle else AuroraLayout.DesktopTarget
    val glyphColor = when {
        !touch -> workspaceInk.DesktopOnPrimaryAction
        !prominent -> workspaceInk.Primary
        else -> workspaceInk.Pearl
    }
    AuroraControl(
        onClick, label = label, enabled = enabled, touch = touch,
        background = Color.Transparent,
        focus = if (touch) workspaceInk.Primary else workspaceInk.Pearl,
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
