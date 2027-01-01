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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private val EmptyFieldTools: @Composable () -> Unit = {}
private const val FieldContentInset = 20
private const val FieldToolsInset = 50
private const val DialogWidthFraction = 0.88f
private const val DialogTitleSize = 17

@Composable
internal fun SkillText(
    text: String,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    size: Int = 14,
    color: Color = ink,
) {
    AuroraText(text, modifier, style = HbTypography.Label.copy(
        color = color, fontSize = size.sp, lineHeight = (size + 5).sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    ))
}

@Composable
internal fun SkillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val workspaceInk = Colors.current
    val authoringInk = SkillTokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    val color = when {
        !enabled && primary -> authoringInk.DisabledAction
        primary && hovered -> authoringInk.ActionHover
        primary -> authoringInk.Action
        enabled && hovered -> line
        else -> surface
    }
    Box(
        modifier.skillFocus().heightIn(min = SkillTokens.ActionHeight).clip(shape).background(color)
            .then(if (focused) Modifier.border(Layout.FrameStroke, workspaceInk.Muted, shape) else Modifier)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SkillTokens.ActionHorizontalInset, vertical = Layout.ControlGap),
        contentAlignment = Alignment.Center,
    ) {
        SkillText(text, size = 13, color = skillButtonTextColor(primary, enabled))
    }
}

@Composable
@ReadOnlyComposable
private fun skillButtonTextColor(primary: Boolean, enabled: Boolean): Color = when {
    primary && !enabled -> SkillTokens.current.OnDisabledAction
    primary -> SkillTokens.current.OnAction
    enabled -> ink
    else -> Colors.current.Muted
}

@Composable
internal fun SkillIcon(icon: HbIconGlyph, label: String, onClick: () -> Unit) {
    val authoringInk = SkillTokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    HbTooltip(label) {
        Box(
            Modifier.skillFocus().size(SkillTokens.IconTarget).clip(shape)
                .background(if (hover) authoringInk.SelectionSurface else Color.Transparent)
                .then(if (focus) Modifier.border(Layout.Stroke, authoringInk.FieldMuted, shape) else Modifier)
                .semantics { contentDescription = label }
                .clickable(source, null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(icon, tint = ink, size = Layout.PaneGap)
        }
    }
}

@Composable
internal fun SkillField(
    value: String,
    hint: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Int = 36,
    enabled: Boolean = true,
    tools: (@Composable () -> Unit)? = EmptyFieldTools,
) {
    val workspaceInk = Colors.current
    val authoringInk = SkillTokens.current
    val source = remember { MutableInteractionSource() }
    val focused = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    Column(
        modifier.fillMaxWidth().border(Layout.Stroke, if (focused) ink else authoringInk.FieldOutline, shape)
            .padding(Layout.ChromeInset),
    ) {
        AuroraEditor(
            value, onValueChange,
            Modifier.skillFocus().fillMaxWidth().heightIn(
                min = (height - if (tools == null || tools === EmptyFieldTools) FieldContentInset else FieldToolsInset)
                    .coerceAtLeast(FieldContentInset).dp,
                max = SkillTokens.FieldMaxHeight,
            ).semantics { contentDescription = hint },
            singleLine = height <= 40, enabled = enabled, interactionSource = source,
            textStyle = HbTypography.Body.copy(
                color = ink, fontSize = SkillTokens.BodySize, lineHeight = SkillTokens.BodyLineHeight,
            ),
            decorationBox = { field ->
                Box {
                    if (value.isEmpty()) SkillText(hint, color = workspaceInk.Muted)
                    field()
                }
            },
        )
        tools?.invoke()
    }
}

@Composable
internal fun SkillDialog(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = SkillTokens.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = SkillTokens.DialogMaxWidth).fillMaxWidth(DialogWidthFraction)
                .heightIn(max = SkillTokens.DialogMaxHeight)
                .background(authoringInk.Canvas, workspaceShapes.rounded(SkillTokens.DialogRadius))
                .padding(SkillTokens.DialogInset)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Layout.MessageGap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkillText(title, Modifier.weight(1f), true, DialogTitleSize)
                SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
            }
            content()
        }
    }
}

@Composable
internal fun FloatingSkillPage(
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    FloatingSkillLayer(footer) {
        val inset = SkillTokens.PageInset
        Box(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(
                inset, inset, inset,
                LocalSkillFooterHeight.current + SkillTokens.PageBottomInset - SkillTokens.FooterHeight,
            ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = SkillTokens.PageMaxWidth).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
                content = content,
            )
        }
    }
}

@Composable
internal fun FloatingSkillLayer(footer: @Composable () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    var footerHeight by remember { mutableStateOf(SkillTokens.FooterHeight) }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSkillFooterHeight provides footerHeight) {
            content()
        }
        val gap = (SkillTokens.FooterHeight - SkillTokens.FloatingActionHeight) / 2
        Box(
            Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = Layout.DesktopWorkContentInset, vertical = gap)
                .onSizeChanged {
                    val height = with(density) { it.height.toDp() }
                    footerHeight = if (it.height == 0) height else height + gap * 2
                },
        ) {
            footer()
        }
    }
}

@Composable
internal fun SkillFloatingButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = SkillTokens.current
    val pill = workspaceShapes.rounded(SkillTokens.FloatingActionRadius)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused = source.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    val color = when {
        !primary && hovered -> authoringInk.Outline
        !primary -> authoringInk.ControlSurface
        !enabled -> authoringInk.DisabledAction
        hovered -> authoringInk.ActionHover
        else -> authoringInk.Action
    }
    Box(
        modifier.height(SkillTokens.FloatingActionHeight)
            .widthIn(min = SkillTokens.FloatingActionMinWidth)
            .shadow(SkillTokens.FloatingActionShadow, pill)
            .clip(pill).background(color, pill)
            .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.FieldMuted, pill) else Modifier)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Layout.ChromeInset),
        contentAlignment = Alignment.Center,
    ) {
        AuroraText(
            label,
            style = HbTypography.Label.copy(
                color = if (primary && !enabled) authoringInk.OnDisabledAction else if (primary) authoringInk.OnAction
                    else authoringInk.MatrixInk,
                fontSize = SkillTokens.HeaderTitleSize,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

@Composable
internal fun WizardActions(
    addLabel: String?,
    generateLabel: String?,
    nextLabel: String,
    canProceed: Boolean,
    canGenerate: Boolean,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onGenerate: () -> Unit,
    onNext: () -> Unit,
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = addLabel != null && maxWidth < SkillTokens.QueueStacked * scale
        val actions: @Composable () -> Unit = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (addLabel != null) {
                    SkillFloatingButton(addLabel, onAdd, Modifier.weight(1f, fill = false), primary = false)
                }
                if (generateLabel != null) {
                    SkillFloatingButton(
                        generateLabel, onGenerate, Modifier.weight(1f, fill = false),
                        enabled = canGenerate, primary = false,
                    )
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            if (stacked) actions()
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkillFloatingButton("Назад", onBack,
                    Modifier.widthIn(max = SkillTokens.QueueBackWidth), primary = false)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (!stacked) actions()
                }
                SkillFloatingButton(nextLabel, onNext, enabled = canProceed)
            }
        }
    }
}
