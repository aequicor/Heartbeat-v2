package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val ChatShare = 0.56f

@Composable
internal fun EditorPanes(
    draft: Hypothesis,
    input: Experiment,
    before: Map<String, String?>,
    state: SkillState,
    dispatchers: SkillDispatchers,
    canConfirm: Boolean,
    onChange: (Hypothesis) -> Unit,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onDone: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showChanges by remember(draft.id) { mutableStateOf(false) }
    val chat = state.chats[draft.id]
    val references = remember(input.id, draft.id) { SkillChatReferences() }
    val working = chat?.running == true
    val proposal = input.proposals[draft.id]
    val review = state.editingResult?.takeIf { it.environment == draft.id }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val split = maxWidth >= SkillTokens.HeaderSmall * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize()) {
            if (!split) Row(
                Modifier.fillMaxWidth().padding(Layout.Space),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            ) {
                SkillButton("Чат", { showChanges = false }, Modifier.weight(1f), primary = !showChanges)
                SkillButton("Изменения", { showChanges = true }, Modifier.weight(1f), primary = showChanges)
            }
            Row(Modifier.fillMaxSize()) {
                if (split || !showChanges) {
                    val width = if (split) Modifier.fillMaxWidth(ChatShare) else Modifier.fillMaxWidth()
                    HostedHypothesisChat(
                        draft, chat, references, dispatchers, onChange, modifier = width.fillMaxHeight(),
                        onSend = { onDone(true) },
                        onStop = { onAction(SkillAction.StopDraft(input.id, draft.id)) },
                        onRequests = onRequests,
                        review = review, projectFiles = state.projectFiles.orEmpty(),
                    )
                }
                if (split) Spacer(Modifier.width(Layout.Stroke).fillMaxHeight().background(SkillUi.line))
                if (split || showChanges) ProposedChanges(
                    draft, input, before, working, onChange,
                    proposal = proposal,
                    nextRun = state.reviewingDrafts,
                    revision = review?.let { state.run?.variantFor(it) },
                    onConfirm = { onDone(false) },
                    canConfirm = canConfirm,
                )
            }
        }
    }
}

@Composable
internal fun DiscardDraft(existing: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    SkillDialog("Удалить черновик?", onCancel) {
        val message = if (existing) {
            "Вернётся сохранённая версия гипотезы. Несохранённые правки и сообщения будут удалены."
        } else "Черновик и переписка будут удалены."
        SkillText(message)
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Отмена", onCancel)
            SkillButton("Удалить", onConfirm, primary = true)
        }
    }
}

@Composable
internal fun DraftHeader(
    confirmed: Hypothesis?,
    working: Boolean,
    changed: Boolean,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
    version: Int = 1,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        val title = confirmed?.name ?: "Новая гипотеза"
        SkillText("$title · Черновик v$version", Modifier.weight(1f), bold = true)
        if (working) WorkingRobot()
        if (changed) SkillButton("Удалить черновик", onDiscard)
        SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
    }
}
