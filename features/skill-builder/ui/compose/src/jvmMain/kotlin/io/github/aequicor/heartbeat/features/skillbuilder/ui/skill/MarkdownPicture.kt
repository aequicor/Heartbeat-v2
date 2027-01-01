package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import java.net.URI
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun MarkdownPicture(picture: MarkdownBlock.Picture, media: MarkdownMedia?) {
    key(media, picture.source) {
        DisableSelection { PictureContent(picture, media) }
    }
}

@Composable
private fun PictureContent(picture: MarkdownBlock.Picture, media: MarkdownMedia?) {
    val authoringInk = Tokens.current
    val host = remember(media, picture.source) {
        if (media?.isSaved(picture.source) == true) null else MarkdownMedia.web(picture.source)?.let { URI(it).host }
    }
    var attempt by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    val blocked = host != null && attempt == 0
    if (!blocked) {
        LaunchedEffect(attempt) {
            loaded = false
            image = if (host == null) media?.image(picture.source) else media?.remoteImage(picture.source)
            loaded = true
        }
    }
    val bitmap = image
    if (bitmap != null) {
        PictureThumbnail(picture, bitmap, saved = media?.isSaved(picture.source) == true)
    } else {
        Column(
            Modifier.fillMaxWidth().background(authoringInk.ControlSurface, SkillUi.shape).padding(Layout.ChromeInset),
            verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
        ) {
            SkillText(picture.label, size = 13)
            when {
                blocked -> SkillButton("Загрузить с $host", { attempt++ })
                !loaded -> SkillText("Загрузка…", size = 13, color = authoringInk.FieldMuted)
                else -> {
                    SkillText("Изображение недоступно", size = 13, color = authoringInk.FieldMuted)
                    SkillButton("Повторить", { attempt++ })
                }
            }
        }
    }
}

@Composable
private fun PictureThumbnail(picture: MarkdownBlock.Picture, image: ImageBitmap, saved: Boolean) {
    val authoringInk = Tokens.current
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val border = if (focused || hovered) authoringInk.FieldMuted else authoringInk.Outline
    val action = if (picture.link == null) "Увеличить" else "Открыть ссылку"
    val links = LocalUriHandler.current
    val ratio = image.width.toFloat() / image.height
    // An exact full width can otherwise force a tall report image beyond its measured height.
    val maxWidth = if (saved) minOf(image.width.dp, Tokens.DialogMaxHeight * ratio) else image.width.dp
    var expanded by remember { mutableStateOf(false) }
    Image(
        bitmap = image,
        contentDescription = picture.label,
        modifier = Modifier.skillFocus().widthIn(max = maxWidth).heightIn(max = Tokens.DialogMaxHeight)
            .fillMaxWidth().aspectRatio(ratio)
            .clip(SkillUi.shape).background(authoringInk.Canvas)
            .border(if (focused) Layout.FrameStroke else Layout.Stroke, border, SkillUi.shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactions, null, role = Role.Button, onClickLabel = action) {
                if (picture.link == null) expanded = true else links.openUri(picture.link)
            },
    )
    if (expanded) PictureViewer(picture.label, image) { expanded = false }
}

@Composable
internal fun PictureViewer(label: String, image: ImageBitmap, onClose: () -> Unit) {
    val authoringInk = Tokens.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(authoringInk.Canvas)) {
            Row(
                Modifier.fillMaxWidth().padding(Layout.ChromeInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkillText(label, Modifier.weight(1f), bold = true)
                SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
            }
            SkillComparisonDivider()
            Box(Modifier.weight(1f).fillMaxWidth().background(authoringInk.ControlSurface)
                .padding(Layout.ContentInset)) {
                Image(image, label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}
