package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.FileRow
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.HtmlPreviewState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import ru.aequicor.uikit.workspace.HtmlViewerLayout as Html
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

internal val LocalHtmlPreviews = compositionLocalOf<Map<String, HtmlPreviewState>> { mapOf() }

@Composable
internal fun AuroraInlineHtml(
    file: File,
    replyId: String,
    touch: Boolean,
    preparing: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val request = "reply:$replyId:${file.openId}"
    var hasBeenVisible by remember(request) { mutableStateOf(false) }
    val reflow = LocalAuroraHistoryReflow.current
    val density = LocalDensity.current
    val sharedPage = LocalHtmlLivePage.current
    val initialHeight = htmlInlinePlaceholderHeight(touch).value.toInt()
    val page = remember(request, initialHeight) {
        sharedPage?.value?.takeIf { it.request == request } ?: HtmlLivePage(file, request, initialHeight)
    }
    RetainHtmlBrowser(page.runtime)
    val active = hasBeenVisible && !preparing
    page.Bind(active, onAction)
    val state = LocalHtmlPreviews.current[request].withCachedPreview(page)
    val reveal = rememberAttachmentRevealAction(file)
    val inViewer = LocalExpandedHtmlPage.current === page
    var contentHeight by rememberSaveable(request) { mutableStateOf<Int?>(null) }
    val headerHeight = if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight
    val placeholderHeight = if (touch) AuroraLayout.HtmlInlineTouchHeight else AuroraLayout.HtmlInlineDesktopHeight
    val cardHeight = contentHeight?.takeUnless { state == HtmlPreviewState.Failed || state == HtmlPreviewState.Evicted }
        ?.let { headerHeight + it.dp }
        ?: placeholderHeight
    val shape = workspaceShapes.rounded(AuroraLayout.ChatSurfaceRadius)
    Column(
        Modifier.fillMaxWidth().height(cardHeight).trackReplyArrivalBlock()
            .onGloballyPositioned { if (!it.boundsInRoot().isEmpty) hasBeenVisible = true }
            .clip(shape).border(AuroraLayout.Stroke, workspaceInk.MessageDivider, shape)
            .background(workspaceInk.ViewerSurface),
    ) {
        HtmlAttachmentHeader(file, state, touch) {
            AttachmentRevealButton(reveal)
            if (state is HtmlPreviewState.Ready && !file.htmlVersionEvicted) {
                AuroraControl(
                    {
                        sharedPage?.value = page
                        onAction(AiStudioAction.OpenArtifact(replyId, file.id))
                    },
                    touch = touch, background = workspaceInk.Canvas, round = false,
                ) { AuroraText("Развернуть", small = true) }
            }
        }
        reveal?.error?.let {
            AuroraText(it, Modifier.padding(horizontal = AuroraLayout.ContentInset), small = true,
                color = workspaceInk.Error)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!inViewer) {
                page.content(HtmlLivePage.Options(active, contentHeight, { height ->
                    contentHeight?.let { previous ->
                        val delta = with(density) { (headerHeight + height.dp).roundToPx() - (headerHeight + previous.dp).roundToPx() }
                        reflow?.beforeHtmlResize(replyId, delta)
                    }
                    contentHeight = height
                }, onAction))
            }
        }
    }
}

