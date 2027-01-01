package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFieldSelect
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.components.HbSwitch
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraAgentSettingsMenu(
    state: AgentSettings?,
    busy: Boolean,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    if (state == null) return
    val options = state.settings.filter {
        it.placement == AgentSettings.Placement.Menu && it.owner != AgentSettings.Owner.Fixed
    }
    if (options.isEmpty()) return
    var expanded by remember(state.target) { mutableStateOf(false) }
    val height = if (touch) Layout.TouchTarget else Layout.HeaderButton
    val radius = if (touch) Layout.MessageRadius else Layout.FloatingHeaderRadius
    val surface = if (touch) Modifier.auroraHeaderSurface(radius)
    else Modifier.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)
    Box {
        val label = "Настройки агента"
        AuroraOverflowTooltip(label, enabled = !touch && !expanded) { onTextLayout ->
            AuroraHeaderButton(
                label, { expanded = !expanded }, surface, height = height, radius = radius,
                contentPadding = PaddingValues(horizontal = Layout.ContentInset),
            ) {
                AuroraHeaderText(label, onTextLayout = onTextLayout)
                HbIcon(HbIconGlyph.ChevronDown, tint = workspaceInk.Muted, size = Layout.SmallGlyph)
            }
        }
        if (expanded) {
            Popup(
                popupPositionProvider = AgentSettingsMenuPosition,
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                val shape = workspaceShapes.rounded(Layout.FloatingHeaderRadius)
                val background = auroraBlurredMenuBackground()?.invoke(shape)
                    ?: Modifier.auroraHeaderSurface(Layout.FloatingHeaderRadius)
                Column(
                    Modifier.widthIn(min = Layout.ParameterMaxWidth, max = Layout.EngineMenuWidth)
                        .heightIn(max = Layout.EngineMenuMaxHeight).then(background)
                        .verticalScroll(rememberScrollState()).padding(Layout.ContentInset),
                    verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
                ) {
                    for (option in options) key(option.key) {
                        AgentSettingRow(option, state, busy, onAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentSettingRow(
    option: AgentSettings.Setting,
    state: AgentSettings,
    busy: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceInk = Colors.current
    val enabled = !busy && state.pending == null && option.owner == AgentSettings.Owner.InChat
    val select = { value: Value -> onAction(AiStudioAction.SetAgentSetting(state.target, option.key, value)) }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        when (val value = option.current) {
            is Value.Toggle -> HbSwitch(option.name, value.enabled, { select(Value.Toggle(it)) }, enabled = enabled)
            is Value.ChoiceId -> {
                AuroraHeaderText(option.name)
                if (enabled) HbAuroraFieldSelect(
                    option.choices, option.choices.firstOrNull { it.id == value.id }, { select(Value.ChoiceId(it.id)) },
                    option.name, Modifier.fillMaxWidth(), placeholder = value.id,
                    optionLabel = { choice -> choice.groupName?.let { "$it · ${choice.name}" } ?: choice.name },
                ) else AuroraHeaderText(
                    option.choices.firstOrNull { it.id == value.id }?.name ?: value.id,
                    color = workspaceInk.Muted,
                )
            }
        }
        option.description?.let { HbText(text = it, style = HbTypography.Caption) }
        if (state.pending?.key == option.key) HbProgress(Modifier.size(Layout.Glyph), label = "Применение настройки")
        state.editError?.takeIf { it.key == option.key }?.let {
            HbText(text = it.message, style = HbTypography.Caption.copy(color = workspaceInk.Error))
        }
    }
}

@Composable
internal fun AuroraAgentSettingsWarnings(
    state: AgentSettings?,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = Colors.current
    if (state == null) return
    val detached = state.editError?.takeUnless { error ->
        state.settings.any {
            it.key == error.key && it.placement == AgentSettings.Placement.Menu &&
                it.owner != AgentSettings.Owner.Fixed
        }
    }
    if (state.warnings.isEmpty() && detached == null) return
    Column(
        modifier.fillMaxWidth().auroraHeaderSurface(Layout.SmallRadius).padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        for (warning in state.warnings) {
            val title = warning.name?.let { "$it. ${warning.reason}" } ?: warning.reason
            val expected = warning.expected?.let { "Задано: $it" }
            val actual = warning.actual?.let { "В сессии: $it" }
            HbText(
                text = listOfNotNull(title, expected, actual).joinToString(" · "),
                style = HbTypography.Caption.copy(color = workspaceInk.Warning),
            )
        }
        if (detached != null) {
            HbText(
                text = "${detached.name}. ${detached.message}",
                style = HbTypography.Caption.copy(color = workspaceInk.Error),
            )
        }
        if (state.warnings.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AuroraHeaderButton(
                    "Настройки движка",
                    { onAction(AiStudioAction.OpenEngineAcpSettings(state.engineId)) },
                ) {
                    AuroraHeaderText("Настройки движка", color = workspaceInk.Primary)
                }
            }
        }
    }
}

private object AgentSettingsMenuPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val start = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
        else anchorBounds.right - popupContentSize.width
        val top = if (anchorBounds.bottom <= maxY) anchorBounds.bottom
        else anchorBounds.top - popupContentSize.height
        return IntOffset(start.coerceIn(0, maxX), top.coerceIn(0, maxY))
    }
}
