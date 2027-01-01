package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val MinCount = 1
private const val DefaultMaxCount = 10
private const val UpAngle = 180f

@Composable
internal fun SkillCount(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    maxCount: Int = DefaultMaxCount,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        InputLabel(label)
        val height = Tokens.InputsCountHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
        SkillCountField(label, value, onValueChange, Modifier.fillMaxWidth().height(height), maxCount)
    }
}

@Composable
internal fun SkillCountField(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    maxCount: Int = DefaultMaxCount,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val stroke = if (focused) authoringInk.InputsFocus else authoringInk.InputsBorder
    val shape = workspaceShapes.rounded(Tokens.InputsCountRadius)
    Row(
        modifier.hoverable(source).background(authoringInk.Canvas, shape)
            .border(Layout.Stroke, stroke, shape)
            .padding(start = Tokens.InputsTextInset, end = Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CountInput(label, value, source, onValueChange, maxCount, Modifier.weight(1f))
        Column(Modifier.fillMaxHeight().padding(vertical = Layout.Stroke)) {
            CountArrow("Увеличить: $label", true, value < maxCount, focused || hovered,
                { onValueChange(value + 1) }, Modifier.weight(1f))
            CountArrow("Уменьшить: $label", false, value > MinCount, focused || hovered,
                { onValueChange(value - 1) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CountInput(
    label: String,
    value: Int,
    source: MutableInteractionSource,
    onValueChange: (Int) -> Unit,
    maxCount: Int,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val focus = LocalFocusManager.current
    var cleared by remember(value) { mutableStateOf(false) }
    AuroraEditor(
        value = if (cleared) "" else value.toString(),
        onValueChange = { candidate ->
            cleared = candidate.isBlank()
            val next = candidate.trim().toIntOrNull()?.coerceIn(MinCount, maxCount)
            if (next != null && next != value) onValueChange(next)
        },
        modifier = modifier.skillFocus().semantics { contentDescription = label }
            .onFocusChanged { if (!it.isFocused) cleared = false }
            .onPreviewKeyEvent { key -> countKey(key, value, maxCount, onValueChange) { focus.clearFocus() } },
        textStyle = HbTypography.Body.copy(
            color = authoringInk.InputsInk,
            fontSize = Tokens.BodySize,
            lineHeight = Tokens.BodyLineHeight,
            fontFeatureSettings = "tnum",
            textAlign = TextAlign.Start,
        ),
        interactionSource = source,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}

private fun countKey(
    key: KeyEvent,
    value: Int,
    maxCount: Int,
    onValueChange: (Int) -> Unit,
    onDone: () -> Unit,
): Boolean {
    if (key.type != KeyEventType.KeyDown) return false
    val next = when (key.key) {
        Key.DirectionUp -> value + 1
        Key.DirectionDown -> value - 1
        Key.Enter, Key.Escape -> { onDone(); value }
        else -> null
    }
    if (next != null && next != value && next in MinCount..maxCount) onValueChange(next)
    return next != null
}

@Composable
private fun CountArrow(
    label: String,
    up: Boolean,
    enabled: Boolean,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Tokens.ChoiceRadius)
    val color = if (enabled && (hovered || focused)) authoringInk.SelectionSurface else authoringInk.Canvas
    Box(
        modifier.width(Layout.DocumentListIndent).skillFocus().clip(shape).background(color)
            .semantics { contentDescription = label }
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (visible || hovered || focused) HbIcon(
            HbIconGlyph.ChevronDown,
            Modifier.rotate(if (up) UpAngle else 0f),
            tint = if (enabled) authoringInk.MatrixInk else authoringInk.OnDisabledAction,
            size = Layout.MessageMenuChevron,
        )
    }
}
