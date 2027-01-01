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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuEntry
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.SessionBootstrapState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Subagent
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.new_session
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.projects_sessions
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.session_in_project
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraHeader(
    state: AiStudioScreenState,
    touch: Boolean,
    showNavigation: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    captionClearance: Dp = Dp.Hairline,
    captionOnLeft: Boolean = false,
    edgeInset: Dp = Dp.Hairline,
    onDesktopTitleReady: (FocusRequester) -> Unit = {},
) {
    val chat = state.chat ?: return
    if (touch) {
        AuroraTouchHeader(state, chat, showNavigation, onAction, modifier)
    } else {
        AuroraDesktopHeader(
            state, chat, showNavigation, onAction, captionClearance, captionOnLeft, edgeInset,
            onDesktopTitleReady, modifier,
        )
    }
}

@Composable
private fun AuroraTouchHeader(
    state: AiStudioScreenState,
    chat: Chat,
    showNavigation: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.widthIn(max = AuroraLayout.Header).fillMaxWidth()
            .padding(vertical = AuroraLayout.Space),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderRowGap),
    ) {
        val inset = Modifier.padding(horizontal = AuroraLayout.ContentInset)
        val settings = state.agentSettingsFor(chat.id)
        AuroraTouchChatTitle(chat, state.sessionBootstrap, showNavigation, state.visibleSubagents, onAction, inset)
        if (state.sessionBootstrap != null || chat.configuration != null) {
            BoxWithConstraints(inset.fillMaxWidth()) {
                val available = (maxWidth - AuroraLayout.Space * 2).coerceAtLeast(AuroraLayout.TouchTarget)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
                    verticalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
                ) {
                    AuroraChatEngineParameters(
                        state.sessionBootstrap?.picker ?: state.chatEnginePicker, chat.configuration, true, onAction,
                        agentSettings = settings, settingsBusy = state.agentControlsBusy(chat.id),
                        viewportWidth = available,
                    )
                    AuroraSecurityMode(state, chat, onAction, touch = true)
                    AuroraAgentSettingsMenu(settings, state.agentControlsBusy(chat.id), touch = true, onAction)
                    AuroraTouchMetrics(chat)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AuroraTouchParameters(chat, onAction, Modifier.weight(1f))
                AuroraTouchMetrics(chat, Modifier.padding(end = AuroraLayout.ContentInset))
            }
        }
        AuroraAgentSettingsWarnings(settings, onAction, inset)
        AuroraHeaderStorageError(state.navigationErrorText(), inset)
    }
}

@Composable
private fun AuroraTouchChatTitle(
    chat: Chat,
    bootstrap: SessionBootstrapState?,
    showNavigation: Boolean,
    agents: List<Subagent>,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showNavigation) {
            AuroraTouchHeaderIcon(
                stringResource(Res.string.projects_sessions),
                { onAction(AiStudioAction.ExpandChats) },
            ) {
                AiStudioIcon(AiStudioGlyph.Menu, Modifier.size(AuroraLayout.Glyph), workspaceInk.Muted)
            }
        }
        val actions = listOf(
            HbMenuAction(
                stringResource(Res.string.new_session), { onAction(AiStudioAction.CreateSessionWithoutProject) },
            ),
            HbMenuAction("Файлы диалога", { onAction(AiStudioAction.ToggleFiles(true)) }),
        )
        val radius = AuroraLayout.MessageRadius
        val title = chat.displayTitle()
        val project = chat.displayProject()
        BoxWithConstraints(Modifier.weight(1f).auroraHeaderSurface(radius, outline = false)) {
            val compact = maxWidth < AuroraLayout.ProjectPickerWidth * HbTheme.textScale
            val inset = if (compact) AuroraLayout.SmallGap else AuroraLayout.Space
            val projectModifier = Modifier.widthIn(max = maxWidth * 0.52f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AuroraHeaderMenu(actions, Modifier.weight(1f), touch = true) { trigger, open, _ ->
                    AuroraHeaderButton(
                        stringResource(Res.string.session_in_project, title, bootstrap?.projectTitle ?: project),
                        open, trigger.fillMaxWidth(), height = AuroraLayout.TouchTarget, radius = radius,
                        contentPadding = PaddingValues(horizontal = inset),
                        verticalInset = if (compact) AuroraLayout.SmallGap else AuroraLayout.HeaderControlVerticalInset,
                    ) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AuroraHeaderText(
                                title,
                                style = if (compact) HbTypography.Label else HbTypography.PaneTitle,
                                maxLines = if (compact) 2 else 1,
                            )
                        }
                    }
                }
                Box(
                    Modifier.width(AuroraLayout.FrameStroke).height(AuroraLayout.Glyph)
                        .background(workspaceInk.NavigationSearchOutline),
                )
                if (bootstrap == null) {
                    AuroraStaticProject(project, projectModifier.padding(horizontal = inset), compact = compact)
                } else {
                    AuroraProjectSelector(bootstrap, touch = true, onAction, projectModifier, compact = compact)
                }
            }
        }
        if (agents.isNotEmpty()) AuroraTouchSubagents(agents, onAction)
    }
}

