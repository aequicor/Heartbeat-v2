package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

/**
 * Approval card of an agent run (candidate for promotion to Aurora).
 *
 * A request has a named risk, the exact action and its parameters, and two explicit decisions.
 * Loading disables both decisions and keeps the request readable, so a pending approval cannot be
 * submitted twice. The error keeps the request and the recovery action in place.
 */
@Composable
fun ApprovalCard(
    title: String,
    request: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    risk: HbStatusTone = HbStatusTone.Warning,
    details: List<Pair<String, String>> = emptyList(),
    approveLabel: String = "Разрешить",
    rejectLabel: String = "Отклонить",
    onApprove: (() -> Unit)? = null,
    onReject: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    errorMessage: String? = null,
    emptyMessage: String? = null,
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
    val decisionsEnabled = enabled && !loading

    Column(
        modifier = modifier
            .clip(shape)
            .background(container)
            .border(if (focused) KitMetrics.FocusBorder else KitMetrics.Border, border, shape)
            .onFocusChanged { focused = it.hasFocus }
            .semantics {
                if (selected) this.selected = true
                if (loading) stateDescription = "Ожидает подтверждения"
            }
            .alpha(kitContentAlpha(enabled)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = KitMetrics.CardMinHeight)
                .padding(horizontal = HbSpacing.M, vertical = HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            HbIcon(
                glyph = HbIconGlyph.ShieldAlert,
                size = KitMetrics.IconMedium,
                tint = if (enabled) risk.foreground(colors) else colors.text.disabled,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
            ) {
                BasicText(
                    text = title,
                    style = HbTypography.Label,
                    color = { colors.text.primary },
                )
                BasicText(
                    text = request,
                    style = HbTypography.Detail,
                    color = { colors.text.secondary },
                )
            }
            HbChip(label = risk.riskLabel(), tone = risk)
            if (selected) {
                HbIcon(
                    glyph = HbIconGlyph.Check,
                    size = KitMetrics.IconSmall,
                    tint = colors.selection.indicator,
                )
            }
        }

        Column(
            modifier = Modifier.padding(
                start = HbSpacing.M,
                end = HbSpacing.M,
                bottom = HbSpacing.M,
            ),
            verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            if (summary != null) {
                BasicText(
                    text = summary,
                    style = HbTypography.Body,
                    color = { colors.text.primary },
                )
            }
            details.forEach { (name, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HbSpacing.M),
                    verticalAlignment = Alignment.Top,
                ) {
                    BasicText(
                        text = name,
                        style = HbTypography.Metadata,
                        color = { colors.text.muted },
                        modifier = Modifier.weight(WeightLabel),
                    )
                    BasicText(
                        text = value,
                        style = HbTypography.Code,
                        color = { colors.text.primary },
                        modifier = Modifier.weight(WeightValue),
                    )
                }
            }
            if (loading) {
                HbProgress(label = "Отправляем решение…")
            }
            if (errorMessage != null) {
                BasicText(
                    text = errorMessage,
                    style = HbTypography.Detail,
                    color = { colors.status.error.foreground },
                )
            }
            if (emptyMessage != null && details.isEmpty() && summary == null && errorMessage == null) {
                BasicText(
                    text = emptyMessage,
                    style = HbTypography.Detail,
                    color = { colors.text.muted },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HbSpacing.S, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onReject != null) {
                    HbButton(
                        text = rejectLabel,
                        onClick = onReject,
                        enabled = decisionsEnabled,
                        variant = HbButtonVariant.Ghost,
                    )
                }
                if (onApprove != null) {
                    HbButton(
                        text = approveLabel,
                        onClick = onApprove,
                        enabled = decisionsEnabled,
                        busy = loading,
                        modifier = if (focusRequester != null) {
                            Modifier.focusRequester(focusRequester)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

private fun HbStatusTone.riskLabel(): String = when (this) {
    HbStatusTone.Error -> "Высокий риск"
    HbStatusTone.Warning -> "Средний риск"
    HbStatusTone.Info -> "Информация"
    HbStatusTone.Success -> "Безопасно"
    HbStatusTone.Neutral -> "Нейтрально"
}

private const val WeightLabel = 0.32f

private const val WeightValue = 0.68f
