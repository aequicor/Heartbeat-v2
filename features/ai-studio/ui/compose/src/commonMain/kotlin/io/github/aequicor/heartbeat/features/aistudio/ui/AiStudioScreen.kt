@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui

import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraWorkspace as Chrome
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.aequicor.heartbeat.designsystem.foundation.HbPaneGeometry
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.features.aistudio.component.ProjectsSessionsComponent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDiagramKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentViewerState
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraBackdrop
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraAttachmentDialog
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraAttachmentPreviewWindow
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraMarkdownViewer
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraAttachmentModal
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraDiagramPreviews
import io.github.aequicor.heartbeat.features.aistudio.ui.components.previewFormat
import io.github.aequicor.heartbeat.features.aistudio.ui.components.DefaultViewerDiagramScale
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.diagramKind
import io.github.aequicor.heartbeat.features.aistudio.ui.components.BindAuroraDiagramContext
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalDiagramPreviews
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalAttachmentLoadFailures
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalHtmlPreviews
import io.github.aequicor.heartbeat.features.aistudio.ui.components.HtmlLivePage
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalExpandedHtmlPage
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalHtmlLivePage
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraHtmlViewer
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalRemovedAttachmentLinks
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraChats
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraDesktopSidebar
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraFiles
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraPaneSplitter
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraPanelDialog
import io.github.aequicor.heartbeat.features.aistudio.ui.components.HtmlMarkupDraft
import io.github.aequicor.heartbeat.features.aistudio.ui.components.attachmentImageEditSource
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraWorkspace
import io.github.aequicor.heartbeat.features.aistudio.ui.components.LocalAttachmentFolderOpener
import io.github.aequicor.heartbeat.features.aistudio.ui.components.auroraSidebarSurface
import io.github.aequicor.heartbeat.features.aistudio.ui.components.auroraHeldResizeCursor
import io.github.aequicor.heartbeat.features.aistudio.ui.components.auroraTouchFilesFrame
import io.github.aequicor.heartbeat.features.aistudio.ui.components.rememberArtifactSaveLauncher
import io.github.aequicor.heartbeat.features.aistudio.ui.components.rememberAttachmentCopyLauncher
import io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml.AuroraPlantUmlAttachmentEditor
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.resize_files_pane
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.resize_projects_sessions_pane
import io.github.aequicor.heartbeat.navigation.compose.LocalExternalFileOpener
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/** Displays the prepared Aurora workspace and forwards interactions to its Decompose component. */
@Composable
internal fun AiStudioScreen(
    state: AiStudioScreenState,
    draft: StateFlow<Draft>,
    liveText: StateFlow<LiveText>,
    backdrop: AuroraBackdrop?,
    onAction: (AiStudioAction) -> Unit,
    onOpenSettings: () -> Unit,
    avatarVisible: Boolean,
    projectsSessions: ProjectsSessionsComponent,
    modifier: Modifier = Modifier,
) {
    BindAuroraDiagramContext()
    val saveArtifact = rememberArtifactSaveLauncher { failed -> onAction(AiStudioAction.ArtifactSaveFinished(failed)) }
    LaunchedEffect(state.artifactToSave) {
        state.artifactToSave?.let(saveArtifact)
    }
    val copyFile = rememberAttachmentCopyLauncher { failed -> onAction(AiStudioAction.FileCopyFinished(failed)) }
    LaunchedEffect(state.fileToCopy) {
        state.fileToCopy?.let(copyFile)
    }
    val systemFiles = LocalAttachmentFolderOpener.current
    val externalFiles = LocalExternalFileOpener.current
    LaunchedEffect(state.fileToOpenExternally) {
        val file = state.fileToOpenExternally ?: return@LaunchedEffect
        val result = if (externalFiles != null && systemFiles?.canOpen(file) == true) {
            systemFiles.open(file, externalFiles)
        } else null
        onAction(AiStudioAction.ExternalFileOpenFinished(failed = result?.isSuccess != true))
    }
    val htmlLivePage = remember(state.chat?.id) { mutableStateOf<HtmlLivePage?>(null) }
    val htmlMarkupDrafts = remember { mutableMapOf<Pair<String?, String>, HtmlMarkupDraft>() }
    val previews = remember(state.chat?.id) { AuroraDiagramPreviews() }
    val touch = HbSizes.minimumTarget >= AuroraLayout.TouchTarget
    var paneResizePointerHeld by remember { mutableStateOf(false) }
    val onPaneResizePointerHeldChange = remember { { held: Boolean -> paneResizePointerHeld = held } }
    val splitterWidth = AuroraLayout.Space
    val splitterOverlap = splitterWidth / 2
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    var preferredSidebarWidth by rememberSaveable { mutableFloatStateOf(AuroraLayout.SidebarWithGap.value) }
    var preferredFilesWidth by rememberSaveable { mutableFloatStateOf(AuroraLayout.FilesPane.value) }
    val caption = HbWindowCaption.current
    val canvas = if (touch) AuroraColors.Canvas else AuroraColors.DesktopCanvas
    val attachmentViewer = state.attachmentViewer
    val preview = attachmentViewer?.previewFile
    val expandedHtmlPage = preview?.takeIf { it.isHtml }?.let { file ->
        htmlLivePage.value?.takeIf { it.represents(file) }
    }
    LaunchedEffect(attachmentViewer) {
        if (preview?.isHtml != true) htmlLivePage.value = null
    }
    val hiddenSemantics = Modifier.clearAndSetSemantics {
        hideFromAccessibility()
    }
    val backgroundSemantics = if (attachmentViewer != null) hiddenSemantics else Modifier
    val workspaceSemantics = if (touch && state.filesVisible) hiddenSemantics else backgroundSemantics
    val resizeCursor = if (touch) Modifier else Modifier.auroraHeldResizeCursor(paneResizePointerHeld)
    val defaultUriHandler = LocalUriHandler.current
    val fileLinkUriHandler = remember(defaultUriHandler, onAction) {
        object : UriHandler {
            override fun openUri(uri: String) {
                when (uri.substringBefore(':', "").lowercase()) {
                    "https", "http", "mailto" -> defaultUriHandler.openUri(uri)
                    else -> if (!uri.startsWith("#")) onAction(AiStudioAction.OpenAttachmentLink(uri))
                }
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides fileLinkUriHandler) {
    BoxWithConstraints(modifier.fillMaxSize().then(resizeCursor).background(canvas).imePadding()) {
        val panes = auroraPaneLayout(
            maxWidth, touch, state.filesVisible, caption, splitterWidth,
            preferredSidebarWidth.dp, preferredFilesWidth.dp,
        )
        Row(
            Modifier.fillMaxSize().then(workspaceSemantics).padding(
                start = panes.leading, end = if (touch) AuroraLayout.Space else Dp.Hairline, top = panes.top,
                bottom = if (touch) AuroraLayout.Space else Dp.Hairline,
            ),
        ) {
            if (panes.sidebar) {
                val captionCut = if (caption.leftInset > Dp.Hairline && panes.top < caption.height) {
                    (caption.leftInset - AuroraLayout.WorkspaceRailWidth).coerceAtLeast(Dp.Hairline)
                } else Dp.Hairline
                AuroraDesktopSidebar(
                    state, onAction, projectsSessions,
                    Modifier.width(panes.sidebarWidth)
                        .auroraSidebarSurface(captionCut, caption.height)
                        .padding(horizontal = AuroraLayout.Space)
                        .padding(top = AuroraLayout.NavigationBrandTop),
                )
                AuroraPaneSplitter(
                    label = stringResource(Res.string.resize_projects_sessions_pane),
                    paneWidth = panes.sidebarWidth,
                    onResize = { delta, dragStartWidth ->
                        preferredSidebarWidth = resizePane(
                            preferredSidebarWidth, delta * towardsEnd, SidebarMinWidth, panes.sidebarResizeMax,
                            dragStartWidth,
                        )
                    },
                    onReset = { preferredSidebarWidth = AuroraLayout.SidebarWithGap.value },
                    onPointerHeldChange = onPaneResizePointerHeldChange,
                    modifier = Modifier.width(splitterWidth).offset(x = splitterOverlap).zIndex(1f),
                )
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                CompositionLocalProvider(
                    LocalDiagramPreviews provides previews,
                    LocalAttachmentLoadFailures provides state.attachmentLoadFailures,
                    LocalHtmlPreviews provides state.htmlPreviews,
                    LocalHtmlLivePage provides htmlLivePage,
                    LocalExpandedHtmlPage provides expandedHtmlPage,
                    LocalRemovedAttachmentLinks provides state.removedAttachmentLinks,
                ) {
                    AuroraWorkspace(
                        state, draft, liveText, backdrop, touch, onAction, showNavigation = !panes.sidebar,
                        modifier = Modifier.fillMaxSize(),
                        captionOverlap = panes.captionOverlap,
                        caption = caption,
                        castsSidebarShadow = panes.sidebar,
                        startPaneSplitterOverlap = if (panes.sidebar) splitterOverlap else Dp.Hairline,
                    )
                }
                if (state.chatsVisible && !panes.sidebar) {
                    AuroraPanelDialog({ onAction(AiStudioAction.CollapseChats) }) {
                        AuroraChats(state, touch, avatarVisible, onAction, onOpenSettings, projectsSessions,
                            Modifier.fillMaxSize().then(workspaceSemantics).padding(AuroraLayout.Space), close = true)
                    }
                }
                if (state.filesVisible && !panes.filesAside && attachmentViewer == null) {
                    AuroraAttachmentModal({ onAction(AiStudioAction.ToggleFiles(false)) }) {
                        val panelModifier = if (touch) backgroundSemantics.auroraTouchFilesFrame()
                        else Modifier.fillMaxSize().then(backgroundSemantics)
                        AuroraFiles(state, touch, onAction, panelModifier)
                    }
                }
            }
            if (panes.filesAside) {
                AuroraPaneSplitter(
                    label = stringResource(Res.string.resize_files_pane),
                    paneWidth = panes.filesWidth,
                    onResize = { delta, dragStartWidth ->
                        preferredFilesWidth = resizePane(
                            preferredFilesWidth, delta * -towardsEnd, FilesMinWidth, panes.filesResizeMax,
                            dragStartWidth,
                        )
                    },
                    onReset = { preferredFilesWidth = AuroraLayout.FilesPane.value },
                    onPointerHeldChange = onPaneResizePointerHeldChange,
                    modifier = Modifier.padding(top = panes.filesTop).width(splitterWidth)
                        .offset(x = -splitterOverlap).zIndex(1f),
                )
                AuroraFiles(state, touch, onAction, Modifier.padding(top = panes.filesTop).width(panes.filesWidth))
            }
        }
        if (attachmentViewer is AttachmentViewerState.Markdown) {
            AuroraMarkdownViewer(attachmentViewer.document, previews, touch) {
                onAction(AiStudioAction.MarkdownViewer(it))
            }
        }
        preview?.let { file ->
            if (file.isHtml) {
                val versions = state.fileGroups.asSequence().flatMap { it.files.asSequence() }
                    .firstOrNull { row -> row.htmlVersions.any { it.id == file.openId } }?.htmlVersions.orEmpty()
                CompositionLocalProvider(
                    LocalHtmlPreviews provides state.htmlPreviews,
                    LocalRemovedAttachmentLinks provides state.removedAttachmentLinks,
                ) {
                    val markupKey = state.chat?.id to file.openId
                    val markupDraft = remember(markupKey) { htmlMarkupDrafts.getOrPut(markupKey, ::HtmlMarkupDraft) }
                    AuroraHtmlViewer(
                        file, versions, touch, markupDraft, state.chat?.id?.takeIf { state.allowsFileImport },
                        expandedHtmlPage, onAction,
                    )
                }
                return@let
            }
            val diagram = file.diagramKind?.takeIf { file.image == null }
            val source = remember(file, diagram) { diagram?.let { file.previewText() } }
            val close = { onAction(AiStudioAction.CloseViewer) }
            val editSource = attachmentImageEditSource()
            val plantUmlSource = source?.takeIf { touch && diagram == ReplyDiagramKind.PlantUml }
            val canEdit = attachmentViewer is AttachmentViewerState.Preview && state.allowsFileImport &&
                (file.image != null || plantUmlSource != null)
            val saveCopy = state.chat?.id?.takeIf { canEdit }?.let { sessionId ->
                { result: ImageEditResult ->
                    onAction(AiStudioAction.SaveViewedImageCopy(
                        sessionId, file.openId, editSource(result.png), result.name,
                        result.description.description(), result.thumbnail,
                    ))
                }
            }
            val copyError = (attachmentViewer as? AttachmentViewerState.Preview)?.copyError == true
            if (plantUmlSource != null) {
                AuroraPlantUmlAttachmentEditor(file, plantUmlSource, previews, touch, saveCopy, copyError, close)
            } else {
                if (diagram != null && source != null) {
                    ViewerDiagramRender(file.openId, diagram, source, previews)
                }
                AuroraAttachmentPreviewWindow(
                    file, previews, saveCopy, copyError,
                    sessionId = state.chat?.id,
                    onDiagramAction = onAction,
                    onClose = close,
                )
            }
        }
        val attachmentDraftId = state.sessionBootstrap?.id ?: state.chat?.id
        if (attachmentDraftId != null) {
            state.pendingAttachments[attachmentDraftId]?.firstOrNull()?.let { file ->
                AuroraAttachmentDialog(
                    attachmentDraftId, file, onAction,
                    state.attachmentErrorMessage.takeIf { state.attachmentErrorFor == attachmentDraftId },
                )
            }
        }
    }
    }
}

private class AuroraPaneLayout(
    val sidebarWidth: Dp,
    val filesWidth: Dp,
    val sidebarResizeMax: Dp,
    val filesResizeMax: Dp,
    val top: Dp,
    val captionTop: Dp,
    val captionOverlap: Dp,
    private val captionOnLeft: Boolean,
) {

    val sidebar get() = sidebarWidth > Dp.Hairline
    val filesAside get() = filesWidth > Dp.Hairline
    val leading get() = if (sidebar) Dp.Hairline else AuroraLayout.Space
    val filesTop get() = if (captionOnLeft) Dp.Hairline else captionTop
}

@Composable
private fun ViewerDiagramRender(
    openId: String,
    kind: ReplyDiagramKind,
    source: String,
    previews: AuroraDiagramPreviews,
) {
    val requestedScale by previews.viewerPixelScale.collectAsState()
    LaunchedEffect(openId, source, kind, requestedScale) {
        val scale = if (requestedScale > 0f) requestedScale else DefaultViewerDiagramScale
        try {
            previews.preview(kind.previewFormat(), source, scale)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The viewer reports the render failure supplied by the preview cache.
        }
    }
}

private fun auroraPaneLayout(
    width: Dp,
    touch: Boolean,
    filesVisible: Boolean,
    caption: HbWindowCaption,
    splitterWidth: Dp,
    preferredSidebarWidth: Dp,
    preferredFilesWidth: Dp,
): AuroraPaneLayout {
    val sidebar = !touch && width >= AuroraLayout.NavBreakpoint &&
        width >= WorkspaceMinWidth + SidebarMinWidth + splitterWidth
    val leading = if (sidebar) Dp.Hairline else AuroraLayout.Space
    val filesBreakpoint = if (sidebar) AuroraLayout.ThreePaneBreakpoint else AuroraLayout.TwoPaneBreakpoint
    val sidebarMinimum = if (sidebar) SidebarMinWidth + splitterWidth else Dp.Hairline
    val sideSpace = width - leading - WorkspaceMinWidth
    val filesAside = filesVisible && !touch && width >= filesBreakpoint &&
        sideSpace >= sidebarMinimum + FilesMinWidth + splitterWidth
    val sidebarSplitter = if (sidebar) splitterWidth else Dp.Hairline
    val filesSplitter = if (filesAside) splitterWidth else Dp.Hairline
    val paneBudget = sideSpace - sidebarSplitter - filesSplitter
    val minimumFiles = if (filesAside) FilesMinWidth else Dp.Hairline
    val sidebarWidth = if (sidebar) {
        preferredSidebarWidth.coerceIn(SidebarMinWidth, minOf(SidebarMaxWidth, paneBudget - minimumFiles))
    } else Dp.Hairline
    val filesMax = minOf(FilesMaxWidth, paneBudget - sidebarWidth)
    val filesWidth = if (filesAside) preferredFilesWidth.coerceIn(FilesMinWidth, filesMax) else Dp.Hairline
    val sidebarMax = minOf(SidebarMaxWidth, paneBudget - filesWidth)
    val filesSpace = filesWidth + filesSplitter
    val sideInset = maxOf(caption.leftInset, caption.rightInset)
    val belowCaption = sideInset > Dp.Hairline && width < sideInset + AuroraLayout.NavigationWidth
    val top = if (belowCaption) caption.height else if (touch) AuroraLayout.Space else Dp.Hairline
    val captionTop = (caption.height - top).coerceAtLeast(Dp.Hairline)
    val overlap = if (belowCaption) Dp.Hairline else auroraCaptionOverlap(caption, sidebar, filesSpace)
    return AuroraPaneLayout(
        sidebarWidth, filesWidth, sidebarMax, filesMax, top, captionTop, overlap, caption.leftInset > Dp.Hairline,
    )
}

private fun resizePane(preferred: Float, delta: Dp, minimum: Dp, maximum: Dp, dragStartWidth: Dp?): Float {
    val current = preferred.dp.coerceIn(minimum, maximum)
    val resized = ((dragStartWidth ?: current) + delta).coerceIn(minimum, maximum)
    return if (resized == current) preferred else resized.value
}

private val SidebarMinWidth = Chrome.SidebarMinWidth
private val SidebarMaxWidth = HbPaneGeometry.SidebarMax.dp
private val FilesMinWidth = HbPaneGeometry.InspectorMin.dp
private val FilesMaxWidth = HbPaneGeometry.InspectorMax.dp
private val WorkspaceMinWidth = HbPaneGeometry.SplitPaneMin.dp

private fun auroraCaptionOverlap(caption: HbWindowCaption, sidebar: Boolean, filesSpace: Dp): Dp = when {
    caption.leftInset <= Dp.Hairline ->
        (caption.rightInset - AuroraLayout.Space - filesSpace).coerceAtLeast(Dp.Hairline)
    sidebar -> Dp.Hairline
    else -> (caption.leftInset - AuroraLayout.Space).coerceAtLeast(Dp.Hairline)
}
