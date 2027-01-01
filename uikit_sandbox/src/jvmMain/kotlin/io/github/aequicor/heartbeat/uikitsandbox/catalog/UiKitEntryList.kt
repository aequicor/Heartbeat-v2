package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.registry.UiKitEntry
import ru.aequicor.uikit.components.AuroraText

/** Result list of the active section, with the reason when it is empty. */
@Composable
fun UiKitEntryList(
    view: UiKitCatalogView,
    selectedId: String?,
    onSelect: (UiKitEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(end = HbSpacing.S),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
    ) {
        if (view.emptyReason != null) {
            EmptyList(view.emptyReason)
        } else {
            view.entries.forEach { entry ->
                EntryRow(
                    entry = entry,
                    active = entry.id == selectedId,
                    onClick = { onSelect(entry) },
                )
            }
        }
        AuroraText(
            text = "Счётчик: ${view.counter}",
            style = HbTypography.Metadata,
            color = { colors.text.muted },
            modifier = Modifier.padding(top = HbSpacing.S),
        )
    }
}

@Composable
private fun EntryRow(
    entry: UiKitEntry,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = HbTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KitMetrics.ListRowMinHeight)
            .clip(HbShapes.Small)
            .background(if (active) colors.selection.background else colors.surface.canvas)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                selected = active
                role = Role.Button
            }
            .padding(horizontal = HbSpacing.S, vertical = HbSpacing.Xs),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            AuroraText(
                text = entry.title,
                style = HbTypography.Label,
                color = { if (active) colors.selection.foreground else colors.text.primary },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            HbChip(
                label = entry.status.label,
                tone = entry.status.tone,
            )
        }
        AuroraText(
            text = entry.summary,
            style = HbTypography.Metadata,
            color = { colors.text.secondary },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
            AuroraText(
                text = entry.id,
                style = HbTypography.Code,
                color = { colors.text.muted },
                modifier = Modifier.width(KitMetrics.KeyColumnWidth),
            )
            entry.categories.take(2).forEach { category ->
                HbChip(label = category)
            }
        }
    }
}

@Composable
private fun EmptyList(reason: UiKitEmptyReason) {
    val colors = HbTheme.colors
    val (title, hint) = when (reason) {
        UiKitEmptyReason.EmptySection -> "В разделе пока нет элементов" to
            "Добавьте элемент через :uikit_sandbox:scaffoldUiKit и заполните port brief."

        UiKitEmptyReason.NoSearchResults -> "Ничего не найдено" to
            "Измените запрос или сбросьте категорию: каталог не подменяет результат."

        UiKitEmptyReason.NoCategoryResults -> "В этой категории нет элементов" to
            "Выберите другую категорию или сбросьте фильтр."
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = KitMetrics.EmptyMinHeight)
            .padding(HbSpacing.M),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
    ) {
        HbChip(label = "Пусто", tone = HbStatusTone.Warning)
        AuroraText(
            text = title,
            style = HbTypography.Label,
            color = { colors.text.primary },
        )
        AuroraText(
            text = hint,
            style = HbTypography.Detail,
            color = { colors.text.secondary },
        )
    }
}
