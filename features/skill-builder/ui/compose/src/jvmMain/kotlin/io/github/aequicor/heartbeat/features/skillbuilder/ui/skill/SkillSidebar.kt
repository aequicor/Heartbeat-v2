package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

private const val CollapsedAngle = -90f
private const val CaptionSize = 12

@Composable
internal fun SkillSidebar(state: SkillState, onOpenFolder: () -> Unit, onAction: (SkillAction) -> Unit) {
    var search by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val project = state.current?.project ?: state.projects.firstOrNull()?.id
    SideEffect(project) { search = false; filter = "" }
    fun reset() {
        search = false
        filter = ""
    }
    Box(Modifier.fillMaxHeight().width(Layout.SidebarWithGap).background(Tokens.SidebarCanvas)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Tokens.SidebarInset, vertical = Layout.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
        ) {
            SidebarActions(
                enabled = project != null && state.busy == null,
                searching = search,
                onCreate = {
                    if (project != null) {
                        reset()
                        onAction(SkillAction.Create(project))
                    }
                },
                onSearch = { if (search) reset() else search = true },
            )
            OpenFolderButton(state.busy == null, onOpenFolder)
            if (search) SidebarFilter(filter, { filter = it }, ::reset)
            Spacer(Modifier.height(Layout.ContentInset))
            SkillText("Проекты", Modifier.padding(start = Layout.Space), size = CaptionSize, color = Tokens.FieldMuted)
            val matches = state.experiments.filter { it.name.contains(filter, ignoreCase = true) }
            if (matches.isEmpty() && filter.isNotBlank()) {
                SkillText("Ничего не найдено")
                SkillButton("Сбросить поиск", ::reset)
            }
            SidebarProjects(state, matches, filter, onAction)
        }
        Spacer(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(Layout.Stroke).background(Tokens.MatrixOutline),
        )
    }
}

@Composable
private fun SidebarActions(
    enabled: Boolean,
    searching: Boolean,
    onCreate: () -> Unit,
    onSearch: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.SidebarActionGap)) {
        Box(
            Modifier.weight(1f).height(Tokens.SidebarActionHeight)
                .sidebarAction(if (enabled) Tokens.MatrixMarker else Tokens.DisabledAction,
                    Tokens.ActionHover, enabled, onCreate),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
                verticalAlignment = Alignment.CenterVertically) {
                HbIcon(HbIconGlyph.Plus, tint = Tokens.OnAction, size = Tokens.HeaderIcon)
                BasicText("Эксперимент", style = HbTypography.Label.copy(
                    color = Tokens.OnAction, fontSize = Tokens.SidebarLabelSize, fontWeight = FontWeight.Medium,
                ))
            }
        }
        val label = if (searching) "Закрыть поиск" else "Поиск"
        Box(
            Modifier.size(Tokens.SidebarActionHeight).semantics { contentDescription = label }
                .sidebarAction(Tokens.SidebarSearchSurface, Tokens.Outline, true, onSearch),
            contentAlignment = Alignment.Center,
        ) {
            val icon = if (searching) HbIconGlyph.Close else HbIconGlyph.Search
            HbIcon(icon, tint = Tokens.MatrixInk, size = Layout.Glyph)
        }
    }
}

@Composable
internal fun Modifier.sidebarAction(base: Color, hover: Color, enabled: Boolean, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Layout.NavigationRowRadius)
    return clip(shape)
        .background(if (enabled && hovered) hover else base)
        .then(if (focused) Modifier.border(Layout.Stroke, Tokens.FieldOutline, shape) else Modifier)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
}

@Composable
private fun SidebarFilter(filter: String, onFilterChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    SideEffect(Unit) { focus.requestFocus() }
    SkillField(
        filter,
        "Поиск экспериментов",
        onFilterChange,
        Modifier.focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                onClose()
                true
            } else false
        },
    )
}

