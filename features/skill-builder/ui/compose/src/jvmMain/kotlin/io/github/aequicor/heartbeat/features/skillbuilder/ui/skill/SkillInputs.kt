package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout as ComposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Continuation
import kotlin.math.roundToInt
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun SkillInputs(
    input: Experiment,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    busy: Boolean,
    promptLibrary: Map<PromptStage, Map<String, String>> = mapOf(),
    continuation: Continuation? = null,
    experiments: List<Experiment> = listOf(),
) {
    var editing by remember(input.id) { mutableStateOf(input) }
    var preview by remember(input.id) { mutableStateOf<String?>(null) }
    SideEffect(input.revision) {
        if (input.revision >= editing.revision) editing = input
    }

    fun edit(next: Experiment) {
        val saved = if (next.templates == null) next.copy(templates = editing.prompts) else next
        editing = saved.copy(revision = next.revision + 1).applyThroughSettings(editing)
        onAction(SkillAction.Edit(saved))
    }
    val prompt = rememberAttachmentEditor(
        dispatchers, input.id, allowDeferred = true,
        onAdd = { file -> edit(editing.withPromptDetails(editing.promptDetails.addFile(file))) },
        onUpdate = { file -> edit(editing.withPromptDetails(editing.promptDetails.updateFile(file))) },
    )
    val expected = rememberAttachmentEditor(
        dispatchers, input.id, allowDeferred = true,
        onAdd = { file -> edit(editing.copy(expectedDetails = editing.expectedDetails.addFile(file))) },
        onUpdate = { file -> edit(editing.copy(expectedDetails = editing.expectedDetails.updateFile(file))) },
    )
    var confirmReplacement by remember(input.id) { mutableStateOf(false) }
    val ready = !prompt.reading && !expected.reading && editing.prompt.isNotBlank()
    val action = editing.hypothesesAction()
    val canLaunch = ready && (action is SkillAction.Navigate || !busy)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > Tokens.InputsSplit * scale
        FloatingSkillPage(footer = {
            InputActions(
                action.hypothesesLabel(), canLaunch, continuation,
                onResume = { continuation?.let { onAction(it.action) } },
            ) {
                if (action == SkillAction.Regenerate) confirmReplacement = true else onAction(action)
            }
        }) {
            InputColumns(wide, {
                TaskInputs(editing, prompt, expected, dispatchers, { preview = it }, ::edit)
            }) {
                SeriesSettings(editing, busy, canLaunch && !busy, experiments, ::edit, onAction)
            }
            PromptEditors(editing, dispatchers, ::edit, promptLibrary) { stage, name, text ->
                onAction(SkillAction.SavePromptTemplate(stage, name, text))
            }
        }
    }
    if (confirmReplacement) {
        SkillDialog("Заменить гипотезы?", { confirmReplacement = false }) {
            SkillText("Агент заменит текущий набор гипотез, включая добавленные вручную.")
            SkillButton("Заменить", {
                confirmReplacement = false
                onAction(SkillAction.Regenerate)
            }, primary = true, enabled = canLaunch && action == SkillAction.Regenerate)
            SkillButton("Отмена", { confirmReplacement = false })
        }
    }
    AttachmentDialog(prompt, dispatchers, "Исходный промпт")
    AttachmentDialog(expected, dispatchers, "Ожидаемый результат")
    val text = preview
    if (text != null) MarkdownPreview(text) { preview = null }
}

private fun SkillAction.hypothesesLabel(): String = when (this) {
    is SkillAction.Generate -> "Сформировать гипотезы"
    SkillAction.Regenerate -> "Заменить гипотезы"
    else -> "К гипотезам"
}

@Composable
private fun InputActions(
    label: String,
    enabled: Boolean,
    continuation: Continuation?,
    onResume: () -> Unit,
    onLaunch: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        SkillFloatingButton(label, onLaunch, enabled = enabled, primary = continuation == null)
        if (continuation != null) {
            SkillFloatingButton(continuation.label, onResume)
        }
    }
}

