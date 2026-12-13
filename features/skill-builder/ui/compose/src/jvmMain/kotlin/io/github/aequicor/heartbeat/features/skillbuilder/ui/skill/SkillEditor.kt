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
import androidx.compose.foundation.layout.size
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

private const val DescriptionFieldHeight = 70
private const val PromptFieldHeight = 90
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
    onDone: (Hypothesis, Boolean) -> Unit,
) {
    val existing = input.hypotheses.any { it.id == original.id }
    var draft by remember(original.id) {
        val initial = if (!existing && original.prompt.isEmpty()) original.copy(prompt = input.prompt) else original
        mutableStateOf(initial)
    }
    fun change(next: Hypothesis) {
        draft = next
        onDraftChange(next)
    }
    val attachments = rememberAttachmentEditor(dispatchers, draft.id, draft.attachments) { name, text, _ ->
        change(draft.copy(attachments = draft.attachments + (name to text)))
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize(EditorFraction).background(SkillTokens.Canvas, RoundedCornerShape(Layout.Space))
                .padding(Layout.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = if (existing) draft.name.ifBlank { "Редактирование гипотезы" } else "Новая гипотеза"
                SkillText(title, Modifier.weight(1f), bold = true)
                SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
            }
            if (error != null) SkillText(error)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if (maxWidth < SkillTokens.ApplyMaxWidth) {
                    EditorChat(draft, attachments, ::change, Modifier.fillMaxSize(), input.prompt, before)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                        EditorChat(draft, attachments, ::change, Modifier.weight(1f))
                        val changes = HypothesisChanges(draft, input.prompt, before)
                        if (changes.count > 0) {
                            DiffList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                                draftDiff(changes, input.prompt, draft, before)
                            }
                        }
                    }
                }
            }
            EditorActions(draft, existing, attachments, ::change, { onDone(draft, it) })
        }
        AttachmentDialog(attachments)
    }
}

@Composable
private fun EditorChat(
    draft: Hypothesis,
    attachments: AttachmentInput.Editor,
    onChange: (Hypothesis) -> Unit,
    modifier: Modifier = Modifier,
    baseline: String? = null,
    before: Map<String, String?> = mapOf(),
) {
    var preview by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier.then(rememberAttachmentTransfer(attachments)),
        verticalArrangement = Arrangement.spacedBy(Layout.MessageGap),
    ) {
        item {
            SkillField(draft.name, "Название", { onChange(draft.copy(name = it)) })
            SkillField(draft.description, "Что изменится и зачем?", { onChange(draft.copy(description = it)) },
                height = DescriptionFieldHeight)
            SkillText("Промпт", bold = true)
            SkillField(draft.prompt, "Новый промпт", { onChange(draft.copy(prompt = it)) }, height = PromptFieldHeight)
        }
        items(draft.files.keys.toList(), key = { it }) { path ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkillText(path, Modifier.weight(1f), true)
                SkillIcon(HbIconGlyph.Close, "Убрать из гипотезы") { onChange(draft.copy(files = draft.files - path)) }
            }
            val content = draft.files.getValue(path)
            if (content == null) SkillText("На время проверки мастер удалит файл и восстановит его после оценки.")
            else SkillField(content, "Полный текст файла", {
                onChange(draft.copy(files = draft.files + (path to it)))
            }, height = PromptFieldHeight)
        }
        item { AddConfiguration(draft, onChange) }
        items(draft.conversation) { exchange ->
            SelectionContainer {
                Column {
                    SkillText("Вы", bold = true)
                    SkillMarkdown(exchange.instruction)
                    SkillText("Агент", bold = true)
                    SkillMarkdown(exchange.response)
                }
            }
        }
        item {
            AttachmentList(draft.attachments, attachments, { preview = it }) { name ->
                onChange(draft.copy(attachments = draft.attachments - name))
            }
        }
        if (baseline != null) {
            val changes = HypothesisChanges(draft, baseline, before)
            if (changes.count > 0) item {
                DiffPreview(Arrangement.spacedBy(Layout.MessageGap)) {
                    if (changes.prompt) PromptChanges(baseline, draft.prompt)
                    changes.files.forEach { (path, value) ->
                        key(path) { PromptChanges(before[path], value, path, path in before) }
                    }
                }
            }
        }
    }
    val source = preview
    if (source != null) MarkdownPreview(source) { preview = null }
}

private fun LazyListScope.draftDiff(
    changes: HypothesisChanges,
    baseline: String,
    draft: Hypothesis,
    before: Map<String, String?>,
) {
    if (changes.prompt) item { PromptChanges(baseline, draft.prompt) }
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
