package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val ExpandedRotation = 180f
private const val LastTwo = 100
private const val LastDigit = 10
private val Teens = 11..14
private val Few = 2..4
private val HunkBackground
    @Composable @ReadOnlyComposable get() = lerp(Tokens.current.CodeSurface, Tokens.current.HeaderGeneration, 0.04f)
private val HunkGutter
    @Composable @ReadOnlyComposable get() = lerp(HunkBackground, Tokens.current.HeaderGeneration, 0.08f)
private val CompactHunkWidth = Tokens.DiffLineNumber * 10

@Composable
@NonRestartableComposable
internal fun DiffHunk(range: String) {
    HunkStrip(range)
}

@Composable
internal fun DiffFoldButton(gap: DiffFile.Gap, onToggle: () -> Unit) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    HunkStrip(
        gap.hunk,
        Modifier.skillFocus()
            .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.FieldMuted) else Modifier)
            .semantics { stateDescription = if (gap.expanded) "Развёрнуто" else "Свёрнуто" }
            .clickable(source, null, role = Role.Button, onClick = onToggle),
        gap, hovered,
    )
}

@Composable
private fun HunkStrip(
    range: String?,
    modifier: Modifier = Modifier,
    gap: DiffFile.Gap? = null,
    hovered: Boolean = false,
) {
    val authoringInk = Tokens.current
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth().background(if (hovered) HunkGutter else HunkBackground)) {
        val compact = maxWidth < Tokens.QueueFooterBreakpoint * scale
        val gutter = if (compact) Tokens.DiffLineNumber else Tokens.DiffLineNumber * 2
        val showRange = gap == null || maxWidth >= CompactHunkWidth * scale
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(gutter * scale).background(if (hovered) authoringInk.HeaderEdge else HunkGutter)
                    .heightIn(min = Tokens.ActionHeight),
                contentAlignment = Alignment.Center,
            ) {
                if (gap != null) {
                    HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (gap.expanded) ExpandedRotation else 0f),
                        tint = authoringInk.HeaderInk, size = Layout.SmallGlyph)
                }
            }
            if (range != null && showRange) {
                AuroraText(range, Modifier.padding(start = Layout.ChromeInset),
                    style = HbTypography.Code.copy(color = authoringInk.HeaderMuted,
                        fontSize = Tokens.CodeSize, lineHeight = Tokens.CodeLineHeight))
            }
            if (gap != null) {
                val action = if (gap.expanded) "Свернуть" else "Показать"
                val count = gap.block.count
                SkillText("$action $count ${lineAccusative(count)} без изменений",
                    Modifier.padding(horizontal = Layout.Space), color = authoringInk.HeaderMuted, size = 12)
            }
        }
    }
}

private fun lineAccusative(count: Int): String = when {
    count % LastTwo in Teens -> "строк"
    count % LastDigit == 1 -> "строку"
    count % LastDigit in Few -> "строки"
    else -> "строк"
}
