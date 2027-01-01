package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraSettingsTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val ModalFraction = 0.94f
private const val TitleSize = 19
private const val ErrorSize = 13

@Composable
internal fun AgentSettingsDialog(state: SkillState, input: Experiment, onAction: (SkillAction) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val cancel = { if (!state.savingProfiles) onAction(SkillAction.CancelSettings) }
    Dialog(
        onDismissRequest = cancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, scrimColor = authoringInk.AgentDialogScrim),
    ) {
        val shape = workspaceShapes.rounded(Tokens.AgentDialogRadius)
        BoxWithConstraints {
            val inset = if (maxWidth < Tokens.HeaderSmall) Tokens.PanelInset else Tokens.AgentDialogInset
            Column(
                Modifier.width(minOf(Tokens.AgentDialogWidth, maxWidth * ModalFraction))
                    .heightIn(max = maxHeight * ModalFraction)
                    .shadow(Tokens.AgentDialogInset, shape)
                    .background(authoringInk.Canvas, shape).border(Layout.Stroke, authoringInk.Outline, shape)
                    .padding(Layout.Stroke),
            ) {
                Row(
                    Modifier.padding(horizontal = inset).padding(top = Tokens.PageInset)
                        .heightIn(min = Tokens.AgentActionHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkillText("Параметры агентов", Modifier.weight(1f).semantics { heading() },
                        bold = true, size = TitleSize, color = authoringInk.MatrixMarker)
                    SkillIcon(HbIconGlyph.Close, "Закрыть", cancel)
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(horizontal = inset, vertical = Tokens.PageInset),
                    verticalArrangement = Arrangement.spacedBy(Tokens.PageInset),
                ) {
                    if (state.settingsReadOnly || state.busy != null || state.assistant.running) {
                        SkillText(
                            "Идёт работа: параметры агентов доступны только для просмотра.",
                            size = ErrorSize, color = authoringInk.FieldMuted,
                        )
                    }
                    ProfileFields(state, input, onAction)
                }
                AgentSeparator()
                SettingsActions(state, inset, cancel) { onAction(SkillAction.SaveSettings) }
            }
        }
    }
}

@Composable
private fun AgentSeparator() {
    val authoringInk = Tokens.current
    Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.Outline))
}

@Composable
private fun SettingsActions(state: SkillState, inset: Dp, onCancel: () -> Unit, onSave: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = inset, vertical = Layout.MenuGlyph),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        state.profileSaveError?.let { AgentError(it) }
        Row(
            Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
        ) {
            DialogAction(
                if (state.settingsReadOnly || state.busy != null || state.assistant.running) "Закрыть" else "Отмена",
                !state.savingProfiles, false, onCancel,
            )
            DialogAction(if (state.savingProfiles) "Сохранение…" else "Сохранить",
                state.canSaveProfiles && !state.assistant.running, true, onSave)
        }
    }
}

@Composable
private fun DialogAction(label: String, enabled: Boolean, primary: Boolean, onClick: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val surface = when {
        primary && !enabled -> authoringInk.DisabledAction
        primary && hovered -> authoringInk.ActionHover
        primary -> authoringInk.Action
        enabled && hovered -> authoringInk.HeaderHover
        else -> authoringInk.Canvas
    }
    val shape = workspaceShapes.rounded(Layout.SmallRadius)
    Box(
        Modifier.heightIn(min = Tokens.AgentActionHeight).clip(shape).background(surface)
            .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.HeaderDisabled, shape) else Modifier)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Tokens.ActionHorizontalInset),
        contentAlignment = Alignment.Center,
    ) {
        val textColor = when {
            primary && !enabled -> authoringInk.OnDisabledAction
            primary -> authoringInk.OnAction
            else -> authoringInk.MatrixMarker
        }
        SkillText(label, color = textColor)
    }
}

@Composable
internal fun AgentError(message: String) {
    val workspaceInk = Colors.current
    SkillText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        size = ErrorSize, color = workspaceInk.Error)
}

@Composable
private fun ProfileFields(state: SkillState, input: Experiment, onAction: (SkillAction) -> Unit) {
    HbTheme(
        appearance = HbAppearance.Light,
        motion = HbTheme.motion,
        textScale = HbTheme.textScale,
        fontFamily = HbAuroraFont(),
    ) {
        HbAuroraSettingsTheme {
            EngineSelectors(state, input, Stage.Assistant, onAction)
            Stage.entries.filterNot { it == Stage.Assistant }.forEach { stage ->
                AgentSeparator()
                EngineSelectors(state, input, stage, onAction)
            }
        }
    }
}
