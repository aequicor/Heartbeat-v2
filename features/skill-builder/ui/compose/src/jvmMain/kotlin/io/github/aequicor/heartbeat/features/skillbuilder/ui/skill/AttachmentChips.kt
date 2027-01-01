package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AttachmentChips(
    attachments: Map<String, String>,
    onPreview: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    if (attachments.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        attachments.forEach { (name, text) ->
            key(name) { AttachmentChip(name, { onPreview(text) }, { onRemove(name) }) }
        }
    }
}

@Composable
private fun AttachmentChip(name: String, onPreview: () -> Unit, onRemove: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    Row(
        Modifier.background(authoringInk.PromptTabFill, workspaceShapes.rounded(Tokens.RequestControlRadius)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HbTooltip(name, Modifier.weight(1f, fill = false)) {
            Box(
                Modifier.chipAction("Просмотреть вложение $name", onPreview)
                    .heightIn(min = Tokens.RequestControlSize)
                    .padding(start = Layout.Space, end = Layout.SmallGap)
                    .padding(vertical = Layout.SmallGap),
                contentAlignment = Alignment.CenterStart,
            ) {
                AuroraText(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = HbTypography.Label.copy(
                    color = authoringInk.InputsInk, fontSize = Tokens.DetailSize, fontWeight = FontWeight.Medium,
                    lineHeight = Tokens.ComparisonDetailLine,
                ))
            }
        }
        Box(
            Modifier.chipAction("Удалить вложение $name", onRemove).size(Tokens.RequestControlSize),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(HbIconGlyph.Close, tint = authoringInk.InputsMuted, size = Layout.SmallGlyph)
        }
    }
}

@Composable
private fun Modifier.chipAction(label: String, onClick: () -> Unit): Modifier {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Tokens.RequestControlRadius)
    return skillFocus().clip(shape)
        .background(if (hovered) authoringInk.SelectionSurface else Color.Transparent)
        .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.InputsFocus, shape) else Modifier)
        .pointerHoverIcon(PointerIcon.Hand)
        .semantics { contentDescription = label }
        .clickable(source, null, role = Role.Button, onClick = onClick)
}

@Composable
internal fun FileAttachmentChips(
    files: List<PromptAttachment>,
    store: SkillAttachmentFiles?,
    dispatchers: SkillDispatchers,
    onEdit: (PromptAttachment) -> Unit,
    onRemove: (PromptAttachment) -> Unit,
) {
    if (files.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        files.forEach { file ->
            key(file.id) {
                FileAttachmentChip(file, store, dispatchers, { onEdit(file) }, { onRemove(file) })
            }
        }
    }
}

@Composable
@Suppress("LongMethod") // One tile renders the preview, metadata and remove action together.
private fun FileAttachmentChip(
    file: PromptAttachment,
    store: SkillAttachmentFiles?,
    dispatchers: SkillDispatchers,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val image = rememberAttachmentImage(file, store, dispatchers)
    val shape = workspaceShapes.rounded(Tokens.RequestControlRadius)
    val width = if (file.isImage()) Layout.DraftAttachmentImageWidth else Layout.DraftAttachmentFileWidth
    Row(
        Modifier.width(width).heightIn(min = Layout.DraftAttachmentHeight)
            .background(authoringInk.PromptTabFill, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = Layout.DraftAttachmentHeight).chipAction(
                "Изменить вложение ${file.name}", onEdit,
            ).padding(
                start = if (file.isImage()) Layout.ControlGap else Layout.DraftAttachmentFileInset,
                end = Layout.SmallGap,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val tile = if (file.isImage()) Layout.DraftAttachmentImageTile else Layout.FileTile
            Box(
                Modifier.size(tile).background(authoringInk.Canvas, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    AttachmentPicture(image, file.name, dispatchers, Modifier.fillMaxSize(), thumbnail = true)
                } else {
                    HbIcon(
                        HbIconGlyph.Document,
                        tint = authoringInk.InputsMuted,
                        size = if (file.isImage()) Layout.Glyph else Layout.LargeGlyph,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                AuroraText(
                    file.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HbTypography.Label.copy(
                        color = authoringInk.InputsInk,
                        fontSize = Tokens.DetailSize,
                        fontWeight = FontWeight.Medium,
                        lineHeight = Tokens.ComparisonDetailLine,
                    ),
                )
                AuroraText(
                    file.typeAndSize(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HbTypography.Label.copy(
                        color = authoringInk.InputsMuted,
                        fontSize = Tokens.DetailSize,
                        lineHeight = Tokens.ComparisonDetailLine,
                    ),
                )
            }
        }
        Box(
            Modifier.chipAction("Удалить вложение ${file.name}", onRemove).size(Tokens.RequestControlSize),
            contentAlignment = Alignment.Center,
        ) {
            HbIcon(HbIconGlyph.Close, tint = authoringInk.InputsMuted, size = Layout.SmallGlyph)
        }
    }
}
