package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.HbCheckbox
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchApproval
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedLaunchDetails.Prefix
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction as Action
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState
import ru.aequicor.uikit.workspace.ConnectionForm as Form
import ru.aequicor.uikit.workspace.ConnectionLayout
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout

@Composable
internal fun McpAgentForm(agent: McpWizardState.Agent, dispatch: (Action) -> Unit, enabled: Boolean) {
    val workspaceInk = WorkspaceColors.current
    val colors = HbTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space)) {
        HbIcon(HbIconGlyph.McpInfo, tint = colors.text.primary, size = WorkspaceLayout.Glyph)
        McpText("Агент выполняет команду в своей среде и управляет доступом к файлам, сети и инструментам.")
    }
    AgentEngines(agent, dispatch, enabled)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            McpFieldLabel("Команда запуска")
            if (agent.prefix != Prefix.Executable) {
                ru.aequicor.uikit.components.AuroraText(
                    if (agent.manualPath) "Использовать PATH" else "Указать путь",
                    Modifier.clickable(enabled = enabled, role = Role.Button) { dispatch(Action.AgentManualPath(!agent.manualPath)) },
                    style = io.github.aequicor.heartbeat.designsystem.theme.HbTypography.Label.copy(
                        color = workspaceInk.DesktopPrimaryAction,
                            fontSize = Form.LabelSize * HbTheme.textScale, fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ConnectionLayout.CommandDividerGap),
            ) {
                AgentPrefixChoice(agent.prefix, dispatch, enabled)
                Spacer(
                    Modifier.height(ConnectionLayout.CommandDividerHeight)
                        .width(WorkspaceLayout.Stroke)
                        .background(colors.border.control),
                )
                if (agent.prefix == Prefix.Executable) {
                    McpLineField(agent.executable, { dispatch(Action.AgentExecutable(it)) }, "Исполняемый файл",
                        "Абсолютный путь в среде агента", Modifier.weight(1f), enabled, showLabel = false, showUnderline = false)
                } else {
                    McpLineField(agent.target, { dispatch(Action.AgentTarget(it)) }, "Цель команды",
                        agent.prefix.targetLabel(), Modifier.weight(1f), enabled, showLabel = false, showUnderline = false)
                }
            }
            Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).align(Alignment.BottomStart)
                .background(colors.border.control))
        }
    }
    if (agent.prefix != Prefix.Executable && agent.manualPath) {
        McpLineField(agent.executable, { dispatch(Action.AgentExecutable(it)) }, "Путь к программе в среде агента",
            "Абсолютный путь", Modifier.fillMaxWidth(), enabled)
    }
    McpLineField(agent.arguments, { dispatch(Action.AgentArguments(it)) }, "Аргументы команды",
        "Один аргумент на строку", Modifier.fillMaxWidth(), enabled, singleLine = false)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space)) {
        McpFieldLabel("Переменные среды")
        Column(Modifier.fillMaxWidth().clip(HbShapes.Medium).border(WorkspaceLayout.Stroke, colors.border.subtle, HbShapes.Medium)) {
            Row(Modifier.fillMaxWidth().height(Form.RowHeight).background(colors.surface.subtle),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { McpText("Имя", color = colors.text.muted) }
                Spacer(Modifier.width(WorkspaceLayout.Stroke).height(Form.RowHeight).background(colors.border.subtle))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { McpText("Значение", color = colors.text.muted) }
            }
            agent.environment.forEachIndexed { index, item ->
                Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).background(colors.border.subtle))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    McpTableField(item.name, { dispatch(Action.VariableName(index, it)) }, "Имя переменной", "Имя переменной",
                        Modifier.weight(1f), enabled)
                    Spacer(Modifier.width(WorkspaceLayout.Stroke)
                        .height(Form.CellHeight).background(colors.border.subtle))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        McpTableField(item.value.orEmpty(), { dispatch(Action.VariableValue(index, it)) }, "Значение переменной",
                            if (item.value == null) "••••••••" else "Введите значение", Modifier.weight(1f), enabled)
                        HbIconButton("Удалить переменную", { dispatch(Action.DeleteVariable(index)) }, enabled = enabled) {
                            HbIcon(HbIconGlyph.McpVariableDelete, size = WorkspaceLayout.Glyph)
                        }
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).background(colors.border.subtle))
            Box(
                Modifier.fillMaxWidth().height(Form.RowHeight)
                    .clickable(enabled = enabled, role = Role.Button) { dispatch(Action.AddVariable) },
                contentAlignment = Alignment.Center,
            ) { McpText("＋  Добавить переменную", color = colors.text.muted) }
        }
    }
}

