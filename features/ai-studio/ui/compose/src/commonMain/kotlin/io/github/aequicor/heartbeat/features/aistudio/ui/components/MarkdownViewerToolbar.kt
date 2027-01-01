package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowClientArea
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Mode
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.markdown_mode_preview
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.markdown_mode_source
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.markdown_mode_split
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.markdown_save
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.MarkdownLayout as Doc
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun MarkdownViewerToolbar(level: MarkdownViewerState.Level, onAction: (Action) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val document = level.document
    val caption = HbWindowCaption.current
    val reveal = rememberAttachmentRevealAction(level.file)
    Column {
        Row(
            Modifier.fillMaxWidth().height(Doc.ToolbarHeight)
                .padding(start = Doc.ToolbarInset + caption.leftInset, end = Layout.ControlGap + caption.rightInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            KitText(level.file.name, Modifier.weight(1f, fill = true),
                style = HbTypography.Label.copy(color = workspaceInk.DesktopInk,
                    fontSize = Doc.ToolbarTitle, fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (document != null) {
                val status = when {
                    document.dirty -> "Есть правки"
                    document.saved -> "Сохранено"
                    else -> ""
                }
                if (status.isNotEmpty()) {
                    KitText(status, style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted),
                        maxLines = 1)
                }
                HbWindowClientArea { clientArea ->
                    Row(
                        clientArea.background(workspaceInk.ViewerToolbar, workspaceShapes.rounded(Viewer.FieldRadius))
                            .padding(Doc.ModeInset),
                        horizontalArrangement = Arrangement.spacedBy(Doc.ModeGap),
                    ) {
                        MarkdownModeButton(Mode.Preview, document.mode, "Просмотр", Res.drawable.markdown_mode_preview, level.id, onAction)
                        MarkdownModeButton(Mode.Split, document.mode, "Смешанный режим", Res.drawable.markdown_mode_split, level.id, onAction)
                        MarkdownModeButton(Mode.Source, document.mode, "Исходный код", Res.drawable.markdown_mode_source, level.id, onAction)
                    }
                }
                HbWindowClientArea { MarkdownSaveButton(level.id, document, it, onAction) }
            }
            if (reveal != null) HbWindowClientArea { AttachmentRevealButton(reveal, it) }
            HbWindowClientArea { clientArea ->
                MarkdownIconButton("Закрыть просмотр", clientArea, onClick = { onAction(Action.CloseTop(level.id)) }) {
                    HbIcon(HbIconGlyph.Close, size = Layout.LargeGlyph, tint = workspaceInk.DesktopInk)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(workspaceInk.ViewerDivider))
        (reveal?.error ?: document?.error)?.let {
            KitText(it, Modifier.padding(horizontal = Doc.ToolbarInset, vertical = Layout.ControlGap),
                style = HbTypography.Metadata.copy(color = workspaceInk.Error))
        }
    }
}

@Composable
private fun MarkdownModeButton(
    mode: Mode,
    current: Mode,
    label: String,
    icon: DrawableResource,
    id: String,
    onAction: (Action) -> Unit,
) {
    val workspaceInk = Colors.current
    MarkdownIconButton(
        label, Modifier.semantics { selected = mode == current },
        fill = if (mode == current) workspaceInk.HeaderOutline else Color.Transparent,
        onClick = { onAction(Action.SelectMode(id, mode)) },
    ) { MarkdownViewerIcon(icon, Doc.ModeIcon) }
}

@Composable
internal fun MarkdownIconButton(
    label: String,
    modifier: Modifier = Modifier,
    fill: Color = Color.Transparent,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    HbTooltip(label, modifier) {
        AuroraHeaderButton(label, onClick, Modifier.width(Doc.ModeWidth),
            height = Doc.ModeHeight, verticalInset = Dp.Hairline,
            fill = fill, contentPadding = PaddingValues(horizontal = Layout.Space)) {
            icon()
        }
    }
}

@Composable
private fun MarkdownSaveButton(
    id: String,
    document: MarkdownViewerState.Document,
    modifier: Modifier,
    onAction: (Action) -> Unit,
) {
    val workspaceInk = Colors.current
    val screenViewerRoles = Viewer.current
    val enabled = document.dirty && !document.writing
    var open by remember(enabled) { mutableStateOf(false) }
    HbMenu(
        open && enabled, { open = false },
        actions = listOf(
            HbMenuAction("Сохранить изменения", { open = false; onAction(Action.SaveOriginal(id)) }),
            HbMenuAction("Сохранить копию…", { open = false; onAction(Action.ShowCopy(id)) }),
        ),
        presentation = HbMenuPresentation.AuroraAttachment,
        alignEnd = true,
        popupWidth = Doc.SaveMenuWidth,
        modifier = modifier,
    ) { trigger ->
        val ink = if (enabled) workspaceInk.DesktopOnPrimaryAction else workspaceInk.DesktopWorkMuted
        HbTooltip(if (enabled) "Сохранить" else "Нет изменений для сохранения", trigger) {
            AuroraHeaderButton(
                "Сохранить", { open = true }, Modifier.width(Doc.SaveWidth),
                    height = Doc.SaveHeight, verticalInset = Dp.Hairline,
                enabled = enabled, fill = if (enabled) screenViewerRoles.Primary else workspaceInk.HeaderOutline,
                hoverFill = workspaceInk.DesktopInk, contentPadding = PaddingValues(horizontal = Layout.ChromeInset),
            ) {
                MarkdownViewerIcon(Res.drawable.markdown_save, Doc.SaveIcon, ink)
                Spacer(Modifier.width(Doc.SaveGap))
                HbIcon(HbIconGlyph.ChevronDown, size = Layout.SmallGlyph, tint = ink)
            }
        }
    }
}

@Composable
internal fun MarkdownViewerIcon(drawable: DrawableResource, size: Dp, tint: Color? = null) {
    Image(
        painterResource(drawable), contentDescription = null, Modifier.size(size),
        colorFilter = tint?.let { ColorFilter.tint(it) },
    )
}
