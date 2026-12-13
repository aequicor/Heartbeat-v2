package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme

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
    return animateColorAsState(
        targetValue = target,
        animationSpec = kitColorSpec(reduced = HbTheme.motion == HbMotionPreference.Reduced),
        label = "kitContainer",
    ).value
}

@Composable
internal fun kitBorderColor(
    focused: Boolean,
    selected: Boolean,
    enabled: Boolean,
): Color {
    val colors = HbTheme.colors
    val target = when {
        focused && enabled -> colors.focus
        selected -> colors.selection.indicator
        else -> colors.border.subtle
    }
    return animateColorAsState(
        targetValue = target,
        animationSpec = kitColorSpec(reduced = HbTheme.motion == HbMotionPreference.Reduced),
        label = "kitBorder",
    ).value
}

@Composable
internal fun kitContentAlpha(enabled: Boolean): Float =
    if (enabled) 1f else io.github.aequicor.heartbeat.designsystem.foundation.HbEffects.DisabledContent

private fun kitColorSpec(reduced: Boolean): AnimationSpec<Color> =
    if (reduced) {
        snap()
    } else {
        tween(durationMillis = HbMotions.Default.smallStateChangeMs, easing = LinearOutSlowInEasing)
    }