@Composable
internal fun AuroraHtmlViewer(
    file: File,
    versions: List<FileRow>,
    touch: Boolean,
    draft: HtmlMarkupDraft,
    sessionId: String?,
    expandedPage: HtmlLivePage?,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceInk = AuroraColors.current
    val initialHeight = htmlInlinePlaceholderHeight(touch).value.toInt()
    val page = expandedPage ?: remember(file.openId, initialHeight) {
        HtmlLivePage(file, "viewer:${file.openId}", initialHeight)
    }
    RetainHtmlBrowser(page.runtime)
    page.Bind(true, onAction)
    val markup = remember(page, draft) { HtmlMarkupEditor(draft, page.markup) }
    var viewportMode by remember { mutableStateOf(HtmlViewportMode.Desktop) }
    var zoom by remember { mutableFloatStateOf(HtmlZoomDefault.toFloat()) }
    val deviceSizes = remember { mutableStateMapOf<HtmlViewportMode, IntSize>() }
    var availableSize by remember { mutableStateOf(IntSize(960, 640)) }
    val save = rememberHtmlMarkupSave(file, sessionId, markup, onAction)
    val reveal = rememberAttachmentRevealAction(file)
    val close: () -> Unit = { if (!markup.saving) onAction(AiStudioAction.CloseViewer) }
    AuroraAttachmentLayer(close) {
        val closeFocus = remember { FocusRequester() }
        LaunchedEffect(closeFocus) {
            if (!touch) closeFocus.requestFocus()
        }
        var history by remember(file.htmlArtifactId) { mutableStateOf(false) }
        val request = page.request
        Column(
            Modifier.fillMaxSize().background(workspaceInk.ViewerSurface).onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) return@onKeyEvent false
                close()
                true
            },
        ) {
            val viewportTools: @Composable () -> Unit = {
                HtmlViewportMenu(viewportMode, !markup.saving, touch) {
                    if (it != viewportMode) {
                        if (it == HtmlViewportMode.Free && it !in deviceSizes) deviceSizes[it] = availableSize
                        viewportMode = it
                        zoom = HtmlZoomDefault.toFloat()
                    }
                }
                HtmlViewerZoom(zoom.roundToInt(), !markup.saving, touch) { zoom = it.toFloat() }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = touch || maxWidth < Html.CompactWidth
                Column {
                    HtmlAttachmentHeader(
                        file, LocalHtmlPreviews.current[request].withCachedPreview(page), touch,
                        center = if (compact) ({}) else ({ HtmlMarkupToolbar(markup) }),
                    ) {
                        if (!compact) viewportTools()
                        HtmlMarkupSave(markup, sessionId != null, save)
                        if (versions.size > 1) {
                            HbMenu(
                                expanded = history,
                                onDismissRequest = { history = false },
                                actions = versions.map { version ->
                                    HbMenuAction(
                                        label = listOfNotNull(version.size, version.date).joinToString("  "),
                                        onClick = {
                                            if (!markup.saving && version.id != file.openId) onAction(AiStudioAction.OpenFile(version.id))
                                        },
                                        selected = version.id == file.openId,
                                    )
                                },
                                alignEnd = true,
                            ) { anchor ->
                                AuroraControl(
                                    { history = !history }, anchor, touch = touch,
                                    background = workspaceInk.Canvas, round = false,
                                ) {
                                    AuroraText("Версии", small = true)
                                }
                            }
                        }
                        AttachmentRevealButton(reveal)
                        AuroraControl(
                            close, Modifier.focusRequester(closeFocus), touch = touch, enabled = !markup.saving,
                            background = workspaceInk.Canvas, round = false,
                        ) {
                            AuroraText("Закрыть", small = true)
                        }
                    }
                    if (compact) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(horizontal = AuroraLayout.ContentInset),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
                        ) {
                            viewportTools()
                            HtmlMarkupToolbar(markup)
                        }
                    }
                    if (viewportMode != HtmlViewportMode.Desktop) {
                        Box(
                            Modifier.fillMaxWidth().padding(horizontal = AuroraLayout.ContentInset),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            HtmlViewportDimensions(
                                htmlViewportSize(viewportMode, deviceSizes[viewportMode], availableSize),
                                !markup.saving, touch,
                            ) { deviceSizes[viewportMode] = it }
                        }
                    }
                }
            }
            reveal?.error?.let {
                AuroraText(it, Modifier.padding(horizontal = AuroraLayout.ContentInset), small = true,
                    color = workspaceInk.Error)
            }
            Box(Modifier.fillMaxWidth().height(AuroraLayout.Stroke).background(workspaceInk.MessageDivider))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val available = IntSize(
                    maxWidth.value.roundToInt().coerceAtLeast(1),
                    maxHeight.value.roundToInt().coerceAtLeast(1),
                )
                val desktop = viewportMode == HtmlViewportMode.Desktop
                val nativePageZoom = desktop && supportsNativeHtmlZoom
                val viewport = htmlViewportSize(viewportMode, deviceSizes[viewportMode], available, zoom)
                SideEffect {
                    availableSize = available
                    markup.useViewport(viewport, if (nativePageZoom) zoom / HtmlZoomDefault else 1f)
                }
                FittedHtmlViewport(
                    viewport, Modifier.fillMaxSize(), desktop = desktop, zoom = zoom, touch = touch,
                    nativePageZoom = nativePageZoom,
                    onZoom = { nextZoom, scroll ->
                        if (!markup.saving) {
                            val newViewport = htmlViewportSize(viewportMode, deviceSizes[viewportMode], available, nextZoom)
                            page.markup.scrollAfterResize(scroll, newViewport)
                            zoom = nextZoom
                        }
                    },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        page.content(
                            HtmlLivePage.Options(
                                active = true,
                                restoredHeight = null,
                                onContentHeight = null,
                                onAction = onAction,
                            ),
                        )
                        HtmlMarkupOverlay(markup)
                    }
                }
            }
            HtmlMarkupFooter(markup)
        }
    }
}

