package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val LabelSize = 13

/** The series' shared preparation: the research while it runs, then the row that opens its notes. */
@Composable
internal fun QueuePreparation(state: SkillState, input: Experiment, onLog: () -> Unit) {
    val shown = state.run?.takeIf {
        !state.seriesStarting && (it.inputs.sameInputs(input) || state.seriesRunning || state.savedForNextRun)
    }
    val preparation = shown?.preparation
    var notes by remember { mutableStateOf(false) }

    if (state.seriesPreparation != null) {
        SeriesResearch(onLog)
    } else if (preparation != null) {
        SharedPreparationRow(preparation) { notes = true }
    }
    if (notes && preparation != null) ResearchNotes(preparation) { notes = false }
}

/** Shared preparation is running: no repeat has started, so the row offers the research agent's feed. */
@Composable
private fun SeriesResearch(onLog: () -> Unit) {
    val authoringInk = SkillTokens.current
    SharedPreparationLine(
        mark = "●", markColor = authoringInk.MatrixMarker, title = "Исследование проекта", status = "В работе",
        action = "Работа агента", onAction = onLog,
    ) {
        SkillText(
            "Один раз для всех исполнителей серии: заметки получит каждый повтор.",
            size = LabelSize, color = authoringInk.FieldMuted,
        )
    }
}

@Composable
private fun SharedPreparationRow(preparation: SharedPreparation, onNotes: () -> Unit) {
    val authoringInk = SkillTokens.current
    SharedPreparationLine(
        mark = "✓", markColor = authoringInk.Ink, title = "Общая подготовка серии", status = null,
        action = "Заметки", onAction = onNotes,
    ) {
        SkillText(
            "${preparation.durationLabel} · один раз для всех исполнителей серии",
            size = LabelSize, color = authoringInk.FieldMuted,
        )
    }
}

/** Same shape as a variant row: mark and bold title, muted subtitle underneath, action on the right. */
@Composable
private fun SharedPreparationLine(
    mark: String,
    markColor: Color,
    title: String,
    status: String?,
    action: String,
    onAction: () -> Unit,
    subtitle: @Composable () -> Unit,
) {
    val authoringInk = SkillTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueTitleHeight)
            .padding(horizontal = Layout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(SkillTokens.NavigationActionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkillText(mark, size = LabelSize, color = markColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(title, bold = true, size = LabelSize)
            subtitle()
        }
        if (status != null) SkillText(status, size = LabelSize, color = authoringInk.QueueStatusInk)
        SkillButton(action, onAction)
    }
}

@Composable
private fun ResearchNotes(preparation: SharedPreparation, onClose: () -> Unit) {
    val authoringInk = SkillTokens.current
    SkillDialog("Исследование проекта", onClose) {
        SkillText(
            "Выполнено один раз за ${preparation.durationLabel}. Эти заметки получил каждый исполнитель серии.",
            size = LabelSize, color = authoringInk.FieldMuted,
        )
        // The guidance is short and applies to every call, so it precedes the long notes.
        val guidance = preparation.tooling
        if (guidance.isNotBlank()) {
            SkillText("Рекомендации по инструментам", bold = true, size = LabelSize)
            NotesText(guidance)
            SkillText("Заметки", bold = true, size = LabelSize)
        }
        NotesText(preparation.context)
    }
}

@Composable
private fun NotesText(text: String) {
    val authoringInk = SkillTokens.current
    SelectionContainer {
        AuroraText(
            text,
            Modifier.fillMaxWidth(),
            style = HbTypography.Body.copy(
                fontSize = SkillTokens.RequestTitle, color = authoringInk.InputsInk,
                lineHeight = SkillTokens.PreviewTextLine,
            ),
        )
    }
}
