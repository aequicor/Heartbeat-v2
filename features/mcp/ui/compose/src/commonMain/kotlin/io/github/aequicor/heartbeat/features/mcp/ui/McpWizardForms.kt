package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbCheckbox
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings.Duration
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings.Mode
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings.Transport
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction as Action
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.ConnectionForm as Form
import ru.aequicor.uikit.workspace.ConnectionLayout
import ru.aequicor.uikit.workspace.WorkspaceLayout

@Composable
internal fun McpConnectionForm(editor: McpWizardState.Editor, dispatch: (Action) -> Unit) {
    val enabled = !editor.checking && !editor.saving
    val colors = HbTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        McpLineField(editor.name, { dispatch(Action.Name(it)) }, label = "Название",
            placeholder = if (editor.transport == Transport.Agent) "Например, Инструменты проекта" else "Например, GitHub",
            modifier = Modifier.widthIn(max = ConnectionLayout.NameWidth).fillMaxWidth(), enabled = enabled)
    }
    McpFieldLabel("Тип подключения")
    TransportChoices(editor, enabled) { dispatch(Action.Transport(it)) }
    if (editor.transport == Transport.Agent) {
        McpAgentForm(editor.agent, dispatch, enabled)
        return
    }
    if (editor.transport == Transport.Stdio) {
        McpText("Локальный запуск доступен только на Windows после проверки средств изоляции", color = colors.text.muted)
        Column(Modifier.width(ConnectionLayout.DurationWidth)) {
            McpText("Срок подключения", color = colors.text.muted)
            McpChoice(
                editor.duration,
                Duration.entries,
                Duration::label,
                { dispatch(Action.Duration(it)) },
                Modifier.fillMaxWidth(),
                enabled && editor.localSandboxAvailable,
            )
        }
        return
    }
    McpLineField(
        editor.endpoint,
        { dispatch(Action.Endpoint(it)) },
        label = "Адрес сервера",
        placeholder = "https://server.example/mcp",
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
    )
    val message = editor.message
    if (message != null) McpText(message, color = colors.status.error.foreground)
    HbCheckbox("Разрешить локальный адрес сервера", editor.allowLocalAddresses, { dispatch(Action.LocalAddresses(it)) }, enabled = enabled)
    McpText("HTTP-заголовки", color = colors.text.muted)
    Column(
        Modifier.fillMaxWidth().clip(HbShapes.Medium)
            .border(WorkspaceLayout.Stroke, colors.border.subtle, HbShapes.Medium),
    ) {
        Row(Modifier.fillMaxWidth().background(colors.surface.subtle).padding(WorkspaceLayout.ChromeInset)) {
            McpText("Заголовок", Modifier.weight(1f), colors.text.muted)
            McpText("Значение", Modifier.weight(1f), colors.text.muted)
        }
        editor.headers.forEachIndexed { index, row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = WorkspaceLayout.Space),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
                verticalAlignment = Alignment.Bottom,
            ) {
                HbTextField(row.name, { dispatch(Action.HeaderName(index, it)) }, Modifier.weight(1f),
                    label = "Имя заголовка", enabled = enabled)
                HbTextField(row.value.orEmpty(), { dispatch(Action.HeaderValue(index, it)) }, Modifier.weight(1f),
                    label = "Значение заголовка", placeholder = if (row.value == null) "••••••••" else "",
                    visualTransformation = PasswordVisualTransformation(), enabled = enabled)
                HbButton("Удалить", { dispatch(Action.DeleteHeader(index)) }, enabled = enabled, variant = HbButtonVariant.Secondary)
            }
        }
        HbButton(
            "+ Добавить заголовок", { dispatch(Action.AddHeader) }, Modifier.fillMaxWidth(),
            enabled = enabled, variant = HbButtonVariant.Ghost,
        )
    }
}

@Composable
private fun TransportChoices(editor: McpWizardState.Editor, enabled: Boolean, onSelect: (Transport) -> Unit) {
    val roles = Form.current
    val colors = HbTheme.colors
    val transports = listOf(
        Transport.Http to "Streamable HTTP",
        Transport.Stdio to "Локально в песочнице",
        Transport.Agent to "Через агента",
    )
    val style = HbTypography.Body.copy(
        fontSize = Form.TextSize * HbTheme.textScale,
        lineHeight = Form.TextLine * HbTheme.textScale,
        textAlign = TextAlign.Center,
    )
    val minimumWidth = minimumChoiceWidth(transports.map { it.second }, style)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(HbShapes.Medium).background(roles.TransportFill)) {
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (maxWidth < minimumWidth * transports.size) 1 else transports.size,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for ((transport, label) in transports) {
                val available = enabled && (transport != Transport.Stdio || editor.localSandboxAvailable)
                val selected = editor.transport == transport
                Box(
                    Modifier.weight(1f).heightIn(min = ConnectionLayout.TransportChoiceHeight)
                        .background(if (selected) roles.TransportSelected else roles.TransportFill)
                        .selectable(selected, enabled = available, role = Role.RadioButton) { onSelect(transport) }
                        .padding(WorkspaceLayout.SmallGap),
                    contentAlignment = Alignment.Center,
                ) {
                    AuroraText(
                        label,
                        style = style,
                        color = { if (available) colors.text.primary else colors.text.muted },
                    )
                }
            }
        }
    }
}