@Composable
private fun AgentPrefixChoice(prefix: Prefix, dispatch: (Action) -> Unit, enabled: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    HbMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        actions = listOf(Prefix.Npx, Prefix.NpxYes, Prefix.Uvx, Prefix.JavaJar, Prefix.DockerRun, Prefix.Executable).map { choice ->
            HbMenuAction(choice.label(), { expanded = false; dispatch(Action.AgentPrefix(choice)) })
        },
        presentation = HbMenuPresentation.AuroraSettings,
        popupWidth = ConnectionLayout.CommandChoiceWidth,
    ) { anchor ->
        Row(
            anchor.height(ConnectionLayout.TransportChoiceHeight)
                .clickable(enabled = enabled, role = Role.Button) { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
        ) {
            McpText(prefix.label())
            HbIcon(HbIconGlyph.ChevronDown, size = WorkspaceLayout.Glyph)
        }
    }
}

@Composable
private fun AgentEngines(agent: McpWizardState.Agent, dispatch: (Action) -> Unit, enabled: Boolean) {
    val workspaceInk = WorkspaceColors.current
    val colors = HbTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val names = agent.engines.associate { it.id to it.name }
    val popupOffset = with(LocalDensity.current) { ConnectionLayout.EngineMenuAnchorInset.roundToPx() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.SmallGap)) {
        McpFieldLabel("Доверенные движки")
        Box {
            Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) {
                dispatch(Action.RefreshEngines)
                expanded = !expanded
            }, verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.ControlGap)) {
                    if (agent.selectedEngines.isEmpty()) McpText("Выберите движки", color = colors.text.muted)
                    for (id in agent.selectedEngines) {
                        val name = names[id] ?: id
                        Row(Modifier.clip(CircleShape)
                            .background(workspaceInk.PromptReferenceChip).padding(start = WorkspaceLayout.ChromeInset),
                            verticalAlignment = Alignment.CenterVertically) {
                            McpText(name, color = workspaceInk.DesktopPrimaryAction)
                            HbIconButton("Убрать $name", { dispatch(Action.EngineSelected(id, false)) }, enabled = enabled) {
                                HbIcon(HbIconGlyph.McpEngineRemove, size = WorkspaceLayout.LargeGlyph)
                            }
                        }
                    }
                }
                HbIconButton("Выбрать доверенные движки", {
                    dispatch(Action.RefreshEngines)
                    expanded = !expanded
                }, enabled = enabled) { HbIcon(HbIconGlyph.ChevronDown) }
            }
            if (expanded && enabled) Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, popupOffset),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier.width(ConnectionLayout.EngineMenuWidth)
                        .heightIn(max = ConnectionLayout.EngineMenuMaxHeight)
                        .clip(HbShapes.Medium)
                        .background(colors.surface.raised)
                        .border(WorkspaceLayout.Stroke, colors.border.subtle, HbShapes.Medium)
                        .verticalScroll(rememberScrollState())
                        .padding(WorkspaceLayout.Space),
                ) {
                    if (agent.engines.isEmpty()) McpText("Нет доступных ACP-движков")
                    for (engine in agent.engines) {
                        HbCheckbox(engine.name, engine.id in agent.selectedEngines,
                            { dispatch(Action.EngineSelected(engine.id, it)) }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).background(colors.border.control))
    }
}

