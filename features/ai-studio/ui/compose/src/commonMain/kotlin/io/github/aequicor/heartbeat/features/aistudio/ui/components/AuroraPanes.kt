@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbAppName
import io.github.aequicor.heartbeat.designsystem.components.HbBrandLogo
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTabs
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowClientArea
import io.github.aequicor.heartbeat.features.aistudio.component.ProjectsSessionsComponent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.FileGroup
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.FileRow
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageAttachment
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditResult
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorFooterDescription
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorMarkForm
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageMarkBadge
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.pixelCenter
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.new_session
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.return_to_session
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.search_sessions
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AttachmentLayout as FileStyle
import ru.aequicor.uikit.workspace.ImageEditorLayout as Editor
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraChats(
    state: AiStudioScreenState,
    touch: Boolean,
    avatarVisible: Boolean,
    onAction: (AiStudioAction) -> Unit,
    onOpenSettings: () -> Unit,
    projectsSessions: ProjectsSessionsComponent,
    modifier: Modifier = Modifier,
    close: Boolean = false,
) {
    val workspaceInk = AuroraColors.current
    Column(
        modifier.fillMaxHeight().padding(end = AuroraLayout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.ControlGap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (close) {
                AuroraControl(
                    { onAction(AiStudioAction.CollapseChats) },
                    label = stringResource(Res.string.return_to_session),
                    touch = touch, background = Color.Transparent,
                ) {
                    HbIcon(HbIconGlyph.Close, tint = workspaceInk.Muted, size = AuroraLayout.Glyph)
                }
            }
            HbBrandLogo(Modifier.padding(start = AuroraLayout.ControlGap))
            Spacer(Modifier.weight(1f))
            AuroraControl(
                onOpenSettings,
                label = stringResource(Res.string.settings),
                touch = touch,
                background = Color.Transparent,
            ) {
                AiStudioIcon(AiStudioGlyph.Settings, Modifier.size(AuroraLayout.Glyph), workspaceInk.Muted)
            }
        }
        AuroraControl(
            { onAction(AiStudioAction.CreateSessionWithoutProject) },
            Modifier.fillMaxWidth(), touch = touch, round = false,
        ) {
            HbIcon(HbIconGlyph.Plus, tint = workspaceInk.Muted, size = AuroraLayout.Glyph)
            AuroraText(stringResource(Res.string.new_session), Modifier.padding(start = AuroraLayout.Space))
        }
        AuroraSearch(
            stringResource(Res.string.search_sessions),
            state.chatSearch,
            { onAction(AiStudioAction.SearchChats(it)) },
            touch,
        )
        AuroraSessionList(state, touch, onAction, projectsSessions, Modifier.weight(1f))
        if (avatarVisible) {
            AuroraControl(
                onOpenSettings,
                label = stringResource(Res.string.settings),
                touch = touch,
                background = Color.Transparent,
            ) {
                AiStudioIcon(AiStudioGlyph.User, Modifier.size(AuroraLayout.Glyph), workspaceInk.Muted)
            }
        }
    }
}

