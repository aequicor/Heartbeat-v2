package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.PlantUmlNavigation
import ru.aequicor.uikit.workspace.DiagramLayout as Diagram
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun PlantUmlNavigationPanel(
    navigation: PlantUmlNavigation,
    selection: String?,
    onSelect: (PlantUmlNavigation.Row) -> Unit,
    onHide: () -> Unit,
    modifier: Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val screenDiagramRoles = Diagram.current
    var opened by rememberSaveable { mutableStateOf(listOf("systems")) }
    val visible = buildList {
        fun visit(row: PlantUmlNavigation.Row, depth: Int) {
            add(row to depth)
            if (row.id in opened) row.children.forEach { visit(it, depth + 1) }
        }
        navigation.roots.forEach { visit(it, 0) }
    }
    Column(modifier.background(workspaceInk.Pearl)) {
        PlantUmlPaneHeader("Структура") {
            Spacer(Modifier.weight(1f))
            PlantUmlPanelButton("Скрыть структуру", left = true, active = true, onClick = onHide)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = Layout.Space, vertical = Layout.SmallGap)) {
            items(visible, key = { it.first.id }) { (row, depth) ->
                val expanded = row.id in opened
                val selected = row.id == selection
                Row(
                    Modifier.fillMaxWidth().heightIn(min =
                        if (row.kind == PlantUmlNavigation.Kind.Relation) Diagram.RelationHeight else
                            Diagram.NodeHeight)
                        .clip(workspaceShapes.rounded(Diagram.NodeRadius))
                        .background(if (selected) screenDiagramRoles.Selection else Color.Transparent)
                        .padding(start = (depth.coerceAtMost(7) * 14).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (row.children.isNotEmpty()) {
                        Box(
                            Modifier.size(Diagram.ToggleWidth, Diagram.NodeHeight)
                                .semantics { contentDescription = (if (expanded) "Свернуть " else "Развернуть ") + row.label }
                                .clickable(role = Role.Button) {
                                    opened = if (expanded) opened - row.id else opened + row.id
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else -90f),
                                tint = workspaceInk.DesktopWorkMuted, size = Layout.SmallGlyph)
                        }
                    } else Spacer(Modifier.size(Diagram.ToggleWidth, Diagram.NodeHeight))
                    Row(
                        Modifier.weight(1f).heightIn(min = Diagram.NodeHeight).semantics { this.selected = selected }
                            .clickable(role = Role.Button) {
                                if (row.line != null) onSelect(row)
                                else opened = if (expanded) opened - row.id else opened + row.id
                            }.padding(end = Layout.ControlGap),
                        horizontalArrangement = Arrangement.spacedBy(Diagram.NodeGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (row.kind) {
                            PlantUmlNavigation.Kind.Group, PlantUmlNavigation.Kind.Container ->
                                HbIcon(HbIconGlyph.FolderOpen, size = Layout.SmallGlyph,
                                    tint = workspaceInk.DesktopWorkMuted)
                            PlantUmlNavigation.Kind.Element -> PlantUmlGlyph(PlantUmlIcon.Layers,
                                workspaceInk.DesktopWorkMuted)
                            PlantUmlNavigation.Kind.Relation -> PlantUmlGlyph(PlantUmlIcon.Link,
                                workspaceInk.DesktopWorkMuted)
                            PlantUmlNavigation.Kind.Field -> Unit
                        }
                        Column(Modifier.weight(1f)) {
                            AuroraText(row.label, small = true, lines = 1)
                            if (row.kind == PlantUmlNavigation.Kind.Relation)
                                AuroraText(row.detail, color = workspaceInk.DesktopWorkMuted, small = true, lines = 1)
                        }
                        val value = if (row.kind == PlantUmlNavigation.Kind.Group) row.children.size.toString()
                            else row.detail.takeUnless { row.kind == PlantUmlNavigation.Kind.Relation }.orEmpty()
                        if (value.isNotEmpty()) AuroraText(value, color = workspaceInk.DesktopWorkMuted,
                            small = true, lines = 1)
                    }
                }
            }
        }
    }
}
