package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun PromptTool(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    trailing: Boolean = false,
    icon: @Composable (Color) -> Unit = {},
) {
    val authoringInk = Tokens.current
    val interactions = remember { MutableInteractionSource() }
    val hover by interactions.collectIsHoveredAsState()
    val focus by interactions.collectIsFocusedAsState()
    val tint = if (hover || focus) authoringInk.Ink else authoringInk.PromptIconInk
    HbTooltip(label, modifier = modifier, enabled = iconOnly) {
        Row(
            Modifier.skillFocus().clip(SkillUi.shape)
                .background(if (hover) authoringInk.HeaderHover else Color.Transparent)
                .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.InputsFocus,
                    SkillUi.shape) else Modifier)
                .pointerHoverIcon(PointerIcon.Hand)
                .then(if (iconOnly) Modifier.semantics { contentDescription = label } else Modifier)
                .clickable(interactions, null, role = Role.Button, onClick = onClick)
                .then(
                    if (iconOnly) Modifier.size(Tokens.ActionHeight)
                    else Modifier.heightIn(min = Tokens.ActionHeight),
                )
                .padding(horizontal = Layout.Space),
            horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon(tint)
            if (!iconOnly) AuroraText(label, style = HbTypography.Label.copy(
                fontSize = Tokens.HeaderTitleSize, fontWeight = FontWeight.Medium, color = tint,
            ))
            if (trailing) HbIcon(HbIconGlyph.ChevronDown, tint = tint, size = Layout.MessageMenuChevron)
        }
    }
}
