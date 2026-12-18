package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit

private const val DescriptionFieldHeight = 70
private const val FileFieldHeight = 90
private const val ChatShare = 0.56f

@Composable
internal fun HypothesisEditor(
    original: Hypothesis,
    input: Experiment,
    dispatchers: SkillDispatchers,
    before: Map<String, String?>,
    onClose: () -> Unit,
    onDraftChange: (Hypothesis) -> Unit,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onDiscard: () -> Unit,
    proposal: Hypothesis?,
    onApproveProposal: () -> Unit,
    onRejectProposal: () -> Unit,
    automatic: AutomaticEdit? = null,
    onDone: (Hypothesis, Boolean) -> Unit,
) {
    if (automatic != null) {
        val current = automatic.proposal ?: automatic.parent
        val paths = automatic.parent.files.keys + current.files.keys
        val previous = paths.associateWith { path -> automatic.parent.files.getOrElse(path) { before[path] } }
        val files = paths.associateWith { path -> current.files.getOrElse(path) { before[path] } }
        Column(
            Modifier.fillMaxSize().padding(Layout.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            EditorTitle("${current.name} · Версия ${current.version}")
            val changes = HypothesisChanges(
                current.copy(files = files), previous, automatic.parent.prompt,
                current.description, current.name,
            )
            EditorChat(changes, previous, Modifier.weight(1f)) {
                item { AutomaticExchange(automatic, changes.count == 0) }
            }
        }
        return
    }
    val confirmed = input.hypotheses.firstOrNull { it.id == original.id }
    val chat = state.chats[original.id]
    val working = chat?.running == true
    var draft by remember(original.id, input.prompt, original.conversation) {
        mutableStateOf(if (original.prompt.isBlank()) original.copy(prompt = input.prompt) else original)
    }
    LaunchedEffect(proposal, original.name, original.prompt, original.description, original.files) {
        if (proposal == null &&
            (original.name != draft.name || original.prompt != draft.prompt ||
                original.description != draft.description || original.files != draft.files)
        ) {
            draft = original.copy(draft = draft.draft)
        }
    }
    fun change(next: Hypothesis) {
        draft = next
        onDraftChange(next)
    }
    var showChanges by remember(original.id) { mutableStateOf(false) }
    var requests by remember(original.id) { mutableStateOf(false) }
    var discard by remember(original.id) { mutableStateOf(false) }
    val changed = original.id in input.drafts || draft != original
    val ready = !working && draft.name.isNotBlank() && draft.prompt.isNotBlank()
    val canConfirm = if (state.reviewingDrafts) {
        input.drafts[draft.id] == draft && draft.draft.isNullOrBlank() && draft.copy(draft = null) != confirmed
    } else confirmed == null || changed || confirmed != draft
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(EditorFraction).background(SkillTokens.Canvas, SkillUi.shape)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    val title = confirmed?.name ?: "Новая гипотеза"
                    SkillText(title, Modifier.weight(1f), bold = true)
                    if (working) WorkingRobot()
                    if (changed) SkillButton("Удалить черновик", { discard = true })
                    SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
                }
                SkillComparisonDivider()
                if (proposal != null) {
                    ProposalApproval(proposal, draft, working, onApproveProposal, onRejectProposal)
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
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
                                HypothesisChat(
                                    draft, chat, dispatchers, width.fillMaxHeight(), ::change,
                                    onSend = { onDone(draft, true) },
                                    onStop = { onAction(SkillAction.StopDraft(input.id, original.id)) },
                                    onRequests = { requests = true },
                                )
                            }
                            if (split) Spacer(Modifier.width(Layout.Stroke).fillMaxHeight().background(SkillUi.line))
                            if (split || showChanges) ProposedChanges(
                                draft, input, before, working, ::change,
                                proposal = proposal,
                                nextRun = state.reviewingDrafts,
                                onConfirm = { onDone(draft, false) },
                                canConfirm = ready && canConfirm && proposal == null,
                            )
                        }
                    }
                }
            }
            if (chat != null) SkillRequests(
                state.copy(requests = chat.requests, requestReceipt = chat.receipt, deliveryUnknown = false),
                requests, onAction, { requests = false },
            )
        }
        if (discard) SkillDialog("Удалить черновик?", { discard = false }) {
            val message = if (confirmed == null) "Черновик и переписка будут удалены."
            else "Вернётся сохранённая версия гипотезы. Несохранённые правки и сообщения будут удалены."
            SkillText(message)
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillButton("Отмена", { discard = false })
                SkillButton("Удалить", {
                    discard = false
                    if (confirmed != null) draft = confirmed
                    onDiscard()
                }, primary = true)
            }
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
    val removed = draft.files.keys - proposal.files.keys
    val changes = HypothesisChanges(
        proposal, draft.files, draft.prompt, draft.description, draft.name,
    ).count + removed.size
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset, vertical = Layout.Space)
            .background(SkillTokens.ControlSurface, SkillUi.shape)
            .border(Layout.Stroke, SkillTokens.Outline, SkillUi.shape)
            .padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillText("Предложение агента", Modifier.weight(1f), bold = true)
            SkillText("Изменений: $changes", size = 12, color = Colors.Muted)
        }
        if (proposal.description.isNotBlank()) SkillText(proposal.description, size = 13)
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Применить к черновику", onApprove, primary = true, enabled = !working)
            SkillButton("Отклонить", onReject, enabled = !working)
        }
        SkillText(
            "Изменения попадут в черновик, но не в гипотезу. Можно отклонить и продолжить обсуждение.",
            size = 12, color = Colors.Muted,
        )
    }
}

