package io.github.aequicor.heartbeat.uikitsandbox.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbKeyHint
import io.github.aequicor.heartbeat.designsystem.components.HbListItem
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.components.HbSearchField
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

data class CommandPaletteItem(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val shortcut: List<String> = emptyList(),
    val group: String? = null,
)

/**
 * Command palette pattern (candidate for promotion to Aurora).
 *
 * The pattern combines the kit search field, list rows and key hints. The active row is marked with
 * a check and `selected` semantics, not only with a background. Arrow keys move the active row,
 * Enter runs it and Escape dismisses the palette; the query field keeps focus.
 */
@Composable
fun CommandPalette(
    query: String,
    onQueryChange: (String) -> Unit,
    items: List<CommandPaletteItem>,
    modifier: Modifier = Modifier,
    selectedIndex: Int = 0,
    onSelectedIndexChange: (Int) -> Unit = {},
    onRun: (CommandPaletteItem) -> Unit = {},
    onDismiss: (() -> Unit)? = null,
    loading: Boolean = false,
    errorMessage: String? = null,
    emptyMessage: String = "Ничего не найдено",
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    focusRequester: FocusRequester? = null,
) {
    val colors = HbTheme.colors
    val hovered by interactionSource.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val container = kitContainerColor(selected = false, enabled = enabled, hovered = hovered, pressed = false)
    val border = kitBorderColor(focused, selected = false, enabled = enabled)
    val shape = HbShapes.Large
    val activeIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = KitMetrics.CommandPaletteWidth)
            .heightIn(max = KitMetrics.CommandPaletteMaxHeight)
            .clip(shape)
            .background(container)
            .border(if (focused) KitMetrics.FocusBorder else KitMetrics.Border, border, shape)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onFocusChanged { focused = it.hasFocus }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown || items.isEmpty()) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.DirectionDown -> {
                        onSelectedIndexChange((activeIndex + 1) % items.size)
                        true
                    }

                    Key.DirectionUp -> {
                        onSelectedIndexChange((activeIndex - 1 + items.size) % items.size)
                        true
                    }

                    Key.Enter -> {
                        onRun(items[activeIndex])
                        true
                    }

                    Key.Escape -> {
                        onDismiss?.invoke()
                        true
                    }

                    else -> false
                }
            }
            .padding(HbSpacing.S),
        verticalArrangement = Arrangement.spacedBy(HbSpacing.S),
    ) {
        HbSearchField(
            value = query,
            onValueChange = onQueryChange,
            clearDescription = "Очистить поиск",
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            label = "Команда или файл",
            placeholder = "Введите команду, @файл или /команду",
            enabled = enabled,
        )
        when {
            loading -> HbProgress(label = "Ищем команды…")
            errorMessage != null -> Row(
                horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HbIcon(
                    glyph = HbIconGlyph.ShieldAlert,
                    size = KitMetrics.IconSmall,
                    tint = colors.status.error.foreground,
                )
                BasicText(
                    text = errorMessage,
                    style = HbTypography.Detail,
                    color = { colors.status.error.foreground },
                )
            }

            items.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
                BasicText(
                    text = emptyMessage,
                    style = HbTypography.Label,
                    color = { colors.text.secondary },
                )
                BasicText(
                    text = "Попробуйте другое имя файла, команды или инструмента.",
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
            }

            else -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
            ) {
                items.forEachIndexed { index, item ->
                    val active = index == activeIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(HbShapes.Small)
                            .background(if (active) colors.selection.background else colors.surface.base)
                            .semantics {
                                selected = active
                                if (item.group != null) {
                                    stateDescription = "${item.group}, ${if (active) "выбрано" else "не выбрано"}"
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HbListItem(
                            onClick = {
                                onSelectedIndexChange(index)
                                onRun(item)
                            },
                            modifier = Modifier.weight(1f),
                            enabled = enabled,
                            trailing = {
                                if (item.shortcut.isNotEmpty()) {
                                    HbKeyHint(keys = item.shortcut)
                                }
                                if (active) {
                                    HbIcon(
                                        glyph = HbIconGlyph.Check,
                                        size = KitMetrics.IconSmall,
                                        tint = colors.selection.indicator,
                                    )
                                }
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BasicText(
                                        text = item.title,
                                        style = HbTypography.Label,
                                        color = { colors.text.primary },
                                    )
                                    if (item.group != null) {
                                        HbChip(label = item.group, tone = HbStatusTone.Neutral)
                                    }
                                }
                                if (item.subtitle != null) {
                                    BasicText(
                                        text = item.subtitle,
                                        style = HbTypography.Metadata,
                                        color = { colors.text.muted },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HbKeyHint(keys = listOf("↑", "↓"))
            BasicText(
                text = "Навигация",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
            HbKeyHint(keys = listOf("Enter"))
            BasicText(
                text = "Запустить",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
            HbKeyHint(keys = listOf("Esc"))
            BasicText(
                text = "Закрыть",
                style = HbTypography.Metadata,
                color = { colors.text.muted },
            )
        }
    }
}
