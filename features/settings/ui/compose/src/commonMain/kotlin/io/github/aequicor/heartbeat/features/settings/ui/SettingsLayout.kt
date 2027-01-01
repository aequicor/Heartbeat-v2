package io.github.aequicor.heartbeat.features.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbDivider
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.settings.api.SettingsPageId
import io.github.aequicor.heartbeat.features.settings.component.SettingsComponent
import io.github.aequicor.heartbeat.features.settings.ui.components.SettingsBackIcon
import io.github.aequicor.heartbeat.features.settings.ui.components.SettingsCaption
import io.github.aequicor.heartbeat.features.settings.ui.components.SettingsSidebar
import ru.aequicor.uikit.templates.NavigationShellTemplate
import ru.aequicor.uikit.workspace.WorkspaceLayout

/** Keep the provider and its draft mounted when the sidebar stops fitting beside it. */
@Composable
internal fun SettingsLayout(
    component: SettingsComponent,
    registry: ComposeSettingsPageRegistry,
    selectedPageId: SettingsPageId?,
    onSearch: () -> Unit,
    onSelect: (SettingsPageId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var drawer by remember(component) { mutableStateOf(false) }
    SettingsSystemBack {
        if (drawer) drawer = false else onBack()
    }
    NavigationShellTemplate(
        isDrawerOpen = drawer,
        onDrawerOpenChange = { drawer = it },
        modifier = modifier,
        topBar = { compact ->
            SettingsCaption()
            if (compact) {
                CompactToolbar(
                    onBack = onBack,
                    onSearch = onSearch,
                    hasSections = component.pages.size > 1,
                    onSections = { drawer = true },
                )
            } else {
                SideEffect(Unit) { drawer = false }
            }
        },
        sidebar = { compact ->
            val width = if (compact) Modifier.width(WorkspaceLayout.SettingsNavigationWidth)
                else Modifier.fillMaxWidth()
            Box(width.fillMaxHeight()) {
                SettingsSidebar(
                    pages = component.pages,
                    selectedPageId = selectedPageId,
                    registry = registry,
                    onSearch = {
                        drawer = false
                        onSearch()
                    },
                    onSelect = {
                        drawer = false
                        onSelect(it)
                    },
                    onBack = {
                        drawer = false
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                HbDivider(Modifier.align(Alignment.CenterEnd), vertical = true)
            }
        },
    ) { content() }
}

@Composable
internal expect fun SettingsSystemBack(onBack: () -> Unit)

@Composable
private fun CompactToolbar(
    onBack: () -> Unit,
    onSearch: () -> Unit,
    hasSections: Boolean,
    onSections: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(HbTheme.colors.surface.raised).padding(HbSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HbIconButton("Назад в чат", onBack) { SettingsBackIcon(HbTheme.colors.text.primary) }
        HbText("Настройки", Modifier.weight(1f).padding(horizontal = HbSpacing.Xs), HbTypography.Title)
        if (hasSections) {
            HbIconButton("Разделы настроек", onSections) { HbIcon(HbIconGlyph.ChevronDown) }
        }
        HbIconButton("Найти настройку", onSearch) { HbIcon(HbIconGlyph.Search) }
    }
    HbDivider()
}
