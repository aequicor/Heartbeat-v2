package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.HypothesisPromptPart
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val CharsPerToken = 3
private const val DialogFraction = 0.9f

private data class ComposerTarget(
    val stage: PromptStage,
    val label: String,
    val editorLabel: String,
    val value: String,
)

private fun composerTarget(input: Experiment, stage: PromptStage, part: HypothesisPromptPart?): ComposerTarget {
    val uiStage = if (part == HypothesisPromptPart.Refinement) PromptStage.Refinement else stage
    val value = if (part != null) input.prompts.hypothesis(part) else input.prompts[stage]
    val label = part?.label ?: stage.label
    val editorLabel = if (part != null) part.label else "Промпт · ${stage.label}"
    return ComposerTarget(uiStage, label, editorLabel, value)
}

@Composable
internal fun SkillRoleComposer(
    input: Experiment,
    stage: PromptStage,
    part: HypothesisPromptPart?,
    dispatchers: SkillDispatchers,
    preview: Boolean,
    onTogglePreview: () -> Unit,
    onEdit: (Experiment) -> Unit,
) {
    val variableInk = ru.aequicor.uikit.workspace.AuthoringLayout.current.VariableInk
    val template = composerTarget(input, stage, part)
    val uiStage = template.stage
    val value = template.value
    val message = remember(input, uiStage, preview) {
        if (preview) input.render(uiStage, preview = true) else null
    }
    var source by remember { mutableStateOf<String?>(null) }
    var wide by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = if (editing.text == value) editing else TextFieldValue(value, TextRange(value.length))
    var target by remember { mutableStateOf<Pair<TextRange, IntRect>?>(null) }
    val focus = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(false) }
    fun change(next: TextFieldValue) {
        editing = next
        if (next.text == value) return
        onEdit(input.withInstruction(stage, part, next.text))
    }
    val editor = rememberInstructionFiles(input, uiStage, dispatchers, onEdit)
    PromptSurface(wide, template.label, { wide = false }) {
        PromptFrame(
            preview, wide, message?.text?.length ?: value.length, editor,
            { target = PromptChips(uiStage, value, variableInk).expand(field.selection) to it },
            onTogglePreview, { wide = !wide },
            attachments = {
                InstructionFiles(input, uiStage, editor, dispatchers, { source = it }, onEdit)
            },
        ) { modifier ->
            if (message != null) PromptPreview(message, uiStage, wide, modifier)
            else PromptEditing(
                input, uiStage, template.editorLabel, field, focus, ::change,
                { span, rect -> target = span to rect }, modifier,
            )
        }
        val location = target
        if (location != null) {
            val (range, anchor) = location
            val dismiss = {
                target = null
                refocus = true
            }
            PromptVariableMenu(anchor, input, uiStage, !range.collapsed, dismiss) { token ->
                change(field.insertToken(token, range))
                dismiss()
            }
        }
        if (refocus) LaunchedEffect(focus) {
            withFrameNanos { }
            focus.requestFocus()
            refocus = false
        }
        AttachmentDialog(editor, dispatchers, template.label)
        val text = source
        if (text != null) MarkdownPreview(text) { source = null }
    }
}

@Composable
private fun InstructionFiles(
    input: Experiment,
    stage: PromptStage,
    editor: AttachmentInput.Editor,
    dispatchers: SkillDispatchers,
    onPreview: (String) -> Unit,
    onEdit: (Experiment) -> Unit,
) {
    val store = LocalSkillAttachmentFiles.current
    val details = input.detailsFor(stage)
    val hasAttachments = details.attachments.isNotEmpty() || details.files.isNotEmpty()
    if (!hasAttachments && !editor.reading && editor.error.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = Layout.ChromeInset, vertical = Layout.SmallGap)) {
        AttachmentStatus(editor)
        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            AttachmentChips(details.attachments, onPreview) { name ->
                onEdit(input.withDetails(stage, details.copy(
                    attachments = details.attachments - name,
                    deferred = details.deferred - name,
                )))
            }
            FileAttachmentChips(
                details.files, store, dispatchers,
                onEdit = { editor.edit(it) },
                onRemove = { file ->
                    onEdit(input.withDetails(stage, details.copy(
                        files = details.files.filterNot { it.id == file.id },
                    )))
                },
            )
        }
    }
}

@Composable
private fun PromptSurface(wide: Boolean, label: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val authoringInk = Tokens.current
    val latest by rememberUpdatedState(content)
    val surface = remember { movableContentOf { latest() } }
    if (wide) {
        Dialog(onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize(DialogFraction).background(authoringInk.Canvas, SkillUi.shape)
                .padding(Layout.PaneGap), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillText("Инструкции агентам · $label", bold = true)
                surface()
            }
        }
    } else {
        surface()
    }
}

