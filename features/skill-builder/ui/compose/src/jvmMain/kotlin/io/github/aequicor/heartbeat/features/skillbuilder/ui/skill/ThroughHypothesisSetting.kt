package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import io.github.aequicor.heartbeat.designsystem.components.HbCheckbox
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraSettingsTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

internal const val ThroughLimitLabel = "Лимит сквозных повторов"
private const val ThroughHint = "Агент доработает гипотезу по результатам оценки и проверит её снова. " +
    "Первая серия в лимит не входит."

@Composable
internal fun ThroughHypothesisSetting(hypothesis: Hypothesis, defaultLimit: Int, onChange: (Hypothesis) -> Unit) {
    val limit = hypothesis.throughRepeatLimit
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        ThroughCheckbox(limit != null) { checked ->
            val next = if (checked) defaultLimit else null
            onChange(hypothesis.copy(throughRepeatLimit = next))
        }
        if (limit != null) {
            RepeatCount(ThroughLimitLabel, limit, { onChange(hypothesis.copy(throughRepeatLimit = it)) })
        }
    }
}

@Composable
internal fun RepeatCount(label: String, limit: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkillText(label, Modifier.weight(1f, fill = false), size = 13)
        SkillCountField(
            label, limit, onChange,
            Modifier.size(Tokens.CountWidth * scale, Tokens.CountHeight * scale),
        )
    }
}

@Composable
private fun ThroughCheckbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    HbTheme(
        appearance = HbAppearance.Light,
        motion = HbTheme.motion,
        textScale = HbTheme.textScale,
        fontFamily = HbTypography.Label.fontFamily,
    ) {
        HbAuroraSettingsTheme {
            HbTooltip(ThroughHint) {
                HbCheckbox("Сквозная гипотеза", checked, onCheckedChange, Modifier.skillFocus())
            }
        }
    }
}
