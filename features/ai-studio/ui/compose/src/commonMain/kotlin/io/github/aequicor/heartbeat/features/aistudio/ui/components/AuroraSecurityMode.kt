package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbDialog
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun AuroraSecurityMode(
    state: AiStudioScreenState,
    chat: AiStudioScreenState.Chat,
    onAction: (AiStudioAction) -> Unit,
    touch: Boolean,
) {
    val workspaceInk = Colors.current
    val bootstrap = state.sessionBootstrap?.takeIf { it.id == chat.id }?.picker
    val snapshot = state.agentSettingsFor(chat.id)
    val actual = snapshot?.settings?.firstOrNull { it.placement == AgentSettings.Placement.Mode }
    if (actual?.owner == AgentSettings.Owner.Fixed) return
    val readonly = actual?.owner == AgentSettings.Owner.Unknown
    val previous = bootstrap?.securityMode ?: chat.securityMode
    val securityMode = if (actual == null) {
        if (snapshot != null && previous?.requiresUserChoice != true) return
        previous ?: return
    } else {
        AiStudioScreenState.SecurityMode(
            actual.choices.map {
                AiStudioScreenState.SecurityMode.Option(it.id, it.name, it.description, it.groupName ?: it.group)
            },
            (actual.current as? Value.ChoiceId)?.id,
            !readonly && (previous?.requiresUserChoice == true || !actual.currentConfirmed || !actual.accepts(actual.current)),
        )
    }
    val busy = (bootstrap?.step == null && bootstrap?.securityModeBusy == true) ||
        chat.id in state.applyingSecurityModeFor
    val error = bootstrap?.securityModeError ?: state.securityModeErrors[chat.id]
    val idle = bootstrap != null || state.activity == AiStudioScreenState.Activity.Idle
    var submittedFromDialog by remember(chat.id) { mutableStateOf(false) }
    val required = !readonly && (securityMode.requiresUserChoice || error != null || submittedFromDialog && busy)
    LaunchedEffect(required) { if (!required) submittedFromDialog = false }
    var history by remember(chat.id, required) { mutableStateOf(false) }
    val choose: (String?) -> Unit = {
        submittedFromDialog = required
        onAction(AiStudioAction.SelectSecurityMode(chat.id, it, snapshot?.target, actual?.key))
    }
    val label = securityMode.options.firstOrNull { it.value == securityMode.selected }?.label ?: "Выбрать режим"
    val target = if (touch) Layout.TouchTarget else Layout.HeaderButton
    val radius = if (touch) Layout.MessageRadius else Layout.FloatingHeaderRadius
    val actions = buildList {
        var group: String? = null
        for (option in securityMode.options) {
            if (option.group != group) {
                group = option.group
                option.group?.let { add(HbMenuAction(it, {}, enabled = false)) }
            }
            add(HbMenuAction(option.label, { choose(option.value) },
                enabled = idle && !state.agentControlsBusy(chat.id) && !readonly, selected = option.value == securityMode.selected))
        }
    }
    val modeTitle = "Режим агента · $label"
    AuroraHeaderMenu(actions, touch = touch, tooltipLabel = modeTitle) { trigger, open, onTextLayout ->
        val surface = if (touch) trigger.auroraHeaderSurface(radius)
        else trigger.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface)
        AuroraHeaderButton(
            "Режим агента", { if (required) history = false else open() }, surface,
            height = target, radius = radius, enabled = idle && !state.agentControlsBusy(chat.id) && !readonly,
            contentPadding = PaddingValues(horizontal = Layout.ContentInset),
        ) {
            if (busy) HbProgress(Modifier.size(Layout.Glyph), label = "Применение режима")
            else HbIcon(HbIconGlyph.Shield, tint = workspaceInk.Ink, size = Layout.Glyph)
            Spacer(Modifier.width(Layout.Space))
            AuroraHeaderText(modeTitle, Modifier.widthIn(max = Layout.ParameterMaxWidth * 2), onTextLayout = onTextLayout)
            HbIcon(HbIconGlyph.ChevronDown, tint = workspaceInk.Muted, size = Layout.SmallGlyph)
        }
    }
    if (required && idle && !history && bootstrap?.step == null && !state.isChangingAgentSetting(chat.id)) {
        HbDialog(
            title = "Выберите режим агента",
            onDismissRequest = {},
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
            actions = {
                AuroraHeaderButton("К истории", { history = true }) { AuroraHeaderText("К истории") }
            },
        ) {
            if (error != null) AuroraHeaderText(error, color = workspaceInk.Error)
            if (securityMode.options.isEmpty()) AuroraHeaderText("Агент не предоставил доступные режимы")
            var group: String? = null
            for (option in securityMode.options) {
                if (option.group != group) {
                    group = option.group
                    option.group?.let { AuroraHeaderText(it) }
                }
                AuroraHeaderButton(option.label, { choose(option.value) }, Modifier.fillMaxWidth(),
                    enabled = !state.agentControlsBusy(chat.id)) {
                    Column {
                        AuroraHeaderText(option.label)
                        option.description?.let { AuroraHeaderText(it, color = workspaceInk.Muted) }
                    }
                }
            }
            if (error != null || securityMode.options.isEmpty()) {
                AuroraHeaderButton("Повторить", { choose(null) }, enabled = !state.agentControlsBusy(chat.id)) {
                    AuroraHeaderText("Повторить")
                }
            }
            if (busy) HbProgress(label = "Применение режима")
        }
    }
}
