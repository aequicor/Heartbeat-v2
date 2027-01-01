package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuEntry
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowClientArea
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Access
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.SessionBootstrapState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Subagent
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.new_session
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.projects_sessions
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_menu_in_project
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.workspace.WorkspaceChrome as Chrome
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

@Composable
internal fun AuroraDesktopHeader(
    state: AiStudioScreenState,
    chat: Chat,
    showNavigation: Boolean,
    onAction: (AiStudioAction) -> Unit,
    captionClearance: Dp,
    captionOnLeft: Boolean,
    edgeInset: Dp,
    onTitleReady: (FocusRequester) -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleFocus = remember { FocusRequester() }
    var subagentsFocused by remember { mutableStateOf(false) }
    val subagents = state.visibleSubagents
    val settings = state.agentSettingsFor(chat.id)
    val hasSubagents = subagents.isNotEmpty()
    val restoreTitleFocus = !hasSubagents && subagentsFocused
    SideEffect(hasSubagents) {
        if (restoreTitleFocus) titleFocus.requestFocus()
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val contentWidth = (maxWidth - edgeInset * 2).coerceAtLeast(Dp.Hairline)
        val compact = contentWidth < AuroraLayout.HeaderMetricsCompactAt
        val inset = Modifier.padding(horizontal = edgeInset)
        val projectWidth = minOf(maxWidth / 3, AuroraLayout.NavigationWidth)
        val mcpServers = if (state.sessionBootstrap == null) state.mcpServers else state.bootstrapMcpServers
        val hasMetrics = chat.contextPercent != null || chat.quota != null
        val settingsBusy = state.agentControlsBusy(chat.id)
        Column(
            Modifier.fillMaxWidth().padding(top = AuroraLayout.HeaderTop),
            verticalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderRowGap),
        ) {
            Row(
                Modifier.fillMaxWidth().then(inset).absolutePadding(
                    left = if (captionOnLeft) captionClearance else Dp.Hairline,
                    right = if (captionOnLeft) Dp.Hairline else captionClearance,
                ),
                horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(AuroraLayout.ControlGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showNavigation) AuroraHeaderNavigation { onAction(AiStudioAction.ExpandChats) }
                    AuroraDesktopProject(
                        state.sessionBootstrap, chat, onAction, Modifier.widthIn(max = projectWidth),
                    )
                    AuroraTitleMenu(
                        chat, state.filesVisible, onAction, titleFocus,
                        onReady = { onTitleReady(titleFocus) }, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasSubagents) {
                        AuroraSubagents(
                            subagents, onAction, onFocusChange = { subagentsFocused = it }, compact = compact,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!compact) HeaderAccessControl(state, chat, onAction)
                }
            }
            val bootstrap = state.sessionBootstrap
            if (bootstrap != null) {
                // The agent controls keep their slot while the draft resolves its engine labels
                // and learns which parameters the provider exposes.
                val engineWidth = minOf(BootstrapEngineParametersWidth, contentWidth * 0.6f)
                Row(
                    Modifier.fillMaxWidth().then(inset),
                    horizontalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderClusterGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AuroraChatEngineParameters(
                        bootstrap.picker, chat.configuration, false, onAction, Modifier.width(engineWidth),
                        agentSettings = settings, settingsBusy = settingsBusy, viewportWidth = engineWidth,
                    )
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderClusterGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AuroraAgentSettingsMenu(settings, settingsBusy, touch = false, onAction)
                        if (compact) HeaderAccessControl(state, chat, onAction)
                        if (mcpServers.isNotEmpty()) AuroraMcpBadge(mcpServers)
                    }
                }
            } else {
                FlowRow(
                    Modifier.fillMaxWidth().then(inset),
                    horizontalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderClusterGap),
                    verticalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
                ) {
                    if (chat.configuration != null) {
                        AuroraChatEngineParameters(
                            state.chatEnginePicker, chat.configuration, false, onAction,
                            agentSettings = settings, settingsBusy = settingsBusy, viewportWidth = contentWidth,
                        )
                    } else AuroraExecutionParameters(chat, onAction)
                    if (compact) HeaderAccessControl(state, chat, onAction)
                    AuroraAgentSettingsMenu(settings, settingsBusy, touch = false, onAction)
                    if (hasMetrics || mcpServers.isNotEmpty()) {
                        Spacer(Modifier.weight(1f))
                        if (mcpServers.isNotEmpty()) AuroraMcpBadge(mcpServers)
                        if (hasMetrics) AuroraHeaderMetrics(chat, compact)
                    }
                }
            }
            AuroraAgentSettingsWarnings(settings, onAction, inset)
            AuroraHeaderStorageError(state.navigationErrorText(), inset)
        }
    }
}

