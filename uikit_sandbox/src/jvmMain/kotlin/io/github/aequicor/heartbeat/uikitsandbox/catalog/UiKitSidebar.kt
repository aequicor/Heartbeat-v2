package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbDivider
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection
import ru.aequicor.uikit.components.AuroraText

/** Five sections, each with its own counter; the sidebar is the primary navigation of the catalog. */
@Composable
fun UiKitSidebar(
    selected: UiKitSection,
    counts: Map<UiKitSection, Int>,
    onSelect: (UiKitSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    Column(
        modifier = modifier
            .background(colors.surface.base)
            .padding(HbSpacing.M),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.M),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
            AuroraText(
                text = "Aurora UI kit",
                style = HbTypography.Title,
                color = { colors.text.primary },
            )
            AuroraText(
                text = "Каталог, docs и playground дизайн-системы",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
        }
        HbDivider()
        Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
            UiKitSection.entries.forEach { section ->
                SectionRow(
                    section = section,
                    count = counts[section] ?: 0,
                    active = section == selected,
                    onClick = { onSelect(section) },
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Bottom,
        ) {
            HbDivider()
            AuroraText(
                text = "Docs и реестр генерируются одной командой",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
                modifier = Modifier.padding(top = HbSpacing.S),
            )
            AuroraText(
                text = ":uikit_sandbox:generateUiKitDocs",
                style = HbTypography.Code,
                color = { colors.text.secondary },
            )
            AuroraText(
                text = ":uikit_sandbox:verifyUiKit",
                style = HbTypography.Code,
                color = { colors.text.secondary },
            )
        }
    }
}

@Composable
private fun SectionRow(
    section: UiKitSection,
    count: Int,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = HbTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KitMetrics.SectionRowMinHeight)
            .clip(HbShapes.Small)
            .background(if (active) colors.selection.background else colors.surface.base)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                selected = active
                role = Role.Tab
            }
            .padding(horizontal = HbSpacing.S, vertical = HbSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
    ) {
        AuroraText(
            text = section.title,
            style = HbTypography.Label,
            color = { if (active) colors.selection.foreground else colors.text.primary },
            modifier = Modifier.weight(1f),
        )
        HbChip(label = count.toString(), selected = active)
    }
}
