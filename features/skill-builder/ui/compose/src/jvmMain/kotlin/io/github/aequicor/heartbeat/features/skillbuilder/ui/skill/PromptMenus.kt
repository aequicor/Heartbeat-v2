package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun PromptTemplatesMenu(
    stage: PromptStage,
    saved: Map<String, String>,
    defaultText: String,
    onClose: () -> Unit,
    onPick: (String) -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    SkillDialog("Шаблоны · ${stage.label}", onClose) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillField(name, "Имя шаблона", { name = it }, Modifier.weight(1f))
            SkillButton(
                if (name.trim() in saved) "Перезаписать" else "Сохранить",
                {
                    onSave(name.trim())
                    onClose()
                },
                primary = true, enabled = name.isNotBlank(),
            )
        }
        saved.toSortedMap().forEach { (label, template) ->
            SkillButton(label, {
                onPick(template)
                onClose()
            }, Modifier.fillMaxWidth())
        }
        SkillButton("Восстановить стандартный промпт", {
            onPick(defaultText)
            onClose()
        })
    }
}

@Composable
internal fun PromptVariableMenu(
    anchor: IntRect,
    input: Experiment,
    stage: PromptStage,
    replacing: Boolean,
    onClose: () -> Unit,
    onPick: (String) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val shape = workspaceShapes.rounded(Tokens.InputsTextInset)
    val title = if (replacing) "Заменить переменную" else "Вставить переменную"
    Popup(
        popupPositionProvider = rememberVariablePosition(anchor),
        onDismissRequest = onClose,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true),
    ) {
        Column(
            Modifier.width(Tokens.PromptMenuWidth).heightIn(max = Tokens.PromptMenuHeight)
                .padding(Layout.ChromeInset).shadow(Tokens.RequestsShadow, shape)
                .background(authoringInk.Canvas, shape).border(Layout.Stroke, authoringInk.InputsBorder, shape)
                .semantics { paneTitle = title }
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        onClose()
                        true
                    } else false
                }.padding(Layout.ControlGap),
            verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            VariableSearch(input, stage, onPick, Modifier.weight(1f, fill = false))
            if (replacing) SkillButton("Удалить переменную", { onPick("") }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun VariableSearch(
    input: Experiment,
    stage: PromptStage,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    var query by remember(stage) { mutableStateOf("") }
    var current by remember(query) { mutableIntStateOf(-1) }
    val focus = remember { FocusRequester() }
    val matches = remember(stage, query) {
        stage.variables.filter { (key, label) ->
            val hidden = stage == PromptStage.Evaluation &&
                key in setOf("run.prompt", "run.repeat", "execution.response", "diagnostic", "hypothesis")
            !hidden && "$label \${$key}".contains(query.trim(), ignoreCase = true)
        }.toList()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        SkillField(
            query, "Найти переменную", { query = it },
            Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || matches.isEmpty()) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionDown -> current = (current + 1) % matches.size
                    Key.DirectionUp -> current = if (current <= 0) matches.lastIndex else current - 1
                    Key.Enter, Key.NumPadEnter -> onPick("\${${matches[current.coerceAtLeast(0)].first}}")
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        )
        SideEffect { focus.requestFocus() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (matches.isEmpty()) {
                SkillText("Переменных не найдено", Modifier.padding(Layout.ChromeInset),
                    color = authoringInk.InputsMuted)
            }
            matches.forEachIndexed { index, (name, label) ->
                VariableOption(input, stage, name, label, current == index) { onPick("\${$name}") }
            }
        }
    }
}

@Composable
private fun VariableOption(
    input: Experiment,
    stage: PromptStage,
    name: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) requester.bringIntoView() }
    val token = "\${$name}"
    val hint = if (hovered || focused) {
        remember(input, stage, name) { input.previewVariable(stage, name).take(PreviewLimit) }
    } else label
    val active = hovered || focused || selected
    HbTooltip(hint, enabled = hovered || focused) {
        Column(
            Modifier.fillMaxWidth().bringIntoViewRequester(requester).clip(SkillUi.shape)
                .background(if (active) authoringInk.PromptTabFill else authoringInk.Canvas)
                .then(if (focused) Modifier.border(Layout.Stroke, authoringInk.InputsFocus,
                    SkillUi.shape) else Modifier)
                .clickable(source, null, role = Role.Button, onClick = onClick)
                .padding(horizontal = Layout.ChromeInset, vertical = Layout.ControlGap),
        ) {
            SkillText(label, bold = true, size = 13, color = authoringInk.InputsInk)
            SkillText(token, size = 12, color = authoringInk.PromptMutedText)
        }
    }
}

private const val PreviewLimit = 200