private val BootstrapEngineParametersWidth = Chrome.EngineParametersWidth

@Composable
private fun AuroraMcpBadge(servers: List<AiStudioScreenState.McpServer>) {
    val workspaceInk = AuroraColors.current
    val label = "MCP · ${servers.size}"
    val status = servers.combinedStatus()
    val actions = servers.map { server ->
        HbMenuAction("${server.name} · ${server.status.label()}", {})
    }
    HbWindowClientArea { clientArea ->
        AuroraHeaderMenu(actions, clientArea, tooltipLabel = label) { trigger, open, onTextLayout ->
            AuroraHeaderButton(
                "$label, ${status.description()}", open,
                trigger.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface),
                radius = AuroraLayout.FloatingHeaderRadius,
                contentPadding = PaddingValues(horizontal = AuroraLayout.ChromeInset),
            ) {
                AuroraHeaderText(label, onTextLayout = onTextLayout)
                Spacer(Modifier.width(AuroraLayout.ControlGap))
                Box(
                    Modifier.size(McpStatusDotSize)
                        .background(status.dotColor(AuroraColors.current), CircleShape),
                )
            }
        }
    }
}

private fun List<AiStudioScreenState.McpServer>.combinedStatus(): AiStudioScreenState.McpServer.Status = when {
    isEmpty() -> AiStudioScreenState.McpServer.Status.Unknown
    all { it.status == AiStudioScreenState.McpServer.Status.Connected } -> AiStudioScreenState.McpServer.Status.Connected
    any { it.status == AiStudioScreenState.McpServer.Status.Disconnected } -> AiStudioScreenState.McpServer.Status.Disconnected
    else -> AiStudioScreenState.McpServer.Status.Unknown
}

private fun AiStudioScreenState.McpServer.Status.label(): String = when (this) {
    AiStudioScreenState.McpServer.Status.Unknown -> "статус неизвестен"
    AiStudioScreenState.McpServer.Status.Connected -> "подключён"
    AiStudioScreenState.McpServer.Status.Disconnected -> "не подключён"
}

private fun AiStudioScreenState.McpServer.Status.description(): String = when (this) {
    AiStudioScreenState.McpServer.Status.Unknown -> "состояние подключений неизвестно"
    AiStudioScreenState.McpServer.Status.Connected -> "подключены"
    AiStudioScreenState.McpServer.Status.Disconnected -> "есть неподключённые подключения"
}

private fun AiStudioScreenState.McpServer.Status.dotColor(
    colors: WorkspaceColorsRoles,
): Color = when (this) {
    AiStudioScreenState.McpServer.Status.Unknown -> colors.Muted
    AiStudioScreenState.McpServer.Status.Connected -> colors.Green
    AiStudioScreenState.McpServer.Status.Disconnected -> colors.Error
}

private val McpStatusDotSize = Chrome.McpStatusDot

@Composable
private fun HeaderAccessControl(state: AiStudioScreenState, chat: Chat, onAction: (AiStudioAction) -> Unit) {
    if (state.sessionBootstrap != null || chat.configuration != null) {
        AuroraSecurityMode(state, chat, onAction, touch = false)
    } else {
        AuroraAccessMenu(chat.access, onAction)
    }
}

@Composable
private fun AuroraDesktopProject(
    bootstrap: SessionBootstrapState?,
    chat: Chat,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    if (bootstrap == null) {
        val title = chat.displayProject()
        AuroraOverflowTooltip(title, modifier) { onTextLayout ->
            Box(
                Modifier.height(AuroraLayout.DesktopTarget)
                    .auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)
                    .padding(horizontal = AuroraLayout.Space),
                contentAlignment = Alignment.CenterStart,
            ) { AuroraStaticProject(title, onTextLayout = onTextLayout) }
        }
    } else {
        HbWindowClientArea { clientArea ->
            AuroraProjectSelector(bootstrap, touch = false, onAction, modifier.then(clientArea))
        }
    }
}

