package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import kotlin.math.roundToInt

/**
 * Context and token meter of a run (candidate for promotion to Aurora).
 *
 * The meter is a bounded quantity: it names the window, the used and total tokens, and the share.
 * `empty` is the state without a window, not a zero-filled bar; `error` keeps the label and the
 * recovery action. The bar itself is the kit [HbProgress], so the accessible range information is
 * not reimplemented here.
 */
@Composable
fun ContextMeter(
    label: String,
    usedTokens: Int,
    limitTokens: Int,
    modifier: Modifier = Modifier,
    caption: String? = null,
    warningFraction: Float = 0.75f,
    criticalFraction: Float = 0.9f,
    selected: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    errorMessage: String? = null,
    emptyMessage: String? = null,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    focusRequester: FocusRequester? = null,
) {
    val colors = HbTheme.colors
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val container = kitContainerColor(selected, enabled, hovered, pressed)
    val border = kitBorderColor(focused, selected, enabled)
    val shape = HbShapes.Medium
    val hasWindow = limitTokens > 0
    val fraction = if (hasWindow) (usedTokens.toFloat() / limitTokens.toFloat()).coerceIn(0f, 1f) else 0f
    val share = (fraction * PercentScale).roundToInt()
    val tone = when {
        fraction >= criticalFraction -> HbStatusTone.Error
        fraction >= warningFraction -> HbStatusTone.Warning
        else -> HbStatusTone.Info
    }
    val interactive = enabled && onClick != null

    Column(
        modifier = modifier
            .clip(shape)
            .background(container)
            .border(if (focused) KitMetrics.FocusBorder else KitMetrics.Border, border, shape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = interactive,
                role = Role.Button,
                onClick = { onClick?.invoke() },
            )
            .semantics {
                if (selected) this.selected = true
                if (enabled && hasWindow && !loading) {
                    stateDescription = "$share процентов контекста использовано"
                }
            }
            .alpha(kitContentAlpha(enabled))
            .padding(horizontal = HbSpacing.M, vertical = HbSpacing.S),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = label,
                style = HbTypography.Label,
                color = { colors.text.primary },
                modifier = Modifier.weight(1f),
            )
            if (hasWindow && !loading && errorMessage == null && !selected) {
                HbChip(label = "$share%", tone = tone)
            }
            if (selected) {
                HbChip(label = "Выбрано", tone = HbStatusTone.Info)
            }
        }
        when {
            loading -> HbProgress(label = "Считаем контекст…")
            errorMessage != null -> BasicText(
                text = errorMessage,
                style = HbTypography.Detail,
                color = { colors.status.error.foreground },
            )

            !hasWindow || emptyMessage != null && usedTokens == 0 -> BasicText(
                text = emptyMessage ?: "Контекст ещё не создан",
                style = HbTypography.Detail,
                color = { colors.text.muted },
            )

            else -> {
                HbProgress(
                    progress = fraction,
                    label = "$usedTokens из $limitTokens токенов",
                )
                if (caption != null) {
                    BasicText(
                        text = caption,
                        style = HbTypography.Metadata,
                        color = { colors.text.muted },
                    )
                }
            }
        }
    }
}

private const val PercentScale = 100
