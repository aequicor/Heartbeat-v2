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
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.HypothesisPromptPart
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptTemplates
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private val InstructionStages = listOf(
    PromptStage.Hypotheses,
    PromptStage.Criteria,
    PromptStage.Evaluation,
    PromptStage.Preparation,
)
private const val PresetSeparator = "\u001F"

@Composable
internal fun PromptEditors(
    input: Experiment,
    dispatchers: SkillDispatchers,
    onEdit: (Experiment) -> Unit,
    library: Map<PromptStage, Map<String, String>>,
    onSave: (PromptStage, String, String) -> Unit,
) {
    val authoringInk = Tokens.current
    var selection by rememberSaveable(input.id) { mutableStateOf(PromptStage.Hypotheses) }
    val stage = selection.takeIf { it in InstructionStages } ?: PromptStage.Hypotheses
    var preview by rememberSaveable(input.id) { mutableStateOf(false) }
    var menu by remember(input.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.RequestTabHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuroraText(
                "Инструкции агентам", Modifier.weight(1f).semantics { heading() },
                style = HbTypography.Label.copy(
                    fontSize = Tokens.HeaderTitleText, fontWeight = FontWeight.SemiBold,
                    lineHeight = Tokens.InputsTextLine, letterSpacing = Tokens.HeaderTitleTracking,
                    color = authoringInk.HeaderInk,
                ),
            )
            PromptTool("Шаблоны", { menu = true }, trailing = true)
        }
        Spacer(Modifier.height(Layout.ChromeInset))
        PromptStages(stage) { selection = it }
        Spacer(Modifier.height(Layout.ChromeInset))
        key(input.id, stage) {
            if (stage == PromptStage.Hypotheses) {
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    HypothesisPromptPart.entries.forEach { part ->
                        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                            SkillText(part.label, bold = true, size = 13)
                            SkillRoleComposer(
                                input, stage, part, dispatchers, preview, { preview = !preview }, onEdit,
                            )
                        }
                    }
                }
            } else {
                SkillRoleComposer(input, stage, null, dispatchers, preview, { preview = !preview }, onEdit)
            }
        }
    }
    if (menu) {
        PromptTemplatePicker(
            input, stage, library, onEdit, { name, text -> onSave(stage, name, text) },
        ) { menu = false }
    }
}

@Composable
private fun PromptTemplatePicker(
    input: Experiment,
    stage: PromptStage,
    library: Map<PromptStage, Map<String, String>>,
    onEdit: (Experiment) -> Unit,
    onSave: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    val defaults = Experiment(project = "").prompts
    val defaultText = if (stage == PromptStage.Hypotheses) encodeHypothesesPreset(defaults) else defaults[stage]
    val currentText = if (stage == PromptStage.Hypotheses) encodeHypothesesPreset(input.prompts) else input.prompts[stage]
    PromptTemplatesMenu(
        stage, library[stage].orEmpty(), defaultText, onClose,
        { value ->
            val templates = if (stage == PromptStage.Hypotheses) {
                decodeHypothesesPreset(value, input.prompts)
                    ?: input.prompts.withHypothesis(HypothesisPromptPart.Generation, value)
            } else {
                input.prompts.with(stage, value)
            }
            onEdit(input.copy(templates = templates))
        },
        { name -> onSave(name, currentText) },
    )
}

private fun encodeHypothesesPreset(prompts: PromptTemplates): String =
    HypothesisPromptPart.entries.joinToString(PresetSeparator) { prompts.hypothesis(it) }

private fun decodeHypothesesPreset(value: String, current: PromptTemplates): PromptTemplates? {
    val parts = value.split(PresetSeparator)
    if (parts.size != HypothesisPromptPart.entries.size) return null
    return HypothesisPromptPart.entries.zip(parts).fold(current) { templates, (part, text) ->
        templates.withHypothesis(part, text)
    }
}

@Composable
private fun PromptStages(selected: PromptStage, onSelect: (PromptStage) -> Unit) {
    val authoringInk = Tokens.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < Tokens.RoleSegmentWidth * InstructionStages.size * LocalDensity.current.fontScale
        Column(
            Modifier.fillMaxWidth().selectableGroup().background(authoringInk.PromptTabFill, SkillUi.shape)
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
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Tokens.RequestTabRadius)
    val surface = when {
        active -> authoringInk.Canvas
        hovered -> authoringInk.SelectionSurface
        else -> Color.Transparent
    }
    Row(
        modifier.skillFocus().then(if (active) Modifier.shadow(Layout.FrameStroke, shape) else Modifier)
            .clip(shape).background(surface)
            .then(if (focused) Modifier.border(Layout.Stroke, authoringInk.InputsFocus, shape) else Modifier)
            .selectable(active, source, null, role = Role.Tab, onClick = onClick)
            .heightIn(min = Tokens.ActionHeight).padding(Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
    ) {
        AuroraText("0${InstructionStages.indexOf(stage) + 1}", style = HbTypography.Label.copy(
            color = if (active) authoringInk.VariableInk else authoringInk.PromptMutedText,
            fontSize = Tokens.PromptNavNumber,
        ))
        SkillText(stage.label, bold = active, size = 13,
            color = if (active) authoringInk.Ink else authoringInk.HeaderMuted)
    }
}