@Composable
internal fun AuroraFiles(
    state: AiStudioScreenState,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    var category by remember(state.chat?.id) { mutableStateOf(FileCategory.All) }
    val groups = remember(state.fileGroups, category) {
        if (category == FileCategory.All) state.fileGroups else state.fileGroups.mapNotNull { group ->
            val files = group.files.filter { it.isMedia == (category == FileCategory.Media) }
            group.copy(files = files).takeIf { files.isNotEmpty() }
        }
    }
    val sessionId = state.chat?.id
    val pendingEdits = state.editedImageCopyDrafts[sessionId].orEmpty()
    val canvas = if (touch) workspaceInk.DesktopCanvas else workspaceInk.ViewerSurface
    Column(modifier.fillMaxHeight().background(canvas)) {
        val projectCatalog = state.chat?.isUngrouped == false
        AuroraFilesHeader(projectCatalog, state.fileSearchVisible, touch, onAction)
        if (state.fileSearchVisible) {
            val focus = remember { FocusRequester() }
            Box(Modifier.fillMaxWidth().padding(horizontal = AuroraLayout.Space, vertical = AuroraLayout.ControlGap)) {
                AuroraSearch(
                    "Поиск по файлам", state.fileSearch, { onAction(AiStudioAction.SearchFiles(it)) }, touch,
                    inputFocus = focus,
                )
            }
            SideEffect(focus) { focus.requestFocus() }
        }
        if (!touch) {
            HbTabs(
                FileCategory.entries, category, { category = it },
                modifier = Modifier.fillMaxWidth().fileHeaderDivider(workspaceInk.ViewerDivider)
                    .padding(horizontal = AuroraLayout.Space),
                tabLabel = FileCategory::label,
                selectedContentColor = workspaceInk.DesktopInk,
                unselectedContentColor = workspaceInk.Muted,
                indicatorColor = workspaceInk.DesktopPrimaryAction,
            )
        }
        if (groups.isEmpty() && pendingEdits.isEmpty()) {
            val empty = state.fileSearch.isBlank() && category == FileCategory.All
            Box(Modifier.weight(1f)) {
                AuroraText(
                    if (empty) "В каталоге пока нет файлов" else "Файлы не найдены",
                    Modifier.padding(horizontal = AuroraLayout.PaneGap, vertical = AuroraLayout.Space),
                    color = workspaceInk.Muted,
                )
            }
        } else {
            AuroraFileList(groups, pendingEdits, touch, sessionId, state.attachmentLoadFailures, onAction, Modifier.weight(1f))
        }
    }
}

