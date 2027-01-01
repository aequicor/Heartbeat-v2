package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun TransferSetting(input: Experiment, experiments: List<Experiment>, onEdit: (Experiment) -> Unit) {
    val authoringInk = Tokens.current
    val choices = experiments.filter { it.project == input.project && it.id != input.id }
        .filter { it.prompt.isNotBlank() && it.prompt.trim() != input.prompt.trim() && it.rubric.criteria.isNotEmpty() }
    val selected = choices.singleOrNull { it.id == input.transferId && it.revision == input.transferRevision }
    val label = when {
        input.transferId == null -> "Не запускать"
        selected == null -> "Выберите задачу заново"
        else -> selected.name
    }
    val options = listOf("" to "Не запускать") + choices.map { it.id to "${it.name} · ${it.prompt.take(48)}" }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        InputLabel("Проверка на другой задаче")
        SkillChoice(label, options, selected?.id.orEmpty()) { id ->
            val task = choices.firstOrNull { it.id == id }
            onEdit(input.copy(transferId = task?.id, transferRevision = task?.revision))
        }
        val note = when {
            selected != null -> "Каждый повтор дополнительно запустит исполнителя и оценщика в отдельной копии."
            choices.isEmpty() -> "Здесь появятся другие задачи этого проекта с готовыми критериями."
            else -> "Помогает проверить, пригодится ли навык в другой ситуации."
        }
        SkillText(note, size = 12, color = authoringInk.FieldMuted)
    }
}