@Composable
private fun ProposedChanges(
    draft: Hypothesis,
    input: Experiment,
    before: Map<String, String?>,
    working: Boolean,
    onChange: (Hypothesis) -> Unit,
    proposal: Hypothesis?,
    nextRun: Boolean,
    onConfirm: () -> Unit,
    canConfirm: Boolean,
) {
    val confirmed = input.hypotheses.firstOrNull { it.id == draft.id }
    val existing = confirmed != null
    var editing by remember(draft.id, draft.conversation) { mutableStateOf(!existing && draft.files.isEmpty()) }
    val reference = confirmed?.takeIf { nextRun }
    val shown = proposal ?: draft
    val previous = when {
        proposal != null -> before + draft.files
        else -> before + reference?.files.orEmpty()
    }
    val original = when {
        proposal != null -> draft.prompt
        reference != null -> reference.prompt
        else -> input.prompt
    }
    val originalDescription = when {
        proposal != null -> draft.description
        reference != null -> reference.description
        else -> shown.description
    }
    val originalName = when {
        proposal != null -> draft.name
        reference != null -> reference.name
        else -> shown.name
    }
    val changes = HypothesisChanges(shown, previous, original, originalDescription, originalName)
    val removed = when {
        proposal != null -> draft.files.keys - proposal.files.keys
        else -> reference?.files.orEmpty().keys - draft.files.keys
    }
    val showCurrent = proposal == null && nextRun && changes.count == 0 && removed.isEmpty()
    Column(
        Modifier.fillMaxSize().padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val title = when {
                proposal != null -> "Предложение агента · ${changes.count + removed.size}"
                showCurrent -> "Сохранённая гипотеза"
                else -> "Изменения · ${changes.count + removed.size}"
            }
            SkillText(title, Modifier.weight(1f), bold = true)
            if (!nextRun && proposal == null) {
                SkillButton(if (editing) "Показать изменения" else "Редактировать", { editing = !editing },
                    enabled = !working)
            }
        }
        if (editing && !working && !nextRun && proposal == null) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.MessageGap)) {
                editableFields(draft, input.throughRepeatLimit, onChange)
            }
        } else {
            DiffList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                if (shown.name.isNotBlank()) item { SkillText(shown.name, bold = true) }
                if (shown.description.isNotBlank()) item { SkillMarkdown(shown.description) }
                if (showCurrent && reference != null) {
                    item {
                        SkillText("Промпт исполнителя", bold = true)
                        SkillMarkdown(reference.prompt)
                    }
                    items(reference.files.keys.toList()) { path ->
                        SkillText(path, bold = true)
                        SkillCode(reference.files[path] ?: "Удаление файла")
                    }
                } else if (changes.count == 0 && removed.isEmpty()) item {
                    SkillText("Промпт и файлы не изменены.", color = Colors.Muted)
                }
                draftDiff(changes, previous)
                items(removed.toList()) { path -> SkillText("Правка файла $path исключена из гипотезы.") }
            }
        }
        SkillComparisonDivider()
        if (proposal != null) {
            SkillText("Предложение агента ожидает подтверждения", color = Colors.Muted, size = 12)
            SkillButton("Ожидает подтверждения", onConfirm, Modifier.fillMaxWidth(), primary = false, enabled = false)
        } else {
            val note = when {
                showCurrent && !canConfirm -> "Здесь появятся предложения агента."
                nextRun -> "Подтверждение не изменит текущую серию."
                !existing || draft.id in input.drafts -> "Черновик сохраняется автоматически"
                else -> "Сохранённая версия"
            }
            SkillText(note, color = Colors.Muted, size = 12)
            val label = when {
                nextRun -> "Сохранить для следующего запуска"
                existing -> "Сохранить"
                else -> "Добавить гипотезу"
            }
            SkillButton(label, onConfirm, Modifier.fillMaxWidth(), primary = true, enabled = canConfirm)
        }
    }
}

