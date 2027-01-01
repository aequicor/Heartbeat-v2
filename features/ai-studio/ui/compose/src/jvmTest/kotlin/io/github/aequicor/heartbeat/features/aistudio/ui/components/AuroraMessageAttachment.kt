@file:JvmName("LegacyAuroraMessageAttachmentKt")
package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_message_file
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AuroraMessageAttachment(
    file: File,
    onAction: (AiStudioAction) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    measureTimestampTail: Boolean = false,
) {
    val source = LocalAuroraReferenceRow.current?.source?.copy(kind = Kind.Attachment, attachmentId = file.openId)
    AuroraReferenceRegion(source, file.name, objectSelectable = true) {
        AuroraMessageAttachmentContent(file, onAction, onOpen, modifier, measureTimestampTail)
    }
}

@Composable
private fun AuroraMessageAttachmentContent(
    file: File,
    onAction: (AiStudioAction) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
    measureTimestampTail: Boolean,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val issue = messageAttachmentSourceIssue(file)
    val folders = LocalAttachmentFolderOpener.current?.takeIf { it.isAvailable && file.canDeferReading && issue == null }
    val scope = rememberCoroutineScope()
    var folderError by remember(file.openId, file.originalUri, file.managedCopyPath) { mutableStateOf(false) }
    val isImage = file.image != null || file.mimeType?.startsWith("image/", ignoreCase = true) == true
    val description = file.description?.takeIf { !isImage && it.isNotBlank() }
    val measureInfo = measureTimestampTail && !folderError && description == null
    Column(modifier.width(AuroraLayout.MessageAttachmentWidth), verticalArrangement = Arrangement.spacedBy(AuroraLayout.MessageAttachmentGap)) {
        if (issue?.blocksPreview(file) == true) {
            AuroraUnavailableFileRow(file.name, issue)
        } else AuroraAttachmentFileMenu(file.openId, touch = false, onAction) { trigger, _ ->
            Row(
                trigger.fillMaxWidth().heightIn(min = AuroraLayout.MessageAttachmentTile),
                horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = workspaceShapes.rounded(
                    if (file.image != null) AuroraLayout.MessageAttachmentImageRadius else AuroraLayout.SmallRadius,
                )
                val open = if (file.canPreview) {
                    Modifier.semantics { contentDescription = "Открыть ${file.name}" }
                        .clickable(role = Role.Button, onClick = onOpen)
                } else Modifier.semantics { contentDescription = file.name }.focusable()
                val tile = if (file.image == null) Modifier.background(workspaceInk.FilePaneTile) else Modifier
                Box(
                    Modifier.size(AuroraLayout.MessageAttachmentTile).clip(shape)
                        .then(tile).then(open),
                    contentAlignment = Alignment.Center,
                ) {
                    AuroraAttachmentThumbnail(file.image, Modifier.fillMaxSize()) {
                        Image(painterResource(Res.drawable.attachment_message_file), null, Modifier.size(AuroraLayout.LargeGlyph))
                    }
                }
                val metadataTail = if (measureInfo) Modifier.attachmentTimestampTail() else Modifier
                Column(
                    metadataTail.weight(1f, fill = !measureInfo),
                    verticalArrangement = Arrangement.spacedBy(AuroraLayout.FrameStroke),
                ) {
                    KitText(
                        file.name,
                        style = HbTypography.Label.copy(
                            color = workspaceInk.DesktopInk,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metadata = HbTypography.Metadata.copy(color = workspaceInk.FileLocation)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap)) {
                        KitText(file.sizeLabel, style = metadata)
                        if (folders != null) {
                            var focused by remember { mutableStateOf(false) }
                            KitText("·", style = metadata)
                            KitText(
                                "Показать в папке",
                                Modifier.onFocusChanged { focused = it.isFocused }.clickable(role = Role.Button) {
                                    scope.launch {
                                        folderError = folders.reveal(file.originalUri, file.managedCopyPath).isFailure
                                    }
                                },
                                style = metadata.copy(textDecoration = TextDecoration.Underline.takeIf { focused }),
                            )
                        }
                    }
                }
            }
        }
        if (folderError) {
            AuroraText("Не удалось показать файл в папке", small = true, color = workspaceInk.Error)
        }
        if (description != null) {
            val style = HbTypography.Caption.copy(color = workspaceInk.DesktopInk)
            if (measureTimestampTail) AuroraTimestampParagraph(AnnotatedString(description), Modifier, style)
            else KitText(description, style = style)
        }
    }
}
