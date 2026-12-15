package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage

private val InstructionStages = listOf(PromptStage.Hypotheses, PromptStage.Criteria, PromptStage.Evaluation)

@Composable
internal fun PromptEditors(
    input: Experiment,
    dispatchers: SkillDispatchers,
    onEdit: (Experiment) -> Unit,
    library: Map<PromptStage, Map<String, String>>,
    onSave: (PromptStage, String, String) -> Unit,
) {
    var selection by rememberSaveable(input.id) { mutableStateOf(PromptStage.Hypotheses) }
    val stage = selection.takeIf { it in InstructionStages } ?: PromptStage.Hypotheses
    var preview by rememberSaveable(input.id) { mutableStateOf(false) }
    var menu by remember(input.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.RequestTabHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "Инструкции агентам", Modifier.weight(1f).semantics { heading() },
                style = HbTypography.Label.copy(
                    fontSize = Tokens.HeaderTitleText, fontWeight = FontWeight.SemiBold,
                    lineHeight = Tokens.InputsTextLine, letterSpacing = Tokens.HeaderTitleTracking,
                    color = Tokens.HeaderInk,
                ),
            )
            PromptTool("Шаблоны", { menu = true }, trailing = true)
        }
        Spacer(Modifier.height(Layout.ChromeInset))
        PromptStages(stage) { selection = it }
        Spacer(Modifier.height(Layout.ChromeInset))
        key(input.id, stage) {
            SkillRoleComposer(input, stage, dispatchers, preview, { preview = !preview }, onEdit)
        }
    }
    if (menu) PromptTemplatesMenu(
        stage, library[stage].orEmpty(), { menu = false },
        { value -> onEdit(input.copy(templates = input.prompts.with(stage, value))) },
        { name -> onSave(stage, name, input.prompts[stage]) },
    )
}

@Composable
private fun PromptStages(selected: PromptStage, onSelect: (PromptStage) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < Tokens.RoleSegmentWidth * InstructionStages.size * LocalDensity.current.fontScale
        Column(
            Modifier.fillMaxWidth().selectableGroup().background(Tokens.PromptTabFill, SkillUi.shape)
                .padding(Tokens.RequestSmallGap),
            verticalArrangement = Arrangement.spacedBy(Tokens.RequestSmallGap),
        ) {
            val columns = if (compact) 1 else InstructionStages.size
            InstructionStages.chunked(columns).forEach { stages ->
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.RequestSmallGap)) {
                    stages.forEach { stage ->
                        PromptTab(stage, stage == selected, { onSelect(stage) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptTab(stage: PromptStage, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Tokens.RequestTabRadius)
    val surface = when {
        active -> Tokens.Canvas
        hovered -> Tokens.SelectionSurface
        else -> Color.Transparent
    }
    Row(
        modifier.skillFocus().then(if (active) Modifier.shadow(Layout.FrameStroke, shape) else Modifier)
            .clip(shape).background(surface)
            .then(if (focused) Modifier.border(Layout.Stroke, Tokens.InputsFocus, shape) else Modifier)
            .selectable(active, source, null, role = Role.Tab, onClick = onClick)
            .heightIn(min = Tokens.ActionHeight).padding(Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
    ) {
        BasicText("0${InstructionStages.indexOf(stage) + 1}", style = HbTypography.Label.copy(
            color = if (active) Tokens.VariableInk else Tokens.PromptMutedText,
            fontSize = Tokens.PromptNavNumber,
        ))
        SkillText(stage.label, bold = active, size = 13, color = if (active) Tokens.Ink else Tokens.HeaderMuted)
    }
}
