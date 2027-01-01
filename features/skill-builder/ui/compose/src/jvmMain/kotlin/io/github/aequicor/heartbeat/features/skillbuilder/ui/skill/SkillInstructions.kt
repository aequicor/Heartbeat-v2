package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.InstructionAgent
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

/** Additional instructions, one text per agent. The choice of agent is local to the block. */
@Composable
internal fun InstructionsInput(
    experimentId: String,
    instructions: AgentInstructions,
    onEdit: (AgentInstructions) -> Unit,
) {
    val authoringInk = Tokens.current
    var agent by rememberSaveable(experimentId) { mutableStateOf(InstructionAgent.Hypotheses) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.HeaderGap)) {
        InputLabel("Дополнительные инструкции · необязательно")
        SkillSegmentedControl(InstructionAgent.entries, agent, { agent = it }, InstructionAgent::label)
        key(agent) {
            SkillField(
                instructions[agent],
                "Пожелания и уточнения: что вы хотите видеть в результате?",
                { onEdit(instructions.with(agent, it)) },
                height = 80,
            )
        }
        SkillText(
            "Текст получит только агент «${agent.label}». Исполнитель получит промпт своей версии задачи " +
                "и исходные вложения.",
            size = 12, color = authoringInk.FieldMuted,
        )
    }
}
