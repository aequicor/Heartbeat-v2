package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraAttachments as FileStyle
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditResult
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorFooterDescription
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentImportSource
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_dialog_check
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_dialog_close
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_dialog_file
import org.jetbrains.compose.resources.painterResource
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication

internal val LocalDraftAttachmentImageLoader = staticCompositionLocalOf<DraftAttachmentImageLoader?> { null }

@Composable
internal fun AuroraAttachmentDialog(draftId: String, file: File, onAction: (AiStudioAction) -> Unit, error: String? = null) {
    val dismiss = { onAction(AiStudioAction.CancelAttachment(draftId, file.id)) }
    val edited = remember(file.id) { mutableStateOf<ImageEditResult?>(null) }
    val editedPreview = remember(edited, file) { derivedStateOf { edited.value?.preview(file) } }
    val editSource = attachmentImageEditSource()
    AuroraAttachmentDetails(
        file = editedPreview.value ?: file,
        onDismiss = dismiss,
        editedImageRequiresLink = editedPreview.value?.exceedsInlineImageLimit == true,
        onConfirm = { name, description, deferred ->
            onAction(AiStudioAction.ConfirmAttachment(
                draftId, file.id, name, description, deferred, edited.value?.png?.let(editSource), edited.value?.thumbnail,
            ))
        },
    ) {
        val loaded = rememberDraftAttachmentOriginal(file, LocalDraftAttachmentImageLoader.current)
        val preview = editedPreview.value ?: loaded?.getOrNull()
        AttachmentDetailsPreview(if (edited.value == null) file else checkNotNull(preview), preview, onImageEdited = { edited.value = it })
        if (error != null) AuroraText(error, small = true, color = AuroraColors.Error)
        if (preview == null && file.image != null && LocalDraftAttachmentImageLoader.current != null) {
            val label = when {
                loaded == null -> "Загружаем оригинал…"
                loaded.isFailure -> "Не удалось загрузить оригинал: " +
                    (loaded.exceptionOrNull()?.message ?: loaded.exceptionOrNull().toString())
                else -> null
            }
            label?.let { BasicText(it, style = fieldLabelStyle(12)) }
        }
    }
}

@Composable
internal fun AuroraDraftAttachmentEditor(
    file: File,
    onDismiss: () -> Unit,
    onSave: (String, String?, Boolean, AttachmentImportSource?, String?) -> Unit,
) {
    val loader = LocalDraftAttachmentImageLoader.current
    val canLoadImage = file.image != null && loader != null
    val edited = remember(file.id) { mutableStateOf<ImageEditResult?>(null) }
    val editedPreview = remember(edited, file) { derivedStateOf { edited.value?.preview(file) } }
    val editSource = attachmentImageEditSource()
    AuroraAttachmentDetails(
        editedPreview.value ?: file,
        onDismiss,
        { name, description, deferred ->
            onSave(name, description, deferred, edited.value?.png?.let(editSource), edited.value?.thumbnail)
        },
        title = "Редактирование вложения",
        confirmLabel = "Сохранить",
        maxWidth = if (file.image != null) FileStyle.ImageDialogWidth else FileStyle.DialogWidth,
        editedImageRequiresLink = editedPreview.value?.exceedsInlineImageLimit == true,
    ) {
        val loaded = rememberDraftAttachmentOriginal(file, loader)
        val preview = editedPreview.value ?: loaded?.getOrNull()
        AttachmentDetailsPreview(
            if (edited.value == null) file else checkNotNull(preview), preview, height = FileStyle.ImageHeight,
            onImageEdited = { edited.value = it },
        )
        if (preview == null && canLoadImage) {
            val label = when {
                loaded == null -> "Загружаем оригинал…"
                loaded.isFailure -> "Не удалось загрузить оригинал: " +
                    (loaded.exceptionOrNull()?.message ?: loaded.exceptionOrNull().toString())
                else -> null
            }
            label?.let { BasicText(it, style = fieldLabelStyle(12)) }
        }
    }
}

