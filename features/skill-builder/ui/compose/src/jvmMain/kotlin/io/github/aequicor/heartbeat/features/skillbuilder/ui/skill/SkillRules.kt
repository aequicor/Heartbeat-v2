package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage

private const val RuleTextSize = 13
private const val Expanded = 180f

@Composable
internal fun RunConditions(input: Experiment, criteria: List<String>) {
    var expanded by remember(input.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RuleDisclosure("Условия запуска", expanded, { expanded = !expanded })
        if (expanded) SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                val templates = input.prompts
                PromptStage.entries.forEach { stage -> Condition(stage.label, templates[stage]) }
                if (criteria.isNotEmpty()) Condition("Критерии оценки", criteria.joinToString("\n"))
            }
        }
    }
}

@Composable
private fun Condition(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
        SkillText(label, bold = true, size = RuleTextSize)
        SkillText(value.ifBlank { "Пустой шаблон" }, size = RuleTextSize, color = Tokens.QueueStatusInk)
    }
}

@Composable
internal fun RuleDisclosure(label: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.skillFocus().semantics {
            stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто"
        }.clickable(role = Role.Button) { onToggle() }.heightIn(min = Tokens.ActionHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        SkillText(label, bold = true, size = RuleTextSize)
        HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) Expanded else 0f),
            tint = Tokens.HeaderMuted, size = Layout.MessageMenuChevron)
    }
}
