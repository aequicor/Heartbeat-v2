package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbDisclosure
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitInitial
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitOverrideSource
import ru.aequicor.uikit.components.AuroraText

/**
 * Visible launch contract: the code default, the effective route after automation overrides, the
 * typed initial parameters and the exact edit needed to change them.
 */
@Composable
fun UiKitDebugPanel(
    bootstrap: UiKitBootstrap.Ready,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    val effective = bootstrap.effective
    val launch = effective.launch
    val overrides = effective.sources.entries
        .filter { it.value != UiKitOverrideSource.Code }
        .joinToString { "${it.key}=${it.value}" }
        .ifBlank { "нет, всё из UiKitInitial.kt" }

    HbDisclosure(
        title = "Launch и debug",
        subtitle = "initial params, override и источник истины",
        expanded = true,
        onExpandedChange = {},
        status = HbStatusTone.Info,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HbSpacing.S),
            verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HbChip(label = "Эффективный маршрут", tone = HbStatusTone.Info)
                AuroraText(
                    text = "${launch.route}@${launch.state}",
                    style = HbTypography.Code,
                    color = { colors.text.primary },
                )
            }
            DebugRow("Код (UiKitInitial.launch)", "${UiKitInitial.launch.route}@${UiKitInitial.launch.state}")
            DebugRow("Override", overrides)
            DebugRow("appearance", "${launch.appearance} · ${effective.sourceOf("appearance")}")
            DebugRow("density", "${launch.density} · ${effective.sourceOf("density")}")
            DebugRow("width", "${launch.width} · ${effective.sourceOf("width")}")
            DebugRow("rtl", "${launch.rtl} · ${effective.sourceOf("rtl")}")
            DebugRow("reducedMotion", "${launch.reducedMotion} · ${effective.sourceOf("reduced-motion")}")
            DebugRow("registry", "v${bootstrap.registry.version} · ${bootstrap.registry.total} элементов · " +
                bootstrap.registry.updatedAt)
            AuroraText(
                text = "Initial params (типизированы)",
                style = HbTypography.Label,
                color = { colors.text.primary },
            )
            bootstrap.params.forEach { (name, value) ->
                DebugRow(name, "${value.type} = ${value.display}")
            }
            AuroraText(
                text = "Изменить в коде: UiKitInitial.launch.copy(id = \"${bootstrap.entry.id}\", " +
                    "state = \"${bootstrap.state}\")",
                style = HbTypography.Code,
                color = { colors.text.secondary },
            )
            AuroraText(
                text = "CI: -Phb.uikit.id=${bootstrap.entry.id} -Phb.uikit.state=${bootstrap.state} " +
                    "или HB_UIKIT_ID / HB_UIKIT_STATE. Код остаётся главным способом.",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
        }
    }
}

@Composable
private fun DebugRow(label: String, value: String) {
    val colors = HbTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.M),
        verticalAlignment = Alignment.Top,
    ) {
        AuroraText(
            text = label,
            style = HbTypography.Metadata,
            color = { colors.text.muted },
            modifier = Modifier.width(KitMetrics.DebugLabelWidth),
        )
        AuroraText(
            text = value,
            style = HbTypography.Code,
            color = { colors.text.primary },
            modifier = Modifier.weight(1f),
        )
    }
}