@Composable
private fun HtmlAttachmentHeader(
    file: File,
    preview: HtmlPreviewState?,
    touch: Boolean,
    center: @Composable () -> Unit = {},
    tools: @Composable () -> Unit,
) {
    val workspaceInk = AuroraColors.current
    val number = (preview as? HtmlPreviewState.Ready)?.number ?: file.htmlVersion
    Row(
        Modifier.fillMaxWidth().height(if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight).padding(horizontal = AuroraLayout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space), verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space), verticalAlignment = Alignment.CenterVertically) {
            AuroraText(file.name, Modifier.weight(1f, fill = false), small = touch, lines = 1)
            number?.let { AuroraText("v$it", small = true, color = workspaceInk.Muted) }
        }
        center()
        tools()
    }
}

@Composable
internal fun AuroraHtmlContent(
    file: File,
    request: String,
    active: Boolean,
    onAction: (AiStudioAction) -> Unit,
    initialHeight: Int,
    restoredHeight: Int?,
    onContentHeight: ((Int) -> Unit)?,
    page: HtmlLivePage,
) {
    val workspaceInk = AuroraColors.current
    val expired = file.htmlVersionEvicted ||
        (file.htmlVersion != null && file.openId in LocalRemovedAttachmentLinks.current)
    val state = when {
        expired -> HtmlPreviewState.Evicted
        !active -> HtmlPreviewState.Loading
        else -> LocalHtmlPreviews.current[request].withCachedPreview(page) ?: HtmlPreviewState.Loading
    }
    if (state is HtmlPreviewState.Ready) SideEffect { page.loaded = state }
    val retryLoad = { page.retry(onAction) }
    Box(Modifier.fillMaxSize().background(workspaceInk.Canvas)) {
        when (state) {
            HtmlPreviewState.Loading -> HtmlAttachmentStatus("Подготавливаем HTML…")
            HtmlPreviewState.Evicted -> HtmlAttachmentStatus("Версия больше не хранится")
            HtmlPreviewState.Failed -> HtmlAttachmentStatus("Не удалось открыть HTML", canRetry = true, onRetry = retryLoad)
            is HtmlPreviewState.Ready -> key(request, state.source, page.attempt) {
                HtmlExecution(state.source, initialHeight, restoredHeight, onContentHeight, page, retryLoad)
            }
        }
    }
}

private fun HtmlPreviewState?.withCachedPreview(page: HtmlLivePage): HtmlPreviewState? =
    when (this) {
        null, HtmlPreviewState.Loading -> page.loaded ?: this
        else -> this
    }

@Composable
private fun HtmlExecution(
    source: String,
    initialHeight: Int,
    restoredHeight: Int?,
    onContentHeight: ((Int) -> Unit)?,
    page: HtmlLivePage,
    onRetry: () -> Unit,
) {
    val workspaceInk = AuroraColors.current
    val heightAtMount = remember { restoredHeight }
    val runtime = page.runtime
    var failed by remember { mutableStateOf(false) }
    val ready = runtime.ready && (runtime.measured || onContentHeight == null)
    LaunchedEffect(ready) {
        if (!ready) {
            delay(HtmlLoadTimeoutMillis)
            failed = true
        }
    }
    if (failed) {
        HtmlAttachmentStatus("Не удалось запустить HTML", canRetry = true, onRetry = onRetry)
    } else {
        SideEffect {
            runtime.onContentHeight = onContentHeight?.let { commit ->
                { height ->
                    commit(height)
                    runtime.measured = true
                }
            }
            runtime.onFailure = { failed = true }
        }
        AuroraHtmlBrowser(
            source, Modifier.fillMaxSize(), initialHeight, onContentHeight != null, page.markup, runtime,
            restoredHeight = heightAtMount,
        )
        if (!ready) {
            Box(Modifier.fillMaxSize().background(workspaceInk.Canvas)) {
                HtmlAttachmentStatus("Загружаем HTML…")
            }
        }
    }
}

@Composable
private fun HtmlAttachmentStatus(label: String, canRetry: Boolean = false, onRetry: () -> Unit = {}) {
    val workspaceInk = AuroraColors.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = AuroraLayout.Glyph),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start,
    ) {
        AuroraText(label)
        if (canRetry) {
            AuroraControl(onRetry, Modifier.padding(top = AuroraLayout.Space), background = workspaceInk.ViewerSurface, round = false) {
                AuroraText("Повторить", small = true)
            }
        }
    }
}

private const val HtmlLoadTimeoutMillis = 30_000L
