package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.components.HbStatusDot
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

enum class ToolCallStatus(
    val label: String,
    val tone: HbStatusTone,
) {
    Running("Выполняется", HbStatusTone.Info),
    Succeeded("Готово", HbStatusTone.Success),
    Failed("Ошибка", HbStatusTone.Error),
    Waiting("Ожидает", HbStatusTone.Warning),
}

/**
 * Tool call card of the agent trail (candidate for promotion to Aurora).
 *
 * The card is one disclosure: the header always names the tool, its target and the status in text,
 * and the body holds arguments and the result. Loading keeps the header geometry and replaces the
 * body with an indeterminate progress; an error keeps the details and offers the retry action.
 *
 * Focus is drawn on the card border and is never hidden by hover. The caller can pass a
 * [focusRequester] and an [interactionSource] to drive deterministic screenshots and tests.
 */
@Composable
fun ToolCallCard(
    title: String,
    tool: String,
    modifier: Modifier = Modifier,
    status: ToolCallStatus = ToolCallStatus.Succeeded,
    target: String? = null,
    summary: String? = null,
    details: String? = null,
    metadata: String? = null,
    expanded: Boolean = true,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    errorMessage: String? = null,
    emptyMessage: String? = null,
    onRetry: (() -> Unit)? = null,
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
    val expandable = onExpandedChange != null
    val reduced = HbTheme.motion == HbMotionPreference.Reduced
    val bodyVisible = expanded && (details != null || loading || errorMessage != null || emptyMessage != null)

    Column(
        modifier = modifier
            .clip(shape)
            .background(container)
            .border(if (focused) KitMetrics.FocusBorder else KitMetrics.Border, border, shape)
            .alpha(kitContentAlpha(enabled)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .heightIn(min = KitMetrics.CardMinHeight)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled && expandable,
                    role = Role.Button,
                    onClick = { onExpandedChange?.invoke(!expanded) },
                )
                .semantics {
                    if (selected) this.selected = true
                    if (loading) stateDescription = "Выполняется…"
                    if (expandable) {
                        if (expanded) {
                            collapse { onExpandedChange?.invoke(false); true }
                        } else {
                            expand { onExpandedChange?.invoke(true); true }
                        }
                    }
                }
                .padding(horizontal = HbSpacing.M, vertical = HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            HbStatusDot(tone = if (errorMessage != null) HbStatusTone.Error else status.tone)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = title,
                        style = HbTypography.Label,
                        color = { colors.text.primary },
                    )
                    BasicText(
                        text = tool,
                        style = HbTypography.Metadata,
                        color = { colors.text.muted },
                    )
                }
                val subtitle = errorMessage ?: target ?: summary
                if (subtitle != null) {
                    BasicText(
                        text = subtitle,
                        style = HbTypography.Detail,
                        color = { if (errorMessage != null) colors.status.error.foreground else colors.text.secondary },
                    )
                }
            }
            HbChip(
                label = if (errorMessage != null) "Ошибка" else status.label,
                tone = if (errorMessage != null) HbStatusTone.Error else status.tone,
            )
            if (selected) {
                HbIcon(
                    glyph = HbIconGlyph.Check,
                    size = KitMetrics.IconSmall,
                    tint = colors.selection.indicator,
                )
            }
            if (expandable) {
                HbIcon(
                    glyph = HbIconGlyph.ChevronDown,
                    size = KitMetrics.IconSmall,
                    tint = colors.text.secondary,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            }
        }

        AnimatedVisibility(
            visible = bodyVisible,
            enter = if (reduced) EnterTransition.None else fadeIn() + expandVertically(),
            exit = if (reduced) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = HbSpacing.M,
                    end = HbSpacing.M,
                    bottom = HbSpacing.M,
                ),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
            ) {
                if (loading) {
                    HbProgress(label = "Выполняется…")
                }
                if (details != null) {
                    BasicText(
                        text = details,
                        style = HbTypography.Code,
                        color = { colors.text.primary },
                    )
                }
                if (emptyMessage != null && details == null && errorMessage == null && !loading) {
                    BasicText(
                        text = emptyMessage,
                        style = HbTypography.Detail,
                        color = { colors.text.muted },
                    )
                }
                if (errorMessage != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onRetry != null && enabled) {
                            HbButton(
                                text = "Повторить",
                                onClick = onRetry,
                                variant = HbButtonVariant.Secondary,
                            )
                        }
                        if (metadata != null) {
                            BasicText(
                                text = metadata,
                                style = HbTypography.Metadata,
                                color = { colors.text.muted },
                            )
                        }
                    }
                } else if (metadata != null) {
                    BasicText(
                        text = metadata,
                        style = HbTypography.Metadata,
                        color = { colors.text.muted },
                    )
                }
            }
        }
    }
}