/** Remeasure the same two nodes at the breakpoint to retain selection, drafts and focus during resizing. */
@Composable
internal fun InputColumns(wide: Boolean, task: @Composable () -> Unit, content: @Composable () -> Unit) {
    ComposeLayout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box(Modifier.fillMaxWidth()) { task() }
            Box(Modifier.fillMaxWidth()) { content() }
        },
    ) { children, constraints ->
        val width = constraints.maxWidth
        val gap = if (wide) Tokens.InputsColumnGap.roundToPx() else Layout.DesktopWorkContentInset.roundToPx()
        val left = if (wide) ((width - gap) * Tokens.InputsTaskShare).roundToInt() else width
        val right = if (wide) width - left - gap else width
        val fields = children.first().measure(Constraints.fixedWidth(left))
        val prompts = children.last().measure(Constraints.fixedWidth(right))
        val height = if (wide) maxOf(fields.height, prompts.height) else fields.height + gap + prompts.height
        layout(width, height) {
            fields.placeRelative(0, 0)
            if (wide) prompts.placeRelative(left + gap, 0) else prompts.placeRelative(0, fields.height + gap)
        }
    }
}

@Composable
private fun TaskInputs(
    input: Experiment,
    prompt: AttachmentInput.Editor,
    expected: AttachmentInput.Editor,
    dispatchers: SkillDispatchers,
    onPreview: (String) -> Unit,
    onEdit: (Experiment) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
        TaskField(
            "Исходный промпт", "Что должен сделать агент?", input.prompt,
            Tokens.InputsPromptHeight, prompt, input.promptDetails, onPreview,
            { name -> onEdit(input.withPromptDetails(input.promptDetails.remove(name))) },
            dispatchers,
            { file -> onEdit(input.withPromptDetails(input.promptDetails.removeFile(file.id))) },
            { onEdit(input.copy(prompt = it)) },
        )
        TaskField(
            "Ожидаемый результат", "Как проверить, что задача выполнена?", input.expected,
            Tokens.InputsExpectedHeight, expected, input.expectedDetails, onPreview,
            { name -> onEdit(input.copy(expectedDetails = input.expectedDetails.remove(name))) },
            dispatchers,
            { file -> onEdit(input.copy(expectedDetails = input.expectedDetails.removeFile(file.id))) },
            { onEdit(input.copy(expected = it)) },
        )
        InstructionsInput(input.id, input.instructions) { onEdit(input.copy(instructions = it)) }
    }
}

@Composable
private fun TaskField(
    title: String,
    hint: String,
    value: String,
    height: Dp,
    editor: AttachmentInput.Editor,
    details: Experiment.Details,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
    dispatchers: SkillDispatchers,
    onRemoveFile: (PromptAttachment) -> Unit,
    onChange: (String) -> Unit,
) {
    val store = LocalSkillAttachmentFiles.current
    Column(
        rememberAttachmentTransfer(editor).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
    ) {
        InputLabel(title)
        SkillComposer(title, hint, value, height, editor.reading, onChange, { editor.select() }, { onPreview(value) }) {
            if (details.attachments.isNotEmpty() || details.files.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = Layout.ChromeInset, vertical = Layout.SmallGap)) {
                    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                        if (details.attachments.isNotEmpty()) {
                            AttachmentChips(details.attachments, onPreview, onRemove)
                        }
                        FileAttachmentChips(
                            details.files, store, dispatchers,
                            onEdit = { editor.edit(it) },
                            onRemove = onRemoveFile,
                        )
                    }
                }
            }
            AttachmentStatus(editor)
        }
    }
}

private fun Experiment.Details.addFile(file: PromptAttachment): Experiment.Details =
    copy(files = files + file)

private fun Experiment.Details.updateFile(file: PromptAttachment): Experiment.Details =
    copy(files = files.map { if (it.id == file.id) file else it })

private fun Experiment.Details.removeFile(id: String): Experiment.Details =
    copy(files = files.filterNot { it.id == id })

private fun Experiment.Details.remove(name: String): Experiment.Details =
    copy(attachments = attachments - name, deferred = deferred - name)

@Composable
internal fun InputLabel(title: String) {
    val authoringInk = Tokens.current
    AuroraText(title, style = HbTypography.Label.copy(
        fontSize = Tokens.HeaderTitleSize, fontWeight = FontWeight.SemiBold,
        lineHeight = Tokens.ComparisonDetailLine, color = authoringInk.InputsLabel,
    ))
}