@Composable
private fun AuroraFileList(
    groups: List<FileGroup>,
    pendingEdits: List<AiStudioScreenState.EditedImageCopyDraft>,
    touch: Boolean,
    sessionId: String?,
    attachmentLoadFailures: Set<String>,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    val groupStyle = HbTypography.Label.copy(color = workspaceInk.DesktopInk)
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(AuroraLayout.Space)) {
        if (sessionId != null) {
            items(pendingEdits, key = { "edited-image-copy:${it.file.id}" }) { draft ->
                AuroraEditedImageCopyDraft(
                    draft,
                    onDownload = { onAction(AiStudioAction.DownloadEditedImageCopy(sessionId, draft.file.id)) },
                    onRetry = { onAction(AiStudioAction.RetryEditedImageCopy(sessionId, draft.file.id)) },
                )
            }
        }
        groups.forEach { group ->
            item(key = "file-group:${group.key}") {
                KitText(
                    group.title,
                    Modifier.padding(top = AuroraLayout.Space, bottom = AuroraLayout.SmallGap).semantics { heading() },
                    groupStyle,
                )
            }
            items(group.files, key = { "file:${it.id}" }) { file ->
                if (file.htmlVersions.isNotEmpty()) {
                    AuroraFileListRow(file, touch, { onAction(AiStudioAction.OpenFile(file.id)) })
                    return@items
                }
                val issue = attachmentFileIssue(
                    file.originalUri.takeUnless { file.usesSavedContent },
                    file.managedCopyPath.takeUnless { file.usesSavedContent },
                    file.id in attachmentLoadFailures,
                )
                if (issue != null) {
                    AuroraUnavailableFileRow(
                        file.name, issue,
                        Modifier.padding(horizontal = AuroraLayout.SmallGap)
                            .padding(bottom = AuroraLayout.SmallGap),
                        onRemove = sessionId?.takeIf { file.canRemove }?.let { id ->
                            { onAction(AiStudioAction.RemoveUnavailableFile(id, file.id)) }
                        },
                    )
                } else AuroraAttachmentFileMenu(
                    file.id, touch, onAction,
                    onAttach = sessionId?.takeIf { file.canRemove }?.let { id ->
                        { onAction(AiStudioAction.AttachCatalogFile(id, file.id)) }
                    },
                ) { trigger, openMenu ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AuroraFileListRow(file, touch, { onAction(AiStudioAction.OpenFile(file.id)) }, trigger.weight(1f))
                        if (!touch || sessionId != null && file.canRemove) {
                            AuroraHeaderButton(
                                "Действия файла ${file.name}", openMenu, Modifier.width(AuroraLayout.DesktopTarget),
                                contentPadding = PaddingValues(horizontal = FileStyle.MenuInset),
                            ) {
                                HbIcon(HbIconGlyph.More, tint = workspaceInk.Muted, size = AuroraLayout.LargeGlyph)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraFileListRow(file: FileRow, touch: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val metadata = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted)
    val tile = if (!touch && file.image != null) FileStyle.ImageTile else AuroraLayout.FileTile
    val height = if (touch) AuroraLayout.FileRow else if (file.image != null) FileStyle.ImageRow else FileStyle.TextRow
    AuroraHeaderButton(
        file.accessibilityLabel, onOpen, modifier.fillMaxWidth(),
        height = height, radius = AuroraLayout.ControlGap,
        contentPadding = PaddingValues(start = if (touch) Dp.Hairline else AuroraLayout.Space),
    ) {
        Box(
            Modifier.size(tile)
                .background(
                    if (touch) workspaceInk.FileTypeSurface else workspaceInk.FilePaneTile,
                    workspaceShapes.rounded(AuroraLayout.ControlGap),
                ),
            contentAlignment = Alignment.Center,
        ) {
            val extension = file.extension
            AuroraAttachmentThumbnail(file.image, Modifier.fillMaxSize()) {
                if (!touch || extension == null) {
                    HbIcon(HbIconGlyph.Document, tint = workspaceInk.DesktopWorkMuted, size = AuroraLayout.Glyph)
                } else {
                    KitText(extension, style = metadata, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(
            Modifier.weight(1f).padding(
                start = AuroraLayout.Space,
                top = AuroraLayout.Space,
                bottom = AuroraLayout.Space,
            ),
            verticalArrangement = Arrangement.spacedBy(AuroraLayout.Stroke * 2),
        ) {
            KitText(
                file.name, style = auroraLabelStyle(workspaceInk.DesktopInk),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            KitText(file.size, style = metadata)
            if (touch) file.date?.let { KitText(it, style = metadata) }
        }
    }
}

@Composable
private fun AuroraFilesHeader(projectCatalog: Boolean, searchVisible: Boolean, touch: Boolean, onAction: (AiStudioAction) -> Unit) {
    val workspaceInk = AuroraColors.current
    val height = if (touch) AuroraLayout.FileViewerHeader else FileStyle.HeaderHeight
    val target = if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopTarget
    val glyph = if (touch) AuroraLayout.RequestGlyph else AuroraLayout.Glyph
    val titleStyle = HbTypography.PaneTitle.copy(color = workspaceInk.DesktopInk)
    Row(
        Modifier.fillMaxWidth().heightIn(min = height)
            .fileHeaderDivider(AuroraColors.current.ViewerDivider)
            .padding(start = if (touch) AuroraLayout.Space else FileStyle.HeaderInset, end = AuroraLayout.Space),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
    ) {
        if (touch) {
            AuroraHeaderButton(
                "Вернуться к диалогу", { onAction(AiStudioAction.ToggleFiles(false)) },
                height = target, contentPadding = PaddingValues(horizontal = (target - glyph) / 2),
            ) {
                AiStudioIcon(AiStudioGlyph.Back, Modifier.size(glyph), workspaceInk.FileBackInk)
            }
        }
        KitText(
            if (projectCatalog) "Вложения проекта" else "Вложения сессии",
            Modifier.weight(1f), titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        AuroraHeaderButton(
            if (searchVisible) "Закрыть поиск файлов" else "Поиск файлов",
            { onAction(AiStudioAction.ShowFileSearch(!searchVisible)) },
            height = target, contentPadding = PaddingValues(horizontal = (target - glyph) / 2),
        ) {
            HbIcon(if (searchVisible) HbIconGlyph.Close else HbIconGlyph.Search,
                tint = workspaceInk.DesktopWorkMuted, size = glyph)
        }
        if (!touch) {
            AuroraHeaderButton(
                "Свернуть панель файлов", { onAction(AiStudioAction.ToggleFiles(false)) },
                height = target, contentPadding = PaddingValues(horizontal = (target - glyph) / 2),
            ) {
                HbIcon(HbIconGlyph.Close, tint = workspaceInk.DesktopWorkMuted, size = glyph)
            }
        }
    }
}

@Composable
internal fun AuroraFileLabel(file: File, modifier: Modifier = Modifier, attachmentTile: Boolean = false) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val tileSize = if (file.image == null && !attachmentTile) AuroraLayout.FileTile else AuroraLayout.TouchTarget
    val tile = if (file.image == null) Modifier.background(
        workspaceInk.Canvas, workspaceShapes.rounded(AuroraLayout.SmallRadius),
    ) else Modifier
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(tileSize).then(tile),
            contentAlignment = Alignment.Center,
        ) {
            AuroraAttachmentThumbnail(file.image, Modifier.fillMaxSize()) {
                AiStudioIcon(AiStudioGlyph.Prompts, Modifier.size(AuroraLayout.LargeGlyph), workspaceInk.Muted)
            }
        }
        Column(Modifier.padding(start = AuroraLayout.Space)) {
            AuroraText(file.name)
            AuroraText(file.kind, small = true, color = workspaceInk.Muted)
        }
    }
}

@Composable
internal fun AuroraAttachmentThumbnail(image: ImageAttachment?, modifier: Modifier, fallback: @Composable () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val preview = remember(image) {
        runCatching { image?.thumbnailBytes()?.decodeToImageBitmap() }
            .onFailure { failure ->
                println("heartbeat.aistudio: не удалось декодировать миниатюру: ${failure.message ?: failure}")
            }
            .getOrNull()
    }
    if (preview == null) fallback() else {
        Image(preview, contentDescription = null, contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.Medium,
            modifier = modifier.clip(workspaceShapes.rounded(AuroraLayout.SmallGap)))
    }
}

@Composable
internal fun AuroraViewer(
    file: File,
    touch: Boolean,
    previews: AuroraDiagramPreviews? = null,
    onSaveEditedImage: ((ImageEditResult) -> Unit)? = null,
    copyError: Boolean = false,
    onClose: () -> Unit,
) {
    val workspaceInk = AuroraColors.current
    AuroraAttachmentLayer(onClose) {
        key(file.openId) {
            if (file.image != null) {
                AuroraAttachmentImageEditor(
                    file = file,
                    onClose = onClose,
                    onApply = onSaveEditedImage,
                    actionError = if (copyError) "Не удалось сохранить копию изображения" else null,
                )
            } else CompositionLocalProvider(LocalDiagramPreviews provides previews) {
                Column(
                    Modifier.fillMaxSize().background(workspaceInk.ViewerSurface),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AuroraViewerHeader("${file.kind} · ${file.name}", touch, onClose)
                    AuroraTextPreview(file, touch, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun AuroraImageDescription(file: File) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val screenImageEditorRoles = Editor.current
    val description = remember(file.description) { ImageEditor.fromDescription(file.description) }
    if (description.text.isNotBlank()) {
        KitText(
            description.text,
            Modifier.fillMaxWidth().heightIn(max = Editor.ViewerDescriptionMaxHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = AuroraLayout.PaneGap, vertical = AuroraLayout.ControlGap),
            HbTypography.Caption.copy(color = workspaceInk.DesktopInk),
        )
    }
    if (description.marks.isEmpty()) return
    var open by remember(file.openId) { mutableStateOf(false) }
    AuroraControl(
        { open = true }, label = "Описание вложения", background = workspaceInk.ViewerSurface,
        hoverBackground = workspaceInk.WorkHover, round = false,
    ) {
        AuroraText("Описание вложения", small = true)
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(AuroraLayout.PaneGap).widthIn(max = Editor.MobileViewerDescriptionMaxWidth)
                    .fillMaxWidth().background(workspaceInk.ViewerSurface, workspaceShapes.rounded(Editor.FormRadius))
                    .padding(horizontal = HbSpacing.L).padding(top = HbSpacing.L, bottom = Editor.FormInset),
            ) {
                KitText("Описание вложения", style = HbTypography.Label.copy(
                    color = workspaceInk.DesktopInk, fontSize = Editor.FormTitle, fontWeight = FontWeight.SemiBold,
                ))
                Spacer(Modifier.height(HbSpacing.Xs))
                KitText(file.name, style = HbTypography.Label.copy(
                    color = workspaceInk.DesktopInk, fontSize = Editor.ToolSettingText,
                ), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(AuroraLayout.ContentInset))
                Column(
                    Modifier.fillMaxWidth().height(Editor.MobileViewerDescriptionHeight)
                        .background(screenImageEditorRoles.ViewerDescriptionSurface, workspaceShapes
                        .rounded(AuroraLayout.SmallRadius))
                        .verticalScroll(rememberScrollState()).padding(HbSpacing.M),
                ) {
                    if (description.text.isNotBlank()) AuroraText(description.text)
                    ImageEditorFooterDescription(
                        description.footer(), showDivider = description.text.isNotBlank(),
                        textColor = workspaceInk.DesktopInk, textSize = Editor.ToolSettingText,
                    )
                }
                Spacer(Modifier.height(HbSpacing.Xxs))
                AuroraControl(
                    { open = false },
                    Modifier.align(Alignment.End).height(Editor.ToolSize).width(Editor.FormActionWidth).border(
                        AuroraLayout.Stroke, screenImageEditorRoles.ToolMenuOutline, workspaceShapes
                            .rounded(Editor.FormFieldRadius),
                    ),
                    label = "Закрыть", background = workspaceInk.ViewerSurface, hoverBackground = workspaceInk.WorkHover,
                    round = false,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        KitText("Закрыть", style = HbTypography.Label.copy(
                            color = workspaceInk.DesktopInk, fontSize = Editor.FormText,
                            fontWeight = FontWeight.SemiBold,
                        ))
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraTextPreview(file: File, touch: Boolean, modifier: Modifier) {
    val workspaceInk = AuroraColors.current
    val text = remember(file) { file.previewText() }
    val markdown = file.markdownContent
    val monospaced = markdown == null && (file.isPatch || file.kind == "Код" || file.kind == "Таблица")
    val style = (if (monospaced) HbTypography.Code else HbTypography.Body).copy(color = workspaceInk.DesktopInk)
    val selection = rememberSelectionState()
    val inset = Modifier.padding(AuroraLayout.PaneGap)
    SelectionContainer(
        state = selection,
        modifier = modifier.widthIn(max = AuroraLayout.Composer).fillMaxWidth().verticalScroll(rememberScrollState()),
    ) {
        when {
            text == null -> AuroraText("Предпросмотр недоступен", inset)
            markdown == null -> KitText(text, inset, style)
            else -> AuroraMarkdownContent(text, markdown, selection, style, touch, inset)
        }
    }
}

@Composable
@Suppress("InjectDispatcher") // Work and publication must not wait for composition frames: an idle scene pumps none.
internal fun <T> rememberLoadedState(vararg keys: Any?, load: suspend () -> T): State<T?> {
    val state = remember { mutableStateOf<T?>(null) }
    DisposableEffect(*keys) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            state.value = load()
            Snapshot.sendApplyNotifications()
        }
        onDispose { job.cancel() }
    }
    return state
}

@Composable
@Suppress("InjectDispatcher") // Image decoding belongs to the viewer's lifetime.
internal fun AuroraImagePreview(file: File, modifier: Modifier, onMarkClick: (() -> Unit)? = null) {
    val result by rememberLoadedState(file.content) {
        withContext(Dispatchers.Default) { file.decodeAttachmentImage() }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = result?.getOrNull()
        when {
            image != null -> AuroraImagePreviewWithMarks(image, file, Modifier.fillMaxSize(), onMarkClick)
            result?.isFailure == true -> AuroraText("Не удалось открыть изображение")
        }
    }
}

@Composable
private fun AuroraImagePreviewWithMarks(
    image: ImageBitmap,
    file: File,
    modifier: Modifier,
    onMarkClick: (() -> Unit)?,
) {
    var canvas by remember { mutableStateOf(IntSize.Zero) }
    var selection by remember(file.openId) { mutableStateOf<Int?>(null) }
    val marks = remember(file.description) { ImageEditor.fromDescription(file.description).marks }
    val dimensions = IntSize(image.width, image.height)
    Box(modifier.onSizeChanged { canvas = it }) {
        Image(image, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.Medium)
        if (marks.isNotEmpty() && canvas.width > 0 && canvas.height > 0) {
            val scale = minOf(canvas.width.toFloat() / image.width, canvas.height.toFloat() / image.height)
            val width = image.width * scale
            val height = image.height * scale
            val bounds = Rect(Offset((canvas.width - width) / 2f, (canvas.height - height) / 2f), Size(width, height))
            marks.forEachIndexed { index, mark ->
                ImageMarkBadge(mark, index + 1, bounds.pixelCenter(mark.x, mark.y, dimensions)) {
                    if (onMarkClick == null) selection = index else onMarkClick()
                }
            }
            selection?.let(marks::getOrNull)?.let { mark ->
                ImageEditorMarkForm(
                    bounds.pixelCenter(mark.x, mark.y, dimensions), mark, editing = false,
                    onSave = {}, onDelete = {}, onCancel = { selection = null }, readOnly = true,
                )
            }
        }
    }
}

private fun File.decodeAttachmentImage(): Result<ImageBitmap> =
    runCatching { decodeAttachmentPreview(requireNotNull(imageBytes()), requireNotNull(image)) }

internal expect fun decodeAttachmentPreview(bytes: ByteArray, image: ImageAttachment): ImageBitmap

@Composable
private fun AuroraViewerHeader(title: String, touch: Boolean, onClose: () -> Unit) {
    val workspaceInk = AuroraColors.current
    val caption = HbWindowCaption.current
    val inset = if (touch) AuroraLayout.ContentInset else AuroraLayout.PaneGap
    val closeTarget = if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopTarget
    val titleLeft = if (caption.leftInset > Dp.Hairline) caption.leftInset + inset else inset
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(AuroraLayout.FileViewerHeader)
                .fileHeaderDivider(AuroraColors.current.ViewerDivider)
                .absolutePadding(left = titleLeft, right = inset),
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitText(
                title,
                Modifier.weight(1f),
                style = HbTypography.PaneTitle.copy(color = workspaceInk.DesktopInk),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HbWindowClientArea { clientArea ->
                AuroraControl(
                    onClose, clientArea, label = "Закрыть просмотр", touch = touch,
                    background = Color.Transparent, horizontalPadding = Dp.Hairline,
                ) {
                    Box(Modifier.size(closeTarget), contentAlignment = Alignment.Center) {
                        HbIcon(HbIconGlyph.Close, tint = workspaceInk.ViewerCloseInk, size = AuroraLayout.Glyph)
                    }
                }
            }
        }
    }
}

private fun Modifier.fileHeaderDivider(ink: Color) = drawBehind {
    drawLine(
        ink,
        Offset(0f, size.height),
        Offset(size.width, size.height),
        strokeWidth = AuroraLayout.Stroke.toPx(),
    )
}

@Composable
internal fun AuroraPanelDialog(onClose: () -> Unit, content: @Composable () -> Unit) {
    val workspaceInk = AuroraColors.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        HbDesktopFocusIndication(Modifier.fillMaxSize()) {
            val caption = HbWindowCaption.current
            Column(Modifier.fillMaxSize().background(workspaceInk.Canvas)) {
                if (caption.rightInset > Dp.Hairline) {
                    Box(
                        Modifier.fillMaxWidth().height(caption.height).padding(horizontal = AuroraLayout.PaneGap),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        KitText(
                            HbAppName,
                            style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun AuroraSearch(
    queryLabel: String,
    value: String,
    onChange: (String) -> Unit,
    touch: Boolean,
    inputFocus: FocusRequester? = null,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val focusModifier = if (inputFocus == null) Modifier else Modifier.focusRequester(inputFocus)
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopTarget)
            .background(workspaceInk.Pearl, workspaceShapes.rounded(AuroraLayout.SmallRadius))
            .padding(horizontal = AuroraLayout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HbIcon(HbIconGlyph.Search, tint = workspaceInk.Muted, size = AuroraLayout.Glyph)
        AuroraEditor(
            value, onChange,
            Modifier.weight(1f).padding(start = AuroraLayout.Space)
                .then(focusModifier).semantics { contentDescription = queryLabel },
            singleLine = true, textStyle = auroraTextStyle(), cursorBrush = SolidColor(workspaceInk.Primary),
            decorationBox = { field ->
                if (value.isEmpty()) AuroraText(queryLabel, small = true, color = workspaceInk.Muted)
                field()
            },
        )
    }
}