@Composable
private fun EditorTitle(title: String, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SkillText(title, Modifier.weight(1f), bold = true)
        trailing()
    }
}

/** Read-only playback of an automatic round. */
@Composable
private fun EditorChat(
    changes: HypothesisChanges,
    before: Map<String, String?>,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= SkillTokens.ApplyMaxWidth && changes.count > 0
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Layout.MessageGap),
            ) {
                content()
                if (!sideBySide && changes.count > 0) item {
                    DiffPreview(Arrangement.spacedBy(Layout.MessageGap)) {
                        changes.name?.let { PromptChanges(changes.originalName, it, "Название") }
                        changes.description?.let { PromptChanges(changes.originalDescription, it, "Описание") }
                        changes.prompt?.let { PromptChanges(changes.originalPrompt, it) }
                        changes.files.forEach { (path, value) ->
                            key(path) { PromptChanges(before[path], value, path, path in before) }
                        }
                    }
                }
            }
            if (sideBySide) {
                DiffList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                    draftDiff(changes, before)
                }
            }
        }
    }
}

@Composable
private fun AutomaticExchange(edit: AutomaticEdit, unchanged: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.MessageGap)) {
        if (edit.proposal == null && edit.parent.description.isNotBlank()) SkillMarkdown(edit.parent.description)
        EditorExchange("Замечания к версии ${edit.parent.version}", edit.feedback, edit.proposal?.description)
        if (edit.proposal != null && unchanged) SkillText("В файлах нет изменений", size = 13, color = Colors.Muted)
    }
}

@Composable
private fun EditorExchange(author: String, instruction: String, response: String?) {
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(author, bold = true)
            SkillMarkdown(instruction)
            if (!response.isNullOrBlank()) {
                SkillText("Агент", bold = true)
                SkillMarkdown(response)
            }
        }
    }
}

private fun LazyListScope.editableFields(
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

private fun LazyListScope.draftDiff(
    changes: HypothesisChanges,
    before: Map<String, String?>,
) {
    changes.name?.let { item { PromptChanges(changes.originalName, it, "Название") } }
    changes.description?.let { item { PromptChanges(changes.originalDescription, it, "Описание") } }
    if (changes.prompt != null) item { PromptChanges(changes.originalPrompt, changes.prompt) }
    items(changes.files.keys.toList(), key = { "preview:$it" }) { path ->
        PromptChanges(before[path], changes.files.getValue(path), path, path in before)
    }
}

@Composable
private fun AddConfiguration(draft: Hypothesis, onChange: (Hypothesis) -> Unit) {
    var path by remember { mutableStateOf("AGENTS.md") }
    Column {
        SkillField(path, "AGENTS.md или skills/name/SKILL.md", { path = it })
        val valid = path !in draft.files &&
            (path == "AGENTS.md" || path.matches(Regex("skills/[a-zA-Z0-9_-]+/SKILL[.]md")))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("＋  Файл настроек", {
                onChange(draft.copy(files = draft.files + (path to "")))
            }, enabled = valid)
            SkillButton("Предложить удаление", {
                onChange(draft.copy(files = draft.files + (path to null)))
            }, enabled = valid)
        }
    }
}

private const val EditorFraction = 0.94f
