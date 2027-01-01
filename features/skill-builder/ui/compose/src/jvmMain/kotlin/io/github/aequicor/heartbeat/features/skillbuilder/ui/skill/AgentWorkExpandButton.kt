package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import kotlin.math.sign
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun AgentWorkExpandButton(expanded: Boolean, onClick: () -> Unit) {
    val authoringInk = Tokens.current
    val label = if (expanded) "Свернуть" else "Развернуть"
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    HbTooltip(label) {
        Box(
            Modifier.skillFocus().size(Tokens.IconTarget).clip(SkillUi.shape)
                .background(if (hovered) authoringInk.SelectionSurface else Color.Transparent)
                .then(if (focused) Modifier.border(Layout.Stroke, authoringInk.FieldMuted, SkillUi.shape) else Modifier)
                .semantics { contentDescription = label }
                .clickable(source, null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(Layout.PaneGap)) {
                val stroke = Layout.Stroke.toPx()
                val extent = size.minDimension
                val edge = stroke / 2
                val head = extent * 0.28f
                val nearCenter = extent * 0.46f
                val farCenter = extent - nearCenter
                val inset = extent - head
                if (expanded) {
                    diagonalArrow(
                        Offset(extent - edge, edge), Offset(farCenter, nearCenter), head, stroke, authoringInk.Ink,
                    )
                    diagonalArrow(
                        Offset(edge, extent - edge), Offset(nearCenter, farCenter), head, stroke, authoringInk.Ink,
                    )
                } else {
                    diagonalArrow(Offset(head, inset), Offset(extent - edge, edge), head, stroke, authoringInk.Ink)
                    diagonalArrow(Offset(inset, head), Offset(edge, extent - edge), head, stroke, authoringInk.Ink)
                }
            }
        }
    }
}

private fun DrawScope.diagonalArrow(from: Offset, to: Offset, head: Float, stroke: Float, color: Color) {
    val dx = sign(to.x - from.x)
    val dy = sign(to.y - from.y)
    drawLine(color, from, to, stroke, cap = StrokeCap.Round)
    drawLine(color, to, Offset(to.x - dx * head, to.y), stroke, cap = StrokeCap.Round)
    drawLine(color, to, Offset(to.x, to.y - dy * head), stroke, cap = StrokeCap.Round)
}