@Composable
private fun PromptFrame(
    preview: Boolean,
    wide: Boolean,
    length: Int,
    editor: AttachmentInput.Editor,
    onInsert: (IntRect) -> Unit,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
    attachments: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val shape = workspaceShapes.rounded(Tokens.InputsTextInset)
    val frame = rememberAttachmentTransfer(editor).fillMaxWidth().clip(shape).background(authoringInk.Canvas)
        .border(Layout.Stroke, authoringInk.InputsBorder, shape)
    Column(frame) {
        PromptBar(preview, wide, onInsert, onToggle, onExpand)
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.InputsDivider))
        val bounds = when {
            wide -> Modifier.weight(1f)
            preview -> Modifier
            else -> Modifier.heightIn(min = Tokens.PromptBodyHeight, max = Tokens.PromptEditorMaxHeight)
        }
        content(bounds)
        attachments()
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.InputsDivider))
        Row(Modifier.fillMaxWidth().heightIn(min = Tokens.PromptBarHeight)
            .padding(start = Layout.Space, end = Layout.ChromeInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PromptTool("Прикрепить", { editor.select() }) { AttachmentGlyph(it) }
            Spacer(Modifier.weight(1f))
            val estimate = (length + CharsPerToken - 1) / CharsPerToken
            SkillText("≈ $estimate ток.", size = 12, color = authoringInk.PromptMutedText)
        }
    }
}

@Composable
private fun PromptBar(
    preview: Boolean,
    wide: Boolean,
    onInsert: (IntRect) -> Unit,
    onToggle: () -> Unit,
    onExpand: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Layout.Space)) {
        val compact = maxWidth < Tokens.PromptMenuWidth * LocalDensity.current.fontScale
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.PromptBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!preview) InsertVariable(onInsert)
            Spacer(Modifier.weight(1f))
            PromptTool(if (preview) "Редактировать" else "Предпросмотр", onToggle, iconOnly = compact && !preview) {
                HbIcon(if (preview) HbIconGlyph.Edit else HbIconGlyph.Eye, tint = it, size = Layout.Glyph)
            }
            PromptTool(if (wide) "Свернуть редактор" else "Развернуть редактор", onExpand, iconOnly = true) {
                ExpandGlyph(wide, it)
            }
        }
    }
}

@Composable
private fun InsertVariable(onInsert: (IntRect) -> Unit) {
    val authoringInk = Tokens.current
    var anchor by remember { mutableStateOf(IntRect.Zero) }
    val position = Modifier.onGloballyPositioned {
        val rect = it.boundsInWindow()
        anchor = IntRect(
            rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt(),
        )
    }
    PromptTool("Вставить переменную", { onInsert(anchor) }, position, trailing = true) {
        SkillText("{  }", bold = true, size = 13, color = authoringInk.VariableInk)
    }
}

@Composable
private fun ExpandGlyph(wide: Boolean, tint: Color) {
    Canvas(Modifier.size(Tokens.PromptControlSize)) {
        val inset = size.minDimension / 6
        val arm = size.minDimension / 4
        for (x in listOf(1, -1)) for (y in listOf(1, -1)) {
            val edge = if (wide) inset + arm else inset
            val corner = Offset(if (x > 0) edge else size.width - edge, if (y > 0) edge else size.height - edge)
            val delta = if (wide) -arm else arm
            drawLine(tint, corner, corner + Offset(delta * x, 0f), Layout.Stroke.toPx())
            drawLine(tint, corner, corner + Offset(0f, delta * y), Layout.Stroke.toPx())
        }
    }
}

private fun Experiment.withInstruction(stage: PromptStage, part: HypothesisPromptPart?, text: String): Experiment {
    val updated = if (part == null) prompts.with(stage, text) else prompts.withHypothesis(part, text)
    return copy(templates = updated)
}

@Composable
private fun rememberInstructionFiles(
    input: Experiment,
    uiStage: PromptStage,
    dispatchers: SkillDispatchers,
    onEdit: (Experiment) -> Unit,
): AttachmentInput.Editor {
    val details = input.detailsFor(uiStage)
    return rememberAttachmentEditor(
        dispatchers, input.id, allowDeferred = true,
        onAdd = { file ->
            onEdit(input.withDetails(uiStage, details.copy(files = details.files + file)))
        },
        onUpdate = { file ->
            onEdit(input.withDetails(uiStage, details.copy(
                files = details.files.map { if (it.id == file.id) file else it },
            )))
        },
    )
}
