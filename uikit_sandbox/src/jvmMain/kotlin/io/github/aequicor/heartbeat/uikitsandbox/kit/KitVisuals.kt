package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import ru.aequicor.uikit.motion.ControlMotion

/**
 * Shared interaction treatment of the pilot components.
 *
 * Hover and press are layered over the resting surface, selection replaces it, and a disabled
 * surface loses emphasis. With reduced motion every property snaps to the final value while the
 * state itself stays visible.
 */
@Composable
internal fun kitContainerColor(
    selected: Boolean,
    enabled: Boolean,
    hovered: Boolean,
    pressed: Boolean,
): Color {
    val colors = HbTheme.colors
    val target = when {
        selected -> colors.selection.background
        !enabled -> colors.surface.subtle
        pressed || hovered -> colors.surface.subtle
        else -> colors.surface.base
    }
    return ControlMotion.tint(target).value
}

@Composable
internal fun kitContentAlpha(enabled: Boolean): Float =
    if (enabled) 1f else io.github.aequicor.heartbeat.designsystem.foundation.HbEffects.DisabledContent
