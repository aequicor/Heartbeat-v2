package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface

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
    BasicText(text, modifier, style = HbTypography.Label.copy(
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
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val color = when {
        !enabled && primary -> SkillTokens.DisabledAction
        primary && hovered -> SkillTokens.ActionHover
        primary -> ink
        enabled && hovered -> line
        else -> surface
    }
    Box(
        modifier.skillFocus().heightIn(min = SkillTokens.ActionHeight).clip(shape).background(color)
            .then(if (focused) Modifier.border(Layout.FrameStroke, Colors.Muted, shape) else Modifier)
            .clickable(source, LocalIndication.current, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SkillTokens.ActionHorizontalInset, vertical = Layout.ControlGap),
        contentAlignment = Alignment.Center,
    ) {
        SkillText(text, size = 13, color = if (primary) SkillTokens.OnAction else if (enabled) ink else Colors.Muted)
    }
}

@Composable
internal fun SkillIcon(icon: HbIconGlyph, label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    HbTooltip(label) {
        Box(
            Modifier.skillFocus().size(SkillTokens.IconTarget).clip(shape)
                .background(if (hover) SkillTokens.SelectionSurface else Color.Transparent)
                .then(if (focus) Modifier.border(Layout.Stroke, SkillTokens.FieldMuted, shape) else Modifier)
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
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(
        modifier.fillMaxWidth().border(Layout.Stroke, if (focused) ink else SkillTokens.FieldOutline, shape)
            .padding(Layout.ChromeInset),
    ) {
        BasicTextField(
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
                    if (value.isEmpty()) SkillText(hint, color = Colors.Muted)
                    field()
                }
            },
        )
        tools?.invoke()
    }
}

@Composable
internal fun SkillDialog(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = SkillTokens.DialogMaxWidth).fillMaxWidth(DialogWidthFraction)
                .heightIn(max = SkillTokens.DialogMaxHeight)
                .background(SkillTokens.Canvas, RoundedCornerShape(SkillTokens.DialogRadius))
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
internal fun SkillPage(
    onBack: (() -> Unit)?,
    label: String,
    enabled: Boolean,
    onProceed: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageBottomInset),
            contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = SkillTokens.PageMaxWidth).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
            ) {
                content()
            }
        }
        FooterClearance()
        val bottomInset = (SkillTokens.FooterHeight - SkillTokens.FloatingActionHeight) / 2
        val placement = Modifier.padding(horizontal = Layout.DesktopWorkContentInset, vertical = bottomInset)
        if (onBack != null) {
            SkillFloatingButton("←  Назад", onBack,
                Modifier.align(Alignment.BottomStart).then(placement).widthIn(max = SkillTokens.QueueBackWidth),
                primary = false)
        }
        val width = if (onBack == null) SkillTokens.PrimaryWidth else SkillTokens.FloatingActionMinWidth
        SkillFloatingButton(label, onProceed, Modifier.align(Alignment.BottomEnd).then(placement).widthIn(min = width),
            enabled = enabled)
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
    val pill = RoundedCornerShape(SkillTokens.FloatingActionRadius)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val color = when {
        !primary && hovered -> SkillTokens.Outline
        !primary -> SkillTokens.ControlSurface
        !enabled -> SkillTokens.DisabledAction
        hovered -> SkillTokens.ActionHover
        else -> SkillTokens.MatrixMarker
    }
    Box(
        modifier.height(SkillTokens.FloatingActionHeight)
            .widthIn(min = SkillTokens.FloatingActionMinWidth)
            .shadow(SkillTokens.FloatingActionShadow, pill)
            .clip(pill).background(color, pill)
            .then(if (focused) Modifier.border(Layout.FrameStroke, SkillTokens.FieldMuted, pill) else Modifier)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Layout.ChromeInset),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            label,
            style = HbTypography.Label.copy(
                color = if (primary) SkillTokens.OnAction else SkillTokens.MatrixInk,
                fontSize = SkillTokens.HeaderTitleSize,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

@Composable
internal fun BoxScope.FooterClearance() {
    val fade = Brush.verticalGradient(
        listOf(SkillTokens.Canvas.copy(alpha = 0f), SkillTokens.Canvas, SkillTokens.Canvas),
    )
    Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(SkillTokens.ComparisonBottomInset)
        .background(fade))
}
