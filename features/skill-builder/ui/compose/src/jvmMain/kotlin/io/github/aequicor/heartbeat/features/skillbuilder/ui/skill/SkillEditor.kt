package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AutomaticEdit

private const val DescriptionFieldHeight = 70
private const val FileFieldHeight = 90
private const val RefinementFieldHeight = 60

@Composable
internal fun HypothesisEditor(
    original: Hypothesis,
    input: Experiment,
    dispatchers: SkillDispatchers,
    before: Map<String, String?>,
    error: String?,
    onClose: () -> Unit,
    onDraftChange: (Hypothesis) -> Unit,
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
            val changes = HypothesisChanges(current.copy(files = files), previous, automatic.parent.prompt)
            EditorChat(changes, previous, Modifier.weight(1f)) {
                item { AutomaticExchange(automatic, changes.count == 0) }
            }
        }
        return
    }
    val existing = input.hypotheses.any { it.id == original.id }
    var draft by remember(original.id, input.prompt) {
        mutableStateOf(if (original.prompt.isBlank()) original.copy(prompt = input.prompt) else original)
    }
    fun change(next: Hypothesis) {
        draft = next
        onDraftChange(next)
    }
    val attachments = rememberAttachmentEditor(dispatchers, draft.id, draft.attachments) { name, text, _ ->
        change(draft.copy(attachments = draft.attachments + (name to text)))
    }
    var preview by remember(original.id) { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize(EditorFraction).background(SkillTokens.Canvas, RoundedCornerShape(Layout.Space))
                .padding(Layout.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val title = if (existing) draft.name.ifBlank { "Редактирование гипотезы" } else "Новая гипотеза"
            EditorTitle(title) { SkillIcon(HbIconGlyph.Close, "Закрыть", onClose) }
            if (error != null) SkillText(error)
            EditorChat(
                HypothesisChanges(draft, before, input.prompt), before, Modifier.weight(1f),
                transferModifier = rememberAttachmentTransfer(attachments),
            ) {
                editableFields(draft, input.throughRepeatLimit, attachments, ::change) { preview = it }
            }
            EditorActions(draft, existing, attachments, ::change, { onDone(draft, it) })
        }
        AttachmentDialog(attachments)
        preview?.let { MarkdownPreview(it) { preview = null } }
    }
}

@Composable
private fun EditorTitle(title: String, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SkillText(title, Modifier.weight(1f), bold = true)
        trailing()
    }
}

/** Both modes use the same responsive conversation and file preview. Only manual editing installs input handlers. */
@Composable
private fun EditorChat(
    changes: HypothesisChanges,
    before: Map<String, String?>,
    modifier: Modifier = Modifier,
    transferModifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= SkillTokens.ApplyMaxWidth && changes.count > 0
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
            LazyColumn(
                Modifier.weight(1f).then(transferModifier),
                verticalArrangement = Arrangement.spacedBy(Layout.MessageGap),
            ) {
                content()
                if (!sideBySide && changes.count > 0) item {
                    DiffPreview(Arrangement.spacedBy(Layout.MessageGap)) {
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
    attachments: AttachmentInput.Editor,
    onChange: (Hypothesis) -> Unit,
    onPreview: (String) -> Unit,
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
    items(draft.conversation) { exchange ->
        EditorExchange("Вы", exchange.instruction, exchange.response)
    }
    item {
        AttachmentList(draft.attachments, attachments, onPreview) { name ->
            onChange(draft.copy(attachments = draft.attachments - name))
        }
    }
}

private fun LazyListScope.draftDiff(
    changes: HypothesisChanges,
    before: Map<String, String?>,
) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("＋  Файл настроек", {
                onChange(draft.copy(files = draft.files + (path to "")))
            }, enabled = valid)
            SkillButton("Предложить удаление", {
                onChange(draft.copy(files = draft.files + (path to null)))
            }, enabled = valid)
        }
    }
}

@Composable
private fun EditorActions(
    draft: Hypothesis,
    existing: Boolean,
    attachments: AttachmentInput.Editor,
    onChange: (Hypothesis) -> Unit,
    onDone: (Boolean) -> Unit,
) {
    val canSend = draft.prompt.isNotBlank() && !attachments.reading
    Column(Modifier.then(rememberAttachmentTransfer(attachments))) {
        SkillField(draft.draft.orEmpty(), "Что ещё изменить?", { onChange(draft.copy(draft = it)) },
            Modifier.onPreviewKeyEvent { event ->
                val enter = event.key == Key.Enter && !event.isShiftPressed
                if (enter && event.type == KeyEventType.KeyDown && canSend) onDone(true)
                enter
            }, height = RefinementFieldHeight)
        SkillText("Черновик сохраняется автоматически. Enter — отправить, Shift+Enter — новая строка.",
            size = 12, color = Colors.Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("＋ Вложение", attachments::select, enabled = !attachments.reading)
            SkillButton("Доработать с агентом", { onDone(true) }, enabled = canSend)
            SkillButton(if (existing) "Сохранить" else "Добавить гипотезу", { onDone(false) },
                primary = true, enabled = canSend && draft.name.isNotBlank())
        }
    }
}

private const val EditorFraction = 0.94f
