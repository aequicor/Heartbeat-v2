package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val DescriptionFieldHeight = 70
private const val FileFieldHeight = 90
@Composable
internal fun HypothesisEditor(
    original: Hypothesis,
    input: Experiment,
    dispatchers: SkillDispatchers,
    before: Map<String, String?>,
    onClose: () -> Unit,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onDiscard: () -> Unit,
    automatic: AutomaticEdit? = null,
    onDone: (Hypothesis, Boolean) -> Unit,
) {
    val authoringInk = SkillTokens.current
    if (automatic != null) {
        HostedAutomaticProposal(automatic, before)
        return
    }
    val proposal = input.proposals[original.id]
    val confirmed = input.hypotheses.firstOrNull { it.id == original.id }
    val chat = state.chats[original.id]
    val working = chat?.running == true
    var draft by remember(original.id, input.prompt, original.conversation) {
        mutableStateOf(if (original.prompt.isBlank()) original.copy(prompt = input.prompt) else original)
    }
    SideEffect(proposal, original.name, original.prompt, original.description, original.files) {
        if (proposal == null && original.hasEditedFields(draft)) {
            draft = original.copy(draft = draft.draft)
        }
    }

    fun change(next: Hypothesis) {
        draft = next
        onAction(SkillAction.Draft(input.id, next))
    }
    var requests by remember(original.id) { mutableStateOf(false) }
    var discard by remember(original.id) { mutableStateOf(false) }
    val changed = original.id in input.drafts || draft != original
    val reviewed = state.editedHypothesis?.takeIf { it.id == draft.id }
    val canConfirm = !working && input.canConfirmDraft(draft, confirmed, state.reviewingDrafts, changed, reviewed)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(EditorFraction).background(authoringInk.Canvas, SkillUi.shape)) {
            Column(Modifier.fillMaxSize()) {
                DraftHeader(confirmed, working, changed, { discard = true }, onClose, original.version)
                SkillComparisonDivider()
                if (proposal != null) {
                    ProposalApproval(
                        proposal, draft, working,
                        { onAction(SkillAction.ApproveDraftProposal(input.id, original.id)) },
                        { onAction(SkillAction.RejectDraftProposal(input.id, original.id)) },
                    )
                }
                EditorPanes(
                    draft, input, before, state, dispatchers, canConfirm, ::change, onAction,
                    { requests = true }, { send -> onDone(draft, send) }, Modifier.weight(1f),
                )
            }
            if (chat != null) SkillRequests(
                state.copy(requests = chat.requests, requestReceipt = chat.receipt, deliveryUnknown = false),
                requests, onAction, { requests = false },
            )
        }
        if (discard) DiscardDraft(confirmed != null, { discard = false }) {
            discard = false
            if (confirmed != null) draft = confirmed
            onDiscard()
        }
    }
}

@Composable
private fun ProposalApproval(
    proposal: Hypothesis,
    draft: Hypothesis,
    working: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = SkillTokens.current
    val removed = draft.files.keys - proposal.files.keys
    val changes = HypothesisChanges(
        proposal, draft.files, draft.prompt, draft.description, draft.name,
    ).count + removed.size
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.Space)
            .background(authoringInk.ControlSurface, SkillUi.shape)
            .border(Layout.Stroke, authoringInk.Outline, SkillUi.shape)
            .padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillText("Предложение агента", Modifier.weight(1f), bold = true)
            SkillText("Изменений: $changes", size = 12, color = workspaceInk.Muted)
        }
        if (proposal.description.isNotBlank()) SkillText(proposal.description, size = 13)
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Применить к черновику", onApprove, primary = true, enabled = !working)
            SkillButton("Отклонить", onReject, enabled = !working)
        }
        SkillText(
            "Изменения попадут в черновик, но не в гипотезу. Можно отклонить и продолжить обсуждение.",
            size = 12, color = workspaceInk.Muted,
        )
    }
}

internal fun LazyListScope.editableFields(
    draft: Hypothesis,
    defaultLimit: Int,
    onChange: (Hypothesis) -> Unit,
) {
    item {
        SkillField(draft.name, "Название", { onChange(draft.copy(name = it)) })
        SkillField(draft.description, "Что изменится и зачем?", { onChange(draft.copy(description = it)) },
            height = DescriptionFieldHeight)
    }
    item {
        SkillText("Промпт исполнителя", bold = true)
        SkillField(draft.prompt, "Новый промпт", { onChange(draft.copy(prompt = it)) }, height = FileFieldHeight)
    }
    item { ThroughHypothesisSetting(draft, defaultLimit, onChange) }
    items(draft.files.keys.toList(), key = { it }) { path ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            SkillText(path, Modifier.weight(1f), true)
            SkillIcon(HbIconGlyph.Close, "Убрать из гипотезы") { onChange(draft.copy(files = draft.files - path)) }
        }
        val content = draft.files.getValue(path)
        if (content == null) SkillText("На время проверки мастер удалит файл и восстановит его после оценки.")
        else SkillField(content, "Полный текст файла", {
            onChange(draft.copy(files = draft.files + (path to it)))
        }, height = FileFieldHeight)
    }
    item { AddConfiguration(draft, onChange) }
}

internal fun LazyListScope.draftDiff(
    changes: HypothesisChanges,
    before: Map<String, String?>,
) {
    val name = changes.name
    if (name != null) item { PromptChanges(changes.originalName, name, "Название") }
    val description = changes.description
    if (description != null) item { PromptChanges(changes.originalDescription, description, "Описание") }
    if (changes.prompt != null) item { PromptChanges(changes.originalPrompt, changes.prompt) }
    items(changes.files.keys.toList(), key = { "preview:$it" }) { path ->
        PromptChanges(before[path], changes.files.getValue(path), path, path in before)
    }
}

@Composable
private fun AddConfiguration(draft: Hypothesis, onChange: (Hypothesis) -> Unit) {
    var path by remember { mutableStateOf("AGENTS.md") }
    Column {
        SkillField(path, "Путь к файлу относительно корня проекта", { path = it })
        val file = Hypothesis.filePath(path)
        val valid = file != null && file !in draft.files
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("＋  Файл настроек", {
                onChange(draft.copy(files = draft.files + (requireNotNull(file) to "")))
            }, enabled = valid)
            SkillButton("Предложить удаление", {
                onChange(draft.copy(files = draft.files + (requireNotNull(file) to null)))
            }, enabled = valid)
        }
    }
}

private const val EditorFraction = 0.94f
