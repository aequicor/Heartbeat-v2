package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.Layout as ComposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.applyThroughSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Continuation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.math.roundToInt

private const val ForwardRotation = 90f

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
    var advanced by rememberSaveable(input.id) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    var taskHeight by remember(input.id) { mutableIntStateOf(0) }
    LaunchedEffect(advanced) {
        if (advanced) scroll.animateScrollTo(taskHeight)
    }
    val ready = !prompt.reading && !expected.reading && editing.prompt.isNotBlank()
    val hasHypotheses = editing.hypotheses.isNotEmpty()
    val action = when {
        !hasHypotheses -> SkillAction.Generate()
        editing.inputsChangedSinceGeneration -> SkillAction.Regenerate
        else -> SkillAction.Navigate(Step.Hypotheses)
    }
    val canLaunch = ready && (action is SkillAction.Navigate || !busy)
    InputPage(
        scroll = scroll,
        actionLabel = if (hasHypotheses) "К гипотезам" else "Сформировать гипотезы",
        onLaunch = { onAction(action) },
        ready = canLaunch,
        continuation = continuation, onResume = onAction,
    ) { wide ->
        Box(Modifier.onSizeChanged { taskHeight = it.height }) {
            TaskInputs(editing, prompt, expected, dispatchers, { preview = it }, ::edit)
        }
        RuleDisclosure("Расширенные настройки", advanced) { advanced = !advanced }
        if (advanced) {
            InputColumns(wide, {
                Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
                    RunSettings(editing, ::edit)
                    TransferSetting(editing, experiments, ::edit)
                    SkillButton(
                        "Параметры агентов", { onAction(SkillAction.OpenSettings) }, enabled = !busy,
                    )
                    if (hasHypotheses) {
                        SkillButton(
                            "Дополнить гипотезы", { onAction(SkillAction.Generate()) }, enabled = canLaunch && !busy,
                        )
                    }
                }
            }) {
                PromptEditors(editing, dispatchers, ::edit, promptLibrary) { stage, name, text ->
                    onAction(SkillAction.SavePromptTemplate(stage, name, text))
                }
            }
        }
    }
    AttachmentDialog(prompt, dispatchers, "Исходный промпт")
    AttachmentDialog(expected, dispatchers, "Ожидаемый результат")
    val text = preview
    if (text != null) MarkdownPreview(text) { preview = null }
}

@Composable
private fun InputPage(
    scroll: ScrollState,
    actionLabel: String,
    onLaunch: () -> Unit,
    ready: Boolean,
    continuation: Continuation?,
    onResume: (SkillAction) -> Unit,
    content: @Composable (Boolean) -> Unit,
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > Tokens.InputsSplit * scale
        val inset = if (maxWidth <= Tokens.InputsCompact) Layout.MessageGap else Tokens.HeaderInset
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).widthIn(max = Tokens.PageMaxWidth).fillMaxWidth()
                    .verticalScroll(scroll).padding(inset),
                verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
            ) {
                content(wide)
            }
            Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(Tokens.InputsDivider))
            Column(
                Modifier.widthIn(max = Tokens.PageMaxWidth).fillMaxWidth()
                    .padding(horizontal = inset, vertical = Tokens.InputsTextInset),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                if (continuation == null) {
                    GenerateButton(actionLabel, ready, onLaunch)
                } else {
                    SkillButton(actionLabel, onLaunch, enabled = ready)
                    GenerateButton(continuation.label, true) { onResume(continuation.action) }
                }
            }
        }
    }
}

/** Remeasure the same two nodes at the breakpoint to retain selection, drafts and focus during resizing. */
@Composable
private fun InputColumns(wide: Boolean, task: @Composable () -> Unit, content: @Composable () -> Unit) {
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
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.heightIn(min = Tokens.RequestTabHeight), contentAlignment = Alignment.CenterStart) {
            BasicText(
                "Задача", Modifier.semantics { heading() },
                style = HbTypography.Label.copy(
                    fontSize = Tokens.HeaderTitleText, fontWeight = FontWeight.SemiBold,
                    lineHeight = Tokens.InputsTextLine, letterSpacing = Tokens.HeaderTitleTracking,
                    color = Tokens.HeaderInk,
                ),
            )
        }
        Spacer(Modifier.height(Layout.ChromeInset))
        Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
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
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.HeaderGap)) {
                InputLabel("Примеры · необязательно")
                SkillField(
                    input.examples,
                    "Что считать хорошим результатом? Какой ошибки нужно избежать?",
                    { onEdit(input.copy(examples = it)) },
                    height = 80,
                )
                SkillText("Исполнитель получит промпт своей версии задачи и исходные вложения.",
                    size = 12, color = Tokens.FieldMuted)
            }
        }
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
    BasicText(title, style = HbTypography.Label.copy(
        fontSize = Tokens.HeaderTitleSize, fontWeight = FontWeight.SemiBold,
        lineHeight = Tokens.ComparisonDetailLine, color = Tokens.InputsLabel,
    ))
}

@Composable
private fun GenerateButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val surface = when {
        !enabled -> Tokens.DisabledAction
        hover -> Tokens.ActionHover
        else -> Tokens.InputsAction
    }
    val shape = RoundedCornerShape(Tokens.ComposerRadius)
    Row(
        Modifier.clip(shape).background(surface)
            .then(if (focus) Modifier.border(Layout.FrameStroke, Tokens.InputsFocus, shape) else Modifier)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = Tokens.InputsButtonHeight).padding(horizontal = Layout.PaneGap),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = HbTypography.Label.copy(
            color = Tokens.OnAction, fontWeight = FontWeight.Medium, fontSize = Tokens.HeaderTitleSize,
        ))
        HbIcon(HbIconGlyph.ArrowUp, Modifier.rotate(ForwardRotation), Tokens.OnAction, Layout.Glyph)
    }
}