@Composable
internal fun McpProjectsForm(editor: McpWizardState.Editor, projects: List<McpWizardState.Project>, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    McpText("Выберите проекты")
    McpText("Подключение будет доступно в отмеченных проектах. Доступ можно настроить позже.", color = colors.text.muted)
    if (editor.projectsUnavailable) {
        McpText("Не удалось загрузить проекты", color = colors.status.error.foreground)
        HbButton("Назад к подключению", { dispatch(Action.Back) }, variant = HbButtonVariant.Secondary)
    } else if (projects.isEmpty()) {
        McpText("Нет доступных проектов", color = colors.text.muted)
    }
    for (project in projects) {
        HbCheckbox(
            project.title,
            project.id in editor.selectedProjects,
            { dispatch(Action.SetProject(project.id, it)) },
            Modifier.fillMaxWidth().padding(vertical = WorkspaceLayout.SmallGap),
        )
        Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).background(colors.border.subtle))
    }
}

@Composable
internal fun McpToolsForm(editor: McpWizardState.Editor, projects: List<McpWizardState.Project>, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    val selected = projects.filter { it.id in editor.selectedProjects }
    if (selected.isEmpty()) {
        McpText("Проекты не выбраны", color = colors.text.muted)
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < ConnectionLayout.NameWidth * HbTheme.textScale
        val permissionWidth = ConnectionLayout.ToolPermissionWidth + WorkspaceLayout.PaneGap
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.PaneGap),
            verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.ContentInset),
        ) {
            Column(
                if (stacked) Modifier.fillMaxWidth() else Modifier.width(ConnectionLayout.ToolProjectsWidth),
                verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.SmallGap),
            ) {
                McpText("Проекты")
                for (project in selected) {
                    val current = project.id == editor.toolProject
                    val count = editor.tools[project.id].orEmpty().count { it.mode != Mode.Denied }
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (current) colors.selection.background else colors.surface.canvas)
                            .selectable(current, enabled = !editor.saving) {
                                dispatch(Action.SelectToolProject(project.id))
                            }
                            .padding(WorkspaceLayout.Space),
                    ) {
                        McpText(project.title)
                        McpText("Инструментов · $count", color = colors.text.muted)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.ControlGap)) {
                McpText("Настройки инструментов")
                val tools = editor.tools[editor.toolProject].orEmpty()
                if (tools.isEmpty()) McpText("Сервер не предоставил инструменты", color = colors.text.muted)
                else Row(Modifier.fillMaxWidth().background(colors.surface.subtle).padding(WorkspaceLayout.Space)) {
                    McpText("Инструмент", Modifier.weight(1f), colors.text.muted)
                    McpText("Разрешение", Modifier.width(permissionWidth), colors.text.muted)
                }
                for (tool in tools) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        McpText(tool.name, Modifier.weight(1f))
                        McpChoice(tool.mode, Mode.entries, Mode::label, { dispatch(Action.ToolMode(tool.name, it)) },
                            Modifier.width(permissionWidth), enabled = !editor.saving)
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> McpChoice(
    value: T,
    choices: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    HbMenu(expanded, { expanded = false }, choices.map { choice ->
        HbMenuAction(label(choice), { expanded = false; onSelect(choice) }, selected = choice == value)
    }, modifier) { anchor ->
        HbButton(label(value), { expanded = true }, anchor.fillMaxWidth(), enabled = enabled, variant = HbButtonVariant.Secondary)
    }
}

private fun Duration.label(): String = when (this) {
    Duration.FiveMinutes -> "5 минут"
    Duration.FifteenMinutes -> "15 минут"
    Duration.ThirtyMinutes -> "30 минут"
    Duration.OneHour -> "1 час"
    Duration.ThreeHours -> "3 часа"
    Duration.SixHours -> "6 часов"
    Duration.Unlimited -> "Бессрочно"
}

private fun Mode.label(): String = when (this) {
    Mode.Denied -> "Запрещён"
    Mode.Confirm -> "С подтверждением"
    Mode.Allowed -> "Разрешён"
}