@Composable
internal fun McpAgentApprovalDialog(
    approval: McpDelegatedLaunchApproval,
    engines: List<McpDelegatedConnections.Engine>,
    dispatch: (Action) -> Unit,
) = key(approval) {
    val details = approval.details
    val names = engines.associate { it.id to it.name }
    val cancelFocus = remember { FocusRequester() }
    val colors = HbTheme.colors
    Dialog(onDismissRequest = { dispatch(Action.DeclineAgent) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Form.current.Scrim.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.padding(horizontal = WorkspaceLayout.Space).widthIn(max = Form.ApprovalWidth).fillMaxWidth()
                    .clip(HbShapes.Large).background(HbTheme.colors.surface.raised)
                    .border(WorkspaceLayout.Stroke, HbTheme.colors.border.subtle, HbShapes.Large)
                    .padding(start = ConnectionLayout.WizardInset, end = ConnectionLayout.WizardInset,
                        top = Form.ApprovalTop, bottom = Form.ApprovalBottom),
                verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ru.aequicor.uikit.components.AuroraText(
                        "Разрешить запуск через движки?", Modifier.weight(1f),
                        style = io.github.aequicor.heartbeat.designsystem.theme.HbTypography.Title.copy(
                            fontSize = Form.ApprovalTitle * HbTheme.textScale, fontWeight = FontWeight.SemiBold,
                        ),
                        color = { colors.text.primary },
                    )
                    HbIconButton("Закрыть", { dispatch(Action.DeclineAgent) }) {
                        HbIcon(HbIconGlyph.Close, size = WorkspaceLayout.SmallGlyph)
                    }
                }
                LaunchedEffect(cancelFocus) { cancelFocus.requestFocus() }
                McpText("Выбранный движок получает команду в своей ACP-сессии и выполняет её со своими разрешениями.",
                    color = HbTheme.colors.text.muted)
                ApprovalDetail("Движки", details.engineIds.joinToString { names[it] ?: it })
                val command = details.executable.ifEmpty { when (details.prefix) {
                    Prefix.Executable -> details.executable
                    Prefix.Npx, Prefix.NpxYes -> "npx"
                    Prefix.Uvx -> "uvx"
                    Prefix.JavaJar -> "java"
                    Prefix.DockerRun -> "docker"
                } }
                ApprovalDetail("Запуск", (listOf(command) + details.argv).joinToString(" ", transform = ::quoteArgument))
                if (details.environmentNames.isNotEmpty()) ApprovalDetail("Переменные", details.environmentNames.joinToString())
                Row(Modifier.fillMaxWidth().padding(top = WorkspaceLayout.ContentInset),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(Form.CancelWidth).height(Form.ActionHeight).focusRequester(cancelFocus)
                        .clickable(role = Role.Button) { dispatch(Action.DeclineAgent) }, contentAlignment = Alignment.Center) {
                        McpText("Отмена", color = WorkspaceColors.current.DesktopPrimaryAction)
                    }
                    Box(Modifier.width(Form.ApproveWidth).height(Form.ActionHeight)
                        .clip(HbShapes.Small).background(WorkspaceColors.current.DesktopPrimaryAction)
                        .clickable(role = Role.Button) { dispatch(Action.ApproveAgent(approval)) }, contentAlignment = Alignment.Center) {
                        McpText("Разрешить", color = WorkspaceColors.current.DesktopOnPrimaryAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalDetail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space)) {
        Box(Modifier.width(Form.LabelWidth)) { McpFieldLabel(label) }
        McpText(value, Modifier.weight(1f))
    }
}

private fun quoteArgument(value: String): String = buildString {
    append('"')
    for (character in value) when (character) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        else -> if (character.isISOControl()) append("\\u" + character.code.toString(16).padStart(4, '0')) else append(character)
    }
    append('"')
}

private fun Prefix.label(): String = when (this) {
    Prefix.Npx -> "npx"
    Prefix.NpxYes -> "npx -y"
    Prefix.Uvx -> "uvx"
    Prefix.JavaJar -> "java -jar"
    Prefix.DockerRun -> "docker run -i"
    Prefix.Executable -> "Исполняемый файл"
}

private fun Prefix.targetLabel(): String = when (this) {
    Prefix.DockerRun -> "Имя образа"
    Prefix.JavaJar -> "Путь к JAR"
    Prefix.Executable, Prefix.Npx, Prefix.NpxYes, Prefix.Uvx -> "Имя пакета"
}
