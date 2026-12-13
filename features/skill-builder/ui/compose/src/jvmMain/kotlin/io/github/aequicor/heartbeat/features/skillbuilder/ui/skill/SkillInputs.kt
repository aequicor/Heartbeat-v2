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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.Layout as ComposeLayout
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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.math.roundToInt

private const val ForwardRotation = 90f

@Composable
internal fun SkillInputs(
    input: Experiment,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    promptLibrary: Map<PromptStage, Map<String, String>> = mapOf(),
) {
    var editing by remember(input.id) { mutableStateOf(input) }
    var preview by remember(input.id) { mutableStateOf<String?>(null) }
    SideEffect(input.revision) {
        if (input.revision >= editing.revision) editing = input
    }
    fun edit(next: Experiment) {
        val saved = if (next.templates == null) next.copy(templates = editing.prompts) else next
        editing = saved.copy(revision = next.revision + 1)
        onAction(SkillAction.Edit(saved))
    }
    val prompt = rememberAttachmentEditor(
        dispatchers, input.id, editing.promptDetails.attachments, allowDeferred = true,
    ) { name, content, deferred ->
        edit(editing.withPromptDetails(editing.promptDetails.add(name, content, deferred)))
    }
    val expected = rememberAttachmentEditor(
        dispatchers, input.id, editing.expectedDetails.attachments, allowDeferred = true,
    ) { name, content, deferred ->
        edit(editing.copy(expectedDetails = editing.expectedDetails.add(name, content, deferred)))
    }
    InputPage(editing, prompt.reading || expected.reading, onAction, {
        TaskInputs(editing, prompt, expected, { preview = it }, ::edit)
    }) {
        PromptEditors(editing, dispatchers, ::edit, promptLibrary) { stage, name, text ->
            onAction(SkillAction.SavePromptTemplate(stage, name, text))
        }
    }
    AttachmentDialog(prompt, "Исходный промпт")
    AttachmentDialog(expected, "Ожидаемый результат")
    val text = preview
    if (text != null) MarkdownPreview(text) { preview = null }
}

@Composable
private fun InputPage(
    input: Experiment,
    reading: Boolean,
    onAction: (SkillAction) -> Unit,
    task: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val atLimit = input.remainingGeneration == 0
    val label = if (atLimit) "К гипотезам" else "Сформировать гипотезы"
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > Tokens.InputsSplit * scale
        val inset = if (maxWidth <= Tokens.InputsCompact) Layout.MessageGap else Tokens.HeaderInset
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(inset),
            ) {
                InputColumns(wide, task, content)
            }
            Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(Tokens.InputsDivider))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = inset, vertical = Tokens.InputsTextInset),
                horizontalArrangement = Arrangement.End,
            ) {
                GenerateButton(label, enabled = !reading && input.prompt.isNotBlank()) {
                    onAction(if (atLimit) SkillAction.Navigate(Step.Hypotheses) else SkillAction.Generate())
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
                { onEdit(input.copy(prompt = it)) },
            )
            TaskField(
                "Ожидаемый результат", "Как проверить, что задача выполнена?", input.expected,
                Tokens.InputsExpectedHeight, expected, input.expectedDetails, onPreview,
                { name -> onEdit(input.copy(expectedDetails = input.expectedDetails.remove(name))) },
                { onEdit(input.copy(expected = it)) },
            )
            RunSettings(input, onEdit)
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
    onChange: (String) -> Unit,
) {
    Column(
        rememberAttachmentTransfer(editor).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
    ) {
        InputLabel(title)
        SkillComposer(title, hint, value, height, editor.reading, onChange, { editor.select() }, { onPreview(value) }) {
            if (details.attachments.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = Layout.ChromeInset, vertical = Layout.SmallGap)) {
                    AttachmentChips(details.attachments, onPreview, onRemove)
                }
            }
            AttachmentStatus(editor)
        }
    }
}

private fun Experiment.Details.add(name: String, content: String, defer: Boolean): Experiment.Details =
    copy(attachments = attachments + (name to content), deferred = if (defer) deferred + name else deferred - name)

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