@Composable
private fun AuroraTouchSubagents(agents: List<Subagent>, onAction: (AiStudioAction) -> Unit) {
    val workspaceInk = AuroraColors.current
    val actions = agents.map { HbMenuAction(it.title, { onAction(it.open) }) }
    AuroraHeaderMenu(actions, alignEnd = true, touch = true) { trigger, open, _ ->
        AuroraTouchHeaderIcon("Субагенты · ${agents.size}", open, trigger) {
            HbIcon(HbIconGlyph.Branch, tint = workspaceInk.Muted, size = AuroraLayout.Glyph)
        }
    }
}

@Composable
private fun AuroraTouchHeaderIcon(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val radius = AuroraLayout.TouchTarget / 2
    AuroraHeaderButton(
        label, onClick,
        modifier.size(AuroraLayout.TouchTarget).auroraHeaderSurface(radius, outline = false),
        height = AuroraLayout.TouchTarget, radius = radius,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun AuroraTouchParameters(
    chat: Chat,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.HeaderClusterGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.auroraHeaderSurface(AuroraLayout.MessageRadius, outline = false),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuroraTouchParameter(
                AuroraDemoParameters.Engine, "Демонстрационный движок",
                AuroraDemoParameters.engineOptions(chat.scenario, onAction),
            )
            AuroraTouchParameter(AuroraDemoParameters.Model, "Демонстрационная модель", listOf(
                HbMenuAction(AuroraDemoParameters.Model, {}, selected = true),
            ))
            AuroraTouchParameter(
                AuroraDemoParameters.effortLabel(chat.effort), "Уровень рассуждения",
                AuroraDemoParameters.effortOptions(chat.effort, onAction),
            )
        }
        AuroraAccessMenu(chat.access, onAction, touch = true)
    }
}

@Composable
private fun AuroraTouchParameter(value: String, label: String, actions: List<HbMenuEntry>) {
    val workspaceInk = AuroraColors.current
    AuroraHeaderMenu(actions, touch = true) { trigger, open, _ ->
        AuroraHeaderButton(
            "$label, $value", open, trigger, height = AuroraLayout.TouchTarget,
            radius = AuroraLayout.MessageRadius, contentPadding = PaddingValues(horizontal = AuroraLayout.Space),
        ) {
            AuroraHeaderText(value, Modifier.widthIn(max = AuroraLayout.ParameterMaxWidth))
            HbIcon(
                HbIconGlyph.ChevronDown, Modifier.padding(start = AuroraLayout.SmallGap),
                tint = workspaceInk.Muted, size = AuroraLayout.SmallGlyph,
            )
        }
    }
}

@Composable
internal fun AuroraHeaderStorageError(problem: String?, modifier: Modifier = Modifier) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    if (problem != null) {
        AuroraText(
            problem, modifier.background(workspaceInk.Pearl, workspaceShapes.rounded(AuroraLayout.SmallRadius))
                .padding(AuroraLayout.Space),
            color = workspaceInk.Error, small = true,
        )
    }
}
