package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbDivider
import io.github.aequicor.heartbeat.designsystem.components.HbSearchField
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection

/**
 * The catalog shell: five sections, search, categories, counters, entry list and the docs page.
 * At narrow widths the sidebar becomes a section strip and the list and docs share one column.
 */
@Composable
fun UiKitCatalogScreen(
    bootstrap: UiKitBootstrap.Ready,
    onRouteRequest: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val registry = bootstrap.registry
    var catalog by remember {
        mutableStateOf(UiKitCatalog.initial(bootstrap.effective.launch, registry))
    }
    var showDebug by remember { mutableStateOf(true) }
    var compactListOpen by remember { mutableStateOf(false) }
    val view = UiKitCatalog.view(registry, catalog)
    val colors = HbTheme.colors

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface.canvas),
    ) {
        val compact = maxWidth < KitMetrics.BreakpointCompact
        if (compact) {
            Column(modifier = Modifier.fillMaxSize().padding(KitMetrics.CatalogPadding)) {
                CompactSectionStrip(
                    selected = catalog.section,
                    counts = UiKitSection.entries.associateWith { registry.count(it) },
                    onSelect = { section ->
                        catalog = UiKitCatalog.selectSection(catalog, registry, section)
                        compactListOpen = true
                    },
                )
                UiKitTopBar(
                    view = view,
                    state = catalog,
                    compact = true,
                    showDebug = showDebug,
                    onQueryChange = { catalog = catalog.copy(query = it) },
                    onToggleDebug = { showDebug = !showDebug },
                )
                UiKitFilterRow(
                    view = view,
                    state = catalog,
                    onCategory = { value ->
                        catalog = catalog.copy(category = if (catalog.category == value) null else value)
                    },
                )
                HbDivider()
                if (compactListOpen || view.selected == null) {
                    UiKitEntryList(
                        view = view,
                        selectedId = view.selected?.id,
                        modifier = Modifier.weight(1f),
                        onSelect = { entry ->
                            catalog = UiKitCatalog.selectEntry(catalog, entry)
                            compactListOpen = false
                        },
                    )
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        UiKitDocsPage(
                            entry = view.selected,
                            registry = registry,
                            bootstrap = bootstrap,
                            previewState = view.previewState,
                            showDebug = showDebug,
                            emptyReason = view.emptyReason,
                            onPreviewState = { value ->
                                view.selected?.let { entry ->
                                    catalog = UiKitCatalog.setPreviewState(catalog, entry, value)
                                }
                            },
                            onBack = { compactListOpen = true },
                            onOpenRoute = onRouteRequest,
                        )
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
                UiKitSidebar(
                    selected = catalog.section,
                    counts = UiKitSection.entries.associateWith { registry.count(it) },
                    onSelect = { section ->
                        catalog = UiKitCatalog.selectSection(catalog, registry, section)
                    },
                    modifier = Modifier
                        .width(KitMetrics.SidebarWidth)
                        .fillMaxHeight(),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(KitMetrics.CatalogPadding),
                ) {
                    UiKitTopBar(
                        view = view,
                        state = catalog,
                        compact = false,
                        showDebug = showDebug,
                        onQueryChange = { catalog = catalog.copy(query = it) },
                        onToggleDebug = { showDebug = !showDebug },
                    )
                    UiKitFilterRow(
                        view = view,
                        state = catalog,
                        onCategory = { value ->
                            catalog = catalog.copy(category = if (catalog.category == value) null else value)
                        },
                    )
                    HbDivider()
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        UiKitEntryList(
                            view = view,
                            selectedId = view.selected?.id,
                            modifier = Modifier
                                .width(KitMetrics.ListWidth)
                                .fillMaxHeight(),
                            onSelect = { entry -> catalog = UiKitCatalog.selectEntry(catalog, entry) },
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(start = HbSpacing.M),
                        ) {
                            UiKitDocsPage(
                                entry = view.selected,
                                registry = registry,
                                bootstrap = bootstrap,
                                previewState = view.previewState,
                                showDebug = showDebug,
                                emptyReason = view.emptyReason,
                                onPreviewState = { value ->
                                    view.selected?.let { entry ->
                                        catalog = UiKitCatalog.setPreviewState(catalog, entry, value)
                                    }
                                },
                                onBack = null,
                                onOpenRoute = onRouteRequest,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UiKitTopBar(
    view: UiKitCatalogView,
    state: UiKitCatalogState,
    compact: Boolean,
    showDebug: Boolean,
    onQueryChange: (String) -> Unit,
    onToggleDebug: () -> Unit,
) {
    val colors = HbTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.M),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(HbSpacing.Xxs),
            ) {
                BasicText(
                    text = view.section.title,
                    style = HbTypography.PageTitle,
                    color = { colors.text.primary },
                )
                BasicText(
                    text = view.section.description,
                    style = HbTypography.Detail,
                    color = { colors.text.secondary },
                )
            }
            HbButton(
                text = if (showDebug) "Скрыть debug" else "Debug",
                onClick = onToggleDebug,
                variant = HbButtonVariant.Ghost,
            )
        }
        UiKitSearch(
            query = state.query,
            onQueryChange = onQueryChange,
            modifier = if (compact) Modifier.fillMaxWidth() else Modifier.widthIn(min = KitMetrics.SearchMinWidth),
        )
    }
}

@Composable
private fun UiKitSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    HbSearchField(
        value = query,
        onValueChange = onQueryChange,
        clearDescription = "Очистить поиск по киту",
        modifier = modifier.fillMaxWidth(),
        label = "Поиск по киту",
        placeholder = "Название, id, тег или раздел",
    )
}

@Composable
private fun UiKitFilterRow(
    view: UiKitCatalogView,
    state: UiKitCatalogState,
    onCategory: (String) -> Unit,
) {
    val colors = HbTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
        ) {
            BasicText(
                text = view.counter,
                style = HbTypography.Metadata,
                color = { colors.text.secondary },
                modifier = Modifier.weight(1f),
            )
            if (state.category != null) {
                HbButton(
                    text = "Сбросить категорию",
                    onClick = { onCategory(state.category.orEmpty()) },
                    variant = HbButtonVariant.Ghost,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
            verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
        ) {
            view.categories.forEach { category ->
                val active = state.category == category.name
                UiKitFilterChip(
                    label = "${category.name} · ${category.count}",
                    active = active,
                    onClick = { onCategory(category.name) },
                )
            }
        }
    }
}

@Composable
private fun CompactSectionStrip(
    selected: UiKitSection,
    counts: Map<UiKitSection, Int>,
    onSelect: (UiKitSection) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.Xs),
    ) {
        UiKitSection.entries.forEach { section ->
            val active = section == selected
            HbButton(
                text = "${section.title} ${counts[section] ?: 0}",
                onClick = { onSelect(section) },
                variant = if (active) HbButtonVariant.Secondary else HbButtonVariant.Ghost,
            )
        }
    }
}

@Composable
private fun UiKitFilterChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                selected = active
                role = Role.Button
            },
    ) {
        io.github.aequicor.heartbeat.designsystem.components.HbChip(
            label = label,
            selected = active,
        )
    }
}
