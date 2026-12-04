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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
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

@Composable
internal fun MarkdownViewerToolbar(level: MarkdownViewerState.Level, onAction: (Action) -> Unit) {
    val document = level.document
    val caption = HbWindowCaption.current
    val reveal = rememberAttachmentRevealAction(level.file)
    Column {
        Row(
            Modifier.fillMaxWidth().height(39.dp).padding(start = 16.dp + caption.leftInset, end = 6.dp + caption.rightInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(level.file.name, Modifier.weight(1f, fill = true),
                style = HbTypography.Label.copy(color = Colors.DesktopInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (document != null) {
                val status = when {
                    document.dirty -> "Есть правки"
                    document.saved -> "Сохранено"
                    else -> ""
                }
                if (status.isNotEmpty()) {
                    BasicText(status, style = HbTypography.Metadata.copy(color = Colors.DesktopWorkMuted), maxLines = 1)
                }
                HbWindowClientArea { clientArea ->
                    Row(
                        clientArea.background(Colors.ViewerToolbar, RoundedCornerShape(5.dp)).padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                    HbIcon(HbIconGlyph.Close, size = 18.dp, tint = Colors.DesktopInk)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Colors.ViewerDivider))
        (reveal?.error ?: document?.error)?.let {
            BasicText(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                style = HbTypography.Metadata.copy(color = Colors.Error))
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
    MarkdownIconButton(
        label, Modifier.semantics { selected = mode == current },
        fill = if (mode == current) Colors.HeaderOutline else Color.Transparent,
        onClick = { onAction(Action.SelectMode(id, mode)) },
    ) { MarkdownViewerIcon(icon, 20.dp) }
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
        AuroraHeaderButton(label, onClick, Modifier.width(36.dp), height = 28.dp, verticalInset = 0.dp,
            fill = fill, contentPadding = PaddingValues(horizontal = 8.dp)) {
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
        popupWidth = 240.dp,
        modifier = modifier,
    ) { trigger ->
        val ink = if (enabled) Color.White else Colors.DesktopWorkMuted
        HbTooltip(if (enabled) "Сохранить" else "Нет изменений для сохранения", trigger) {
            AuroraHeaderButton(
                "Сохранить", { open = true }, Modifier.width(59.dp), height = 32.dp, verticalInset = 0.dp,
                enabled = enabled, fill = if (enabled) Color.Black else Colors.HeaderOutline,
                hoverFill = Colors.DesktopInk, contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                MarkdownViewerIcon(Res.drawable.markdown_save, 17.dp, ink)
                Spacer(Modifier.width(7.dp))
                HbIcon(HbIconGlyph.ChevronDown, size = 14.dp, tint = ink)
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