@Composable
private fun rememberDraftAttachmentOriginal(file: File, loader: DraftAttachmentImageLoader?): Result<File>? {
    if (file.image == null || loader == null) return null
    return key(file, loader) {
        val loaded by rememberLoadedState(file, loader) { checkNotNull(loader).load(file) }
        loaded
    }
}

@Composable
private fun AuroraAttachmentDetails(
    file: File,
    onDismiss: () -> Unit,
    onConfirm: (String, String?, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    title: String = if (file.image != null) "Добавить изображение" else "Добавить файл",
    confirmLabel: String = "Добавить",
    maxWidth: Dp = FileStyle.DialogWidth,
    editedImageRequiresLink: Boolean = false,
    preview: @Composable () -> Unit = { AttachmentDetailsPreview(file) },
) {
    var name by rememberSaveable(file.id, file.name) { mutableStateOf(file.name) }
    val imageDescription = remember(file.description, file.image) {
        if (file.image != null) ImageEditor.fromDescription(file.description)
        else ImageEditor(file.description.orEmpty(), emptyList())
    }
    var description by rememberSaveable(file.id, file.description) { mutableStateOf(imageDescription.text) }
    var deferred by key(file.id, file.deferredReading) {
        rememberSaveable { mutableStateOf(file.deferredReading) }
    }
    val canSubmit = name.isNotBlank() && name.none(Char::isISOControl)
    val submit = {
        if (canSubmit) {
            onConfirm(
                name.trim(),
                imageDescription.copy(text = description).description(),
                (deferred || editedImageRequiresLink) && file.canDeferReading,
            )
        }
    }
    val background = AuroraColors.DesktopCanvas
    AuroraAttachmentModal(onDismiss, onDefaultAction = submit) {
        AttachmentDetailsCard(modifier, maxWidth) {
            Row(Modifier.fillMaxWidth().heightIn(min = FileStyle.TitleHeight),
                verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    HbTypography.Label.copy(fontSize = FileStyle.TitleSize, lineHeight = FileStyle.TitleLine,
                        fontWeight = FontWeight.SemiBold, color = AuroraColors.Ink),
                )
                AuroraControl(
                    onDismiss, Modifier.size(FileStyle.CloseTarget),
                    label = "Закрыть", round = false, horizontalPadding = Dp.Hairline,
                        minimumTarget = FileStyle.CloseTarget,
                    background = background, hoverBackground = AuroraColors.WorkHover,
                ) {
                    Image(painterResource(Res.drawable.attachment_dialog_close),
                        null, Modifier.size(FileStyle.CloseTarget))
                }
            }
            Spacer(Modifier.height(AuroraLayout.ChromeInset))
            preview()
            Spacer(Modifier.height(AuroraLayout.ContentInset))
            AttachmentNameField(name, { name = it }, submit)
            if (file.hasInvalidImageExtension(name)) {
                BasicText(
                    "Расширение должно соответствовать формату изображения",
                    style = detailTextStyle(AuroraColors.FileIssueInk),
                )
            }
            Spacer(Modifier.height(AuroraLayout.ContentInset))
            AttachmentDescriptionField(description, { description = it })
            ImageEditorFooterDescription(imageDescription.footer())
            Spacer(Modifier.height(AuroraLayout.ContentInset))
            AttachmentDeferCheckbox(deferred || editedImageRequiresLink, file.canDeferReading && !editedImageRequiresLink) {
                deferred = it
            }
            if (editedImageRequiresLink) {
                AuroraText("Копия больше 1 МиБ и будет отправлена ссылкой", small = true, color = AuroraColors.Muted)
            }
            Spacer(Modifier.height(FileStyle.ActionsGap))
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space)) {
                val border = RoundedCornerShape(AuroraLayout.SmallRadius)
                AuroraControl(
                    onDismiss, Modifier.width(FileStyle.CancelWidth).height(FileStyle.ActionHeight)
                        .border(AuroraLayout.Stroke, AuroraColors.HeaderAccessOutline, border),
                    round = false, horizontalPadding = Dp.Hairline,
                        background = background, hoverBackground = AuroraColors.WorkHover,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        BasicText("Отмена", style = detailTextStyle(AuroraColors.DesktopPrimaryAction, FontWeight.Medium))
                    }
                }
                AuroraControl(
                    submit,
                    Modifier.width(FileStyle.SubmitWidth).height(FileStyle.ActionHeight),
                        enabled = canSubmit, round = false, horizontalPadding = Dp.Hairline,
                    background = if (canSubmit) AuroraColors.DesktopPrimaryAction else AuroraColors.Lavender,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        BasicText(confirmLabel, style = detailTextStyle(
                            if (canSubmit) AuroraColors.DesktopOnPrimaryAction else AuroraColors.Muted, FontWeight.Medium,
                        ))
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentDetailsCard(modifier: Modifier, maxWidth: Dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(FileStyle.DialogRadius)
    Box(modifier.padding(AuroraLayout.Space).pointerInput(Unit) { detectTapGestures { } }) {
        Column(
            Modifier.widthIn(max = maxWidth).fillMaxWidth()
                .dropShadow(shape, Shadow(FileStyle.ShadowBlur, FileStyle.Shadow,
                    offset = DpOffset(Dp.Hairline, FileStyle.ShadowOffset)))
                .clip(shape).background(AuroraColors.DesktopCanvas).border(AuroraLayout.Stroke, AuroraColors.Line, shape)
                .verticalScroll(rememberScrollState())
                .padding(start = FileStyle.DialogInset, top = FileStyle.TopInset,
                    end = FileStyle.DialogInset, bottom = FileStyle.BottomInset),
            content = content,
        )
    }
}

@Composable
private fun AttachmentDetailsPreview(
    file: File,
    currentImage: File? = null,
    height: Dp = FileStyle.PreviewHeight,
    onImageEdited: ((ImageEditResult) -> Unit)? = null,
) {
    val detail = attachmentTypeAndSize(file)
    if (file.image != null) {
        val surface = Modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(AuroraLayout.SmallRadius)).background(AuroraColors.Canvas)
        if (currentImage != null && onImageEdited != null) {
            AuroraEditableImagePreview(currentImage, onApply = onImageEdited, modifier = surface)
        } else {
            Box(surface, contentAlignment = Alignment.Center) {
                AuroraAttachmentThumbnail(file.image, Modifier.wrapContentSize()) {
                    Image(painterResource(Res.drawable.attachment_dialog_file),
                        null, Modifier.size(AuroraLayout.LargeGlyph))
                }
            }
        }
        Spacer(Modifier.height(AuroraLayout.Space))
        BasicText(detail, style = fieldLabelStyle(12))
    } else {
        Row(
            Modifier.fillMaxWidth().heightIn(min = FileStyle.TileHeight)
                .background(FileStyle.TileFill, RoundedCornerShape(FileStyle.TileRadius)).padding(AuroraLayout.Space),
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.ChromeInset),
                verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(AuroraLayout.FileTile).background(AuroraColors.Canvas,
                RoundedCornerShape(AuroraLayout.SmallRadius)), contentAlignment = Alignment.Center) {
                Image(painterResource(Res.drawable.attachment_dialog_file),
                    null, Modifier.size(AuroraLayout.LargeGlyph))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FileStyle.FileDetailGap)) {
                BasicText(file.name, style = detailTextStyle(weight = FontWeight.Medium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(detail, style = fieldLabelStyle(12), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AttachmentNameField(value: String, onValueChange: (String) -> Unit, onSubmit: () -> Unit) {
    val label = "Имя файла"
    var focused by remember { mutableStateOf(false) }
    val border = if (focused) AuroraColors.DesktopPrimaryAction else AuroraColors.Muted
    Column(Modifier.fillMaxWidth().heightIn(min = FileStyle.NameFieldHeight),
        verticalArrangement = Arrangement.spacedBy(FileStyle.LabelGap)) {
        BasicText(label, style = fieldLabelStyle(11, FontWeight.Medium).copy(color = border))
        BasicTextField(
            value, onValueChange,
            Modifier.fillMaxWidth().heightIn(min = FileStyle.NameLineHeight).onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (!event.isAttachmentConfirmKey()) false
                    else {
                        if (event.type == KeyEventType.KeyUp) onSubmit()
                        true
                    }
                }
                .semantics { contentDescription = label },
            singleLine = true, textStyle = detailTextStyle(), cursorBrush = SolidColor(AuroraColors.DesktopPrimaryAction),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        )
        Box(Modifier.fillMaxWidth().height(AuroraLayout.Stroke).background(border))
    }
}

@Composable
private fun AttachmentDescriptionField(value: String, onValueChange: (String) -> Unit) {
    val label = "Описание (необязательно)"
    var focused by remember { mutableStateOf(false) }
    val showLabel = focused || value.isNotEmpty()
    val borderColor = if (focused) AuroraColors.DesktopPrimaryAction else AuroraColors.Muted
    val borderWidth = if (focused) AuroraLayout.FrameStroke else AuroraLayout.Stroke
    BasicTextField(
        value, onValueChange,
        Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        textStyle = detailTextStyle(), cursorBrush = SolidColor(AuroraColors.DesktopPrimaryAction),
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.fillMaxWidth().padding(top = FileStyle.DescriptionGap)
                        .heightIn(min = FileStyle.DescriptionHeight)
                        .border(borderWidth, borderColor, RoundedCornerShape(FileStyle.FieldRadius))
                        .padding(horizontal = AuroraLayout.ContentInset, vertical = AuroraLayout.ContentInset),
                ) {
                    if (!showLabel) BasicText(label, style = detailTextStyle(AuroraColors.Muted))
                    input()
                }
                if (showLabel) BasicText(
                    label,
                    Modifier.offset(x = AuroraLayout.Space).background(AuroraColors.DesktopCanvas)
                        .padding(horizontal = AuroraLayout.SmallGap),
                    fieldLabelStyle(11, FontWeight.Medium).copy(color = borderColor),
                )
            }
        },
    )
}

@Composable
private fun AttachmentDeferCheckbox(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val primary = AuroraColors.DesktopPrimaryAction
    val shape = RoundedCornerShape(FileStyle.CheckRadius)
    var focused by remember { mutableStateOf(false) }
    val focusVisible = focused && HbFocusIndication.keyboardNavigation
    val focusOutline = if (focusVisible) Modifier.border(AuroraLayout.Stroke, primary, shape) else Modifier
    Row(
        Modifier.fillMaxWidth().heightIn(min = FileStyle.OptionHeight).then(focusOutline)
            .onFocusChanged { focused = it.isFocused }
            .toggleable(
                checked, interactionSource = null, indication = null,
                enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
    ) {
        val ink = if (enabled) AuroraColors.Ink else AuroraColors.Muted
        Box(
            Modifier.size(FileStyle.CheckSize).clip(shape)
                .background(if (checked) primary else AuroraColors.DesktopCanvas)
                .border(AuroraLayout.Stroke, if (checked) primary else AuroraColors.Muted, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Image(painterResource(Res.drawable.attachment_dialog_check),
                null, Modifier.size(AuroraLayout.Glyph))
        }
        BasicText("Отложенное чтение", style = detailTextStyle(ink, FontWeight.Medium))
    }
}

@Composable
private fun detailTextStyle(color: Color = AuroraColors.Ink, weight: FontWeight = FontWeight.Normal) =
    HbTypography.Label.copy(color = color, fontSize = FileStyle.LabelSize,
        lineHeight = FileStyle.LabelLine, fontWeight = weight)

@Composable
private fun fieldLabelStyle(size: Int, weight: FontWeight = FontWeight.Normal) =
    HbTypography.Label.copy(color = AuroraColors.Muted, fontSize = size.sp, lineHeight = (size + 2).sp, fontWeight = weight)

private fun attachmentTypeAndSize(file: File): String {
    val type = when (val extension = file.name.substringAfterLast('.', "").lowercase()) {
        "ts", "tsx" -> "TypeScript"
        else -> extension.uppercase().ifBlank { file.mimeType.orEmpty() }
    }
    return listOfNotNull(type.takeIf(String::isNotEmpty), file.sizeLabel).joinToString(" · ")
}
