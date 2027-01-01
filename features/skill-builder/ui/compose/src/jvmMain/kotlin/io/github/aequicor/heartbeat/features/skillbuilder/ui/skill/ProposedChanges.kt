package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun ProposedChanges(
    draft: Hypothesis,
    input: Experiment,
    before: Map<String, String?>,
    working: Boolean,
    onChange: (Hypothesis) -> Unit,
    proposal: Hypothesis?,
    nextRun: Boolean,
    onConfirm: () -> Unit,
    canConfirm: Boolean,
    revision: Hypothesis? = null,
) {
    val confirmed = input.hypotheses.firstOrNull { it.id == draft.id }
    val existing = confirmed != null
    var editing by remember(draft.id, draft.conversation) { mutableStateOf(!existing && draft.files.isEmpty()) }
    val revising = revision != null
    val reference = revision ?: confirmed?.takeIf { nextRun }
    val shown = proposal ?: draft
    val base = if (proposal != null) draft else reference
    val previous = before + base?.files.orEmpty()
    val changes = HypothesisChanges(
        shown, previous, base?.prompt ?: input.prompt, base?.description ?: shown.description, base?.name ?: shown.name,
    )
    val removed = base?.files.orEmpty().keys - shown.files.keys
    val showCurrent = proposal == null && reference != null && changes.count + removed.size == 0
    Column(
        Modifier.fillMaxSize().padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        ChangesHeader(
            proposal != null, showCurrent, changes.count + removed.size, existing, editing, working,
            onToggle = { editing = !editing },
        )
        val canEdit = editing && !working && !nextRun
        if (canEdit && proposal == null) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.MessageGap)) {
                editableFields(draft, input.throughRepeatLimit, onChange)
            }
        } else {
            DiffList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                describeChanges(shown, reference?.takeIf { showCurrent }, changes, removed, previous)
            }
        }
        SkillComparisonDivider()
        ConfirmChanges(
            proposal != null, showCurrent, nextRun, existing, draft.id in input.drafts, canConfirm, onConfirm,
            revising,
        )
    }
}

@Composable
private fun ChangesHeader(
    hasProposal: Boolean,
    showCurrent: Boolean,
    count: Int,
    existing: Boolean,
    editing: Boolean,
    working: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        val title = when {
            hasProposal -> "Предложение агента · $count"
            showCurrent -> "Сохранённая гипотеза"
            else -> "Изменения · $count"
        }
        SkillText(title, Modifier.weight(1f), bold = true)
        if (!existing && !hasProposal) {
            SkillButton(if (editing) "Показать изменения" else "Редактировать", onToggle,
                enabled = !working)
        }
    }
}

private fun LazyListScope.describeChanges(
    shown: Hypothesis,
    reference: Hypothesis?,
    changes: HypothesisChanges,
    removed: Set<String>,
    previous: Map<String, String?>,
) {
    if (shown.name.isNotBlank()) item { SkillText(shown.name, bold = true) }
    if (shown.description.isNotBlank()) item { SkillMarkdown(shown.description) }
    if (reference != null) {
        item {
            SkillText("Промпт исполнителя", bold = true)
            SkillMarkdown(reference.prompt)
        }
        items(reference.files.keys.toList()) { path ->
            SkillText(path, bold = true)
            SkillCode(reference.files[path] ?: "Удаление файла")
        }
    } else if (changes.count == 0 && removed.isEmpty()) item {
        SkillText("Промпт и файлы не изменены.", color = Colors.current.Muted)
    }
    draftDiff(changes, previous)
    items(removed.toList()) { path -> SkillText("Правка файла $path исключена из гипотезы.") }
}

@Composable
private fun ConfirmChanges(
    hasProposal: Boolean,
    showCurrent: Boolean,
    nextRun: Boolean,
    existing: Boolean,
    hasDraft: Boolean,
    canConfirm: Boolean,
    onConfirm: () -> Unit,
    revising: Boolean,
) {
    val workspaceInk = Colors.current
    if (hasProposal) {
        SkillText("Предложение агента ожидает подтверждения", color = workspaceInk.Muted, size = 12)
        SkillButton("Ожидает подтверждения", onConfirm, Modifier.fillMaxWidth(), primary = false, enabled = false)
    } else {
        val note = when {
            revising && !canConfirm -> "Для перезапуска измените промпт или файлы гипотезы."
            revising -> "Новая версия начнёт с первого повтора. Остальная очередь сохранится."
            showCurrent && !canConfirm -> "Здесь появятся предложения агента."
            nextRun -> "Подтверждение не изменит текущую серию."
            !existing || hasDraft -> "Черновик сохраняется автоматически"
            else -> "Сохранённая версия"
        }
        SkillText(note, color = workspaceInk.Muted, size = 12)
        val label = confirmLabel(revising, nextRun, existing)
        SkillButton(label, onConfirm, Modifier.fillMaxWidth(), primary = true, enabled = canConfirm)
    }
}

private fun confirmLabel(revising: Boolean, nextRun: Boolean, existing: Boolean): String = when {
    revising -> "Сохранить и перезапустить"
    nextRun -> "Сохранить для следующего запуска"
    existing -> "Сохранить"
    else -> "Добавить гипотезу"
}