@Composable
private fun AuroraHeaderNavigation(onOpen: () -> Unit) {
    val workspaceInk = AuroraColors.current
    HbWindowClientArea { clientArea ->
        AuroraHeaderButton(
            stringResource(Res.string.projects_sessions),
            onOpen,
            clientArea.auroraHeaderSurface(AuroraLayout.MessageRadius),
            radius = AuroraLayout.MessageRadius, contentPadding = PaddingValues(horizontal = AuroraLayout.Space),
        ) {
            AiStudioIcon(AiStudioGlyph.Panel, Modifier.size(AuroraLayout.Glyph), workspaceInk.Muted)
        }
    }
}

@Composable
private fun AuroraTitleMenu(
    chat: Chat,
    filesVisible: Boolean,
    onAction: (AiStudioAction) -> Unit,
    titleFocus: FocusRequester,
    onReady: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    SideEffect(titleFocus) { onReady() }
    val title = chat.displayTitle()
    val actions = listOf(
        HbMenuAction(
            stringResource(Res.string.new_session),
            { onAction(AiStudioAction.CreateSessionWithoutProject) },
            glyph = HbIconGlyph.Edit,
        ),
        HbMenuAction(
            if (filesVisible) "Скрыть файлы диалога" else "Файлы диалога",
            { onAction(AiStudioAction.ToggleFiles(!filesVisible)) }, glyph = HbIconGlyph.FolderOpen,
        ),
    )
    var expanded by remember { mutableStateOf(false) }
    var truncated by remember(title) { mutableStateOf(false) }
    Box(modifier.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)) {
        HbWindowClientArea { clientArea ->
            HbMenu(
                expanded, onDismissRequest = { expanded = false }, actions = actions,
                presentation = HbMenuPresentation.AuroraMessage,
                popupBackground = auroraBlurredMenuBackground(),
            ) { trigger ->
                HbTooltip(title, enabled = truncated && !expanded) {
                    AuroraHeaderButton(
                        stringResource(Res.string.session_menu_in_project, title, chat.displayProject()),
                        { expanded = true },
                        trigger.focusRequester(titleFocus).then(clientArea),
                        contentPadding = PaddingValues(horizontal = AuroraLayout.ContentInset),
                    ) {
                        AuroraFadingText(
                            title,
                            HbTypography.Label.copy(color = workspaceInk.MessageInk, fontWeight = FontWeight.Medium),
                            AuroraLayout.NavigationTitleFade, Modifier.weight(1f, fill = false),
                            onOverflowChange = { truncated = it },
                        )
                        Spacer(Modifier.width(AuroraLayout.Space))
                        HbIcon(
                            HbIconGlyph.ChevronDown, tint = workspaceInk.MessageMuted, size = AuroraLayout.ContentInset,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraSubagents(
    agents: List<Subagent>,
    onAction: (AiStudioAction) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    compact: Boolean,
) {
    val workspaceInk = AuroraColors.current
    val running = agents.count { it.running }
    val label = if (running > 0) "Субагенты · $running в работе" else "Субагенты · ${agents.size}"
    val actions = agents.map { agent ->
        HbMenuAction(if (agent.running) "${agent.title} · в работе" else agent.title, { onAction(agent.open) })
    }
    HbWindowClientArea { clientArea ->
        AuroraHeaderMenu(
            actions, clientArea, alignEnd = true, tooltipLabel = label.takeUnless { compact },
        ) { trigger, open, onTextLayout ->
            AuroraHeaderButton(
                label, open,
                trigger.onFocusChanged { onFocusChange(it.isFocused) }
                    .auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface),
                radius = AuroraLayout.FloatingHeaderRadius,
                contentPadding = PaddingValues(horizontal = AuroraLayout.Space),
            ) {
                HbIcon(HbIconGlyph.Branch, tint = workspaceInk.MessageMuted, size = AuroraLayout.Glyph)
                if (!compact) {
                    Spacer(Modifier.width(AuroraLayout.ControlGap))
                    AuroraHeaderText(
                        label,
                        style = HbTypography.Label.copy(fontWeight = FontWeight.Medium),
                        onTextLayout = onTextLayout,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuroraExecutionParameters(
    chat: Chat,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceInk = AuroraColors.current
    FlowRow(
        Modifier.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)
            .padding(horizontal = AuroraLayout.Space),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.ExecutionParametersGap),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.ControlGap),
    ) {
        AuroraExecutionParameter(
            AuroraDemoParameters.Engine, "Демонстрационный движок",
            AuroraDemoParameters.engineOptions(chat.scenario, onAction),
        )
        AuroraExecutionParameter(AuroraDemoParameters.Model, "Демонстрационная модель", listOf(
            HbMenuAction(AuroraDemoParameters.Model, {}, selected = true),
        ))
        AuroraExecutionParameter(
            AuroraDemoParameters.effortLabel(chat.effort), "Уровень рассуждения",
            AuroraDemoParameters.effortOptions(chat.effort, onAction),
            displayValue = chat.effort,
        )
    }
}

@Composable
private fun AuroraExecutionParameter(
    value: String,
    label: String,
    actions: List<HbMenuEntry>,
    displayValue: String = value,
) {
    val workspaceInk = AuroraColors.current
    AuroraHeaderMenu(actions, tooltipLabel = displayValue) { trigger, open, onTextLayout ->
        AuroraHeaderButton("$label, $value", open, trigger) {
            AuroraExecutionParameterValue(displayValue, Modifier.weight(1f, fill = false), onTextLayout = onTextLayout)
            Spacer(Modifier.width(AuroraLayout.ControlGap))
            HbIcon(HbIconGlyph.ChevronDown, tint = workspaceInk.MessageMuted, size = AuroraLayout.SmallGlyph)
        }
    }
}

@Composable
private fun AuroraExecutionParameterValue(
    value: String,
    modifier: Modifier = Modifier,
    color: Color = AuroraColors.current.MessageInk,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    AuroraHeaderText(value, modifier, color = color, onTextLayout = onTextLayout)
}

@Composable
internal fun AuroraAccessMenu(access: Access, onAction: (AiStudioAction) -> Unit, touch: Boolean = false) {
    val workspaceInk = AuroraColors.current
    val elevated = access == Access.Full || access == Access.Auto
    val color = when {
        elevated -> workspaceInk.Warning
        touch -> workspaceInk.Ink
        else -> workspaceInk.MessageInk
    }
    val shield = if (elevated) HbIconGlyph.ShieldAlert else HbIconGlyph.Shield
    val actions = Access.entries.map { mode ->
        HbMenuAction(mode.label, { onAction(AiStudioAction.SetAccess(mode)) }, selected = access == mode)
    }
    AuroraHeaderMenu(actions, touch = touch, tooltipLabel = access.label) { trigger, open, onTextLayout ->
        val radius = if (touch) AuroraLayout.MessageRadius else AuroraLayout.FloatingHeaderRadius
        val height = if (touch) AuroraLayout.TouchTarget else AuroraLayout.HeaderButton
        val surface = if (touch) {
            trigger.auroraHeaderSurface(radius)
        } else {
            trigger.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)
        }
        AuroraHeaderButton(
            "Режим доступа, ${access.label}", open, surface,
            height = height, radius = radius, contentPadding = PaddingValues(horizontal = AuroraLayout.ContentInset),
        ) {
            HbIcon(shield, tint = color, size = AuroraLayout.Glyph)
            Spacer(Modifier.width(AuroraLayout.Space))
            if (touch) {
                AuroraHeaderText(access.label, Modifier.widthIn(max = AuroraLayout.ParameterMaxWidth), color)
            } else {
                AuroraExecutionParameterValue(access.label, Modifier.weight(1f, fill = false), color, onTextLayout)
            }
            Spacer(Modifier.width(AuroraLayout.Space))
            HbIcon(
                HbIconGlyph.ChevronDown, tint = if (touch) color else workspaceInk.MessageMuted,
                size = AuroraLayout.SmallGlyph,
            )
        }
    }
}