@Composable
private fun SidebarProjects(
    state: SkillState,
    matches: List<Experiment>,
    filter: String,
    onAction: (SkillAction) -> Unit,
) {
    var collapsed by remember(state.current?.project) { mutableStateOf(setOf<String>()) }
    var filteredCollapsed by remember(filter) { mutableStateOf(setOf<String>()) }
    val groups = matches.groupBy { it.project }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
    ) {
        for (item in state.projects) {
            val items = groups[item.id].orEmpty()
            if (filter.isBlank() || items.isNotEmpty()) key(item.id) {
                val hidden = if (filter.isBlank()) collapsed else filteredCollapsed
                val open = item.id !in hidden
                ActiveProject(state, item, items.isEmpty(), open, {
                    val next = if (open) hidden + item.id else hidden - item.id
                    if (filter.isBlank()) collapsed = next else filteredCollapsed = next
                }, onAction)
                if (open && items.isNotEmpty()) SidebarEntries(state, items, onAction)
            }
        }
        if (filter.isBlank() && state.archivedProjects.isNotEmpty()) ArchiveGroup(state, onAction)
    }
}

@Composable
private fun ActiveProject(
    state: SkillState,
    project: SkillState.Project,
    empty: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { ProjectHeading(project.name, open, onToggle) }
        if (empty) NewExperiment(project, state.busy == null, { onAction(SkillAction.Create(project.id)) })
        if (project.id != ":unbound:") ProjectActions(state, project, false, onAction)
    }
}

@Composable
private fun ArchiveGroup(state: SkillState, onAction: (SkillAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.CompactGap)) {
        Spacer(Modifier.height(Layout.Space))
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(Tokens.MatrixOutline))
        ProjectHeading("Архив", open) { open = !open }
        if (open) {
            state.archivedProjects.forEach { project ->
                key(project.id) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Tokens.PanelInset),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            project.name, Modifier.weight(1f),
                            style = HbTypography.Body.copy(
                                color = Tokens.HeaderMuted, fontSize = Tokens.SidebarLabelSize,
                            ),
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 2,
                        )
                        ProjectActions(state, project, true, onAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectHeading(name: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(Tokens.CountHeight)
            .sidebarAction(Tokens.SidebarCanvas, Tokens.HeaderHover, true, onToggle)
            .padding(horizontal = Layout.SmallGap),
        horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HbIcon(HbIconGlyph.FolderOpen, size = Layout.Glyph, tint = Tokens.MatrixInk)
        BasicText(
            name,
            Modifier.weight(1f),
            style = HbTypography.Label.copy(
                color = Tokens.MatrixInk, fontSize = Tokens.ComparisonColHeaderSize, fontWeight = FontWeight.SemiBold,
            ),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
        )
        HbIcon(
            HbIconGlyph.ChevronDown,
            Modifier.rotate(if (expanded) 0f else CollapsedAngle),
            tint = Tokens.MatrixInk,
            size = Layout.MessageMenuChevron,
        )
    }
}

@Composable
private fun SidebarEntries(
    state: SkillState,
    entries: List<Experiment>,
    onAction: (SkillAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.CompactGap)) {
        for (entry in entries) {
            val current = entry.id == state.current?.id
            val background = if (current) Tokens.SelectionSurface else Tokens.SidebarCanvas
            Box(
                Modifier.fillMaxWidth().heightIn(min = Tokens.SidebarRowHeight)
                    .semantics { selected = current }
                    .sidebarAction(background, Tokens.ControlSurface, state.busy == null) {
                        onAction(SkillAction.Select(entry.id))
                    }
                    .padding(horizontal = Layout.Space, vertical = Tokens.SecondaryInset)
                    .padding(start = Tokens.PanelInset),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    entry.name,
                    style = HbTypography.Body.copy(
                        color = Tokens.MatrixInk, fontSize = Tokens.SidebarLabelSize,
                        lineHeight = Tokens.BodyLineHeight,
                        fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                    ),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun NewExperiment(project: SkillState.Project, enabled: Boolean, onCreate: () -> Unit) {
    val label = "Создать эксперимент в проекте «${project.name}»"
    HbTooltip(label) {
        Box(
            Modifier.size(Tokens.IconTarget).semantics { contentDescription = label }
                .sidebarAction(Tokens.SidebarCanvas, Tokens.HeaderHover, enabled, onCreate),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(HbIconGlyph.Plus, tint = Tokens.HeaderMuted, size = Tokens.HeaderIcon)
        }
    }
}
