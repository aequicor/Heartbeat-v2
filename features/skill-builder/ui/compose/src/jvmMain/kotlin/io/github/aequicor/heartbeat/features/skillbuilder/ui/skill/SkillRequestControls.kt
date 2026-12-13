package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography

@Composable
internal fun RequestText(
    value: String,
    modifier: Modifier = Modifier,
    size: TextUnit = Tokens.RequestLabel,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Tokens.MatrixInk,
    code: Boolean = false,
) {
    BasicText(value, modifier, style = (if (code) HbTypography.Code else HbTypography.Body).copy(
        color = color, fontSize = size, lineHeight = size * Tokens.RequestLineHeight, fontWeight = weight,
    ))
}

@Composable
internal fun RequestTitle(onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RequestText("Запросы агентов", Modifier.weight(1f), Tokens.RequestTitle, FontWeight.SemiBold)
        Box(
            Modifier.size(Tokens.RequestControlSize).semantics { contentDescription = "Закрыть" }
                .requestAction(false, true, onClose),
            contentAlignment = Alignment.Center,
        ) {
            RequestText("×", weight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun RequestTabs(
    permissions: Int,
    questions: Int,
    security: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().selectableGroup().heightIn(min = Tokens.RequestTabHeight)
            .background(Tokens.RequestTabSurface, RoundedCornerShape(Tokens.ControlRadius))
            .padding(Tokens.RequestSmallGap),
        horizontalArrangement = Arrangement.spacedBy(Tokens.RequestTabGap),
    ) {
        RequestTab("Безопасность · $permissions", security, { onSelect(true) }, Modifier.weight(1f))
        RequestTab("Опросники · $questions", !security, { onSelect(false) }, Modifier.weight(1f))
    }
}

@Composable
private fun RequestTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Tokens.RequestTabRadius)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Box(
        modifier.heightIn(min = Tokens.RequestControlSize).clip(shape)
            .background(if (selected) Tokens.Canvas else Tokens.RequestTabSurface)
            .then(if (focused) Modifier.border(Layout.Stroke, Tokens.RequestMuted, shape) else Modifier)
            .selectable(selected, source, null, true, Role.Tab, onClick),
        contentAlignment = Alignment.Center,
    ) {
        RequestText(label, weight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) Tokens.MatrixInk else Tokens.RequestMuted)
    }
}

@Composable
internal fun RequestButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val height = if (compact) Tokens.RequestTabHeight else Tokens.RequestActionHeight
    Box(
        modifier.heightIn(min = height).requestAction(primary, enabled, onClick)
            .padding(horizontal = Tokens.RequestAnswerGap, vertical = Tokens.RequestSmallGap),
        contentAlignment = Alignment.Center,
    ) {
        RequestText(label, weight = FontWeight.Medium, color = if (primary) Tokens.OnAction else Tokens.MatrixInk)
    }
}

@Composable
private fun Modifier.requestAction(primary: Boolean, enabled: Boolean, onClick: () -> Unit): Modifier {
    val shape = RoundedCornerShape(Tokens.RequestControlRadius)
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val fill = when {
        primary && !enabled -> Tokens.DisabledAction
        primary && hover -> Tokens.ActionHover
        primary -> Tokens.RequestPrimary
        hover && enabled -> Tokens.HeaderHover
        else -> Tokens.RequestControlSurface
    }
    val edge = when {
        focus -> Tokens.RequestMuted
        primary -> fill
        else -> Tokens.RequestControlOutline
    }
    return clip(shape).background(fill).border(Layout.Stroke, edge, shape)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
}

@Composable
internal fun RequestsTrigger(count: Int, compact: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = Tokens.HeaderControlHeight)
            .semantics { contentDescription = "Запросы агентов" }
            .headerButton(enabled = true, onClick = onClick).padding(horizontal = Tokens.ActionHorizontalInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        HbIcon(HbIconGlyph.ChatWorkspace, tint = Tokens.FieldMuted, size = Tokens.HeaderIcon)
        if (!compact) {
            RequestText("Запросы", size = Tokens.HeaderTitleSize, weight = FontWeight.Medium, color = Tokens.FieldMuted)
        }
        if (count > 0) {
            Box(Modifier.size(Tokens.RequestBadge).background(Tokens.RequestPrimary, CircleShape),
                contentAlignment = Alignment.Center) {
                RequestText(count.toString(), size = Tokens.RequestCaption,
                    weight = FontWeight.Medium, color = Tokens.OnAction)
            }
        }
    }
}
