package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.FileRow
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.HtmlPreviewState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentViewerState.HtmlPreviewSize
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal val LocalHtmlPreviews = compositionLocalOf<Map<String, HtmlPreviewState>> { mapOf() }

@Composable
internal fun AuroraInlineHtml(
    file: File,
    replyId: String,
    touch: Boolean,
    preparing: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    val request = "reply:$replyId:${file.openId}"
    var hasBeenVisible by remember(request) { mutableStateOf(false) }
    val reflow = LocalAuroraHistoryReflow.current
    val density = LocalDensity.current
    val inlineSizes = LocalHtmlInlineSizes.current
    val sharedPage = LocalHtmlLivePage.current
    val initialHeight = htmlInlinePlaceholderHeight(touch).value.toInt()
    val page = remember(request, initialHeight) {
        sharedPage?.value?.takeIf { it.request == request } ?: HtmlLivePage(file, request, initialHeight)
    }
    RetainHtmlBrowser(page.runtime)
    val active = hasBeenVisible && !preparing
    page.Bind(active, onAction)
    val state = LocalHtmlPreviews.current[request].withCachedPreview(page)
    val inViewer = LocalHtmlViewerFileId.current == file.openId && sharedPage?.value === page
    var measuredSize by remember(request) { mutableStateOf<HtmlPreviewSize?>(null) }
    var contentHeight by rememberSaveable(request) { mutableStateOf<Int?>(null) }
    val headerHeight = if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight
    val placeholderHeight = if (touch) AuroraLayout.HtmlInlineTouchHeight else AuroraLayout.HtmlInlineDesktopHeight
    val cardHeight = contentHeight?.takeUnless { state == HtmlPreviewState.Failed || state == HtmlPreviewState.Evicted }
        ?.let { headerHeight + it.dp }
        ?: placeholderHeight
    val shape = RoundedCornerShape(AuroraLayout.ChatSurfaceRadius)
    Column(
        Modifier.fillMaxWidth().height(cardHeight).trackReplyArrivalBlock()
            .onGloballyPositioned { if (!it.boundsInRoot().isEmpty) hasBeenVisible = true }
            .clip(shape).border(AuroraLayout.Stroke, AuroraColors.MessageDivider, shape)
            .background(AuroraColors.ViewerSurface),
    ) {
        HtmlAttachmentHeader(file, state, touch) {
            if (state is HtmlPreviewState.Ready && !file.htmlVersionEvicted) {
                AuroraControl(
                    {
                        val size = measuredSize?.let { bounds ->
                            contentHeight?.let { height -> HtmlPreviewSize(bounds.width, height) }
                        }
                        sharedPage?.value = page
                        onAction(AiStudioAction.OpenArtifact(replyId, file.id, size))
                    },
                    touch = touch, background = AuroraColors.Canvas, round = false,
                ) { AuroraText("Развернуть", small = true) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    val measured = with(density) {
                        IntSize(size.width.toDp().value.roundToInt(), size.height.toDp().value.roundToInt())
                    }
                    measuredSize = HtmlPreviewSize(measured.width, measured.height)
                    if (contentHeight == measured.height && inlineSizes[file.openId] != measured) {
                        inlineSizes[file.openId] = measured
                    }
                }
        }) {
            if (!inViewer) {
                page.content(HtmlLivePage.Options(active, contentHeight, { height ->
                    contentHeight?.let { previous ->
                        val delta = with(density) { (headerHeight + height.dp).roundToPx() - (headerHeight + previous.dp).roundToPx() }
                        reflow?.beforeHtmlResize(replyId, delta)
                    }
                    contentHeight = height
                    measuredSize?.let { inlineSizes[file.openId] = IntSize(it.width, height) }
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
    onAction: (AiStudioAction) -> Unit,
    openedPreviewSize: HtmlPreviewSize?,
) {
    val initialHeight = htmlInlinePlaceholderHeight(touch).value.toInt()
    val sharedPage = LocalHtmlLivePage.current?.value?.takeIf { it.file.openId == file.openId }
    val page = sharedPage ?: remember(file.openId, initialHeight) {
        HtmlLivePage(file, "viewer:${file.openId}", initialHeight)
    }
    RetainHtmlBrowser(page.runtime)
    page.Bind(true, onAction)
    val markup = remember(page, draft) { HtmlMarkupEditor(draft, page.markup) }
    var viewportMode by remember { mutableStateOf(HtmlViewportMode.Preview) }
    var freeSize by remember { mutableStateOf<IntSize?>(null) }
    var availableSize by remember { mutableStateOf(IntSize(960, 640)) }
    val cachedPreviewSize = LocalHtmlInlineSizes.current[file.openId]
    val previewSize = remember(file.openId, openedPreviewSize) {
        openedPreviewSize?.let { IntSize(it.width, it.height) } ?: cachedPreviewSize
    }
    var measuredPreviewSize by remember(file.openId) { mutableStateOf<IntSize?>(null) }
    val save = rememberHtmlMarkupSave(file, sessionId, markup, onAction)
    val close: () -> Unit = { if (!markup.saving) onAction(AiStudioAction.CloseViewer) }
    AuroraAttachmentLayer(close) {
        var history by remember(file.htmlArtifactId) { mutableStateOf(false) }
        val request = page.request
        Column(Modifier.fillMaxSize().background(AuroraColors.ViewerSurface)) {
            HtmlAttachmentHeader(
                file, LocalHtmlPreviews.current[request].withCachedPreview(page), touch,
                center = if (touch) ({}) else ({ HtmlMarkupToolbar(markup) }),
            ) {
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
                            background = AuroraColors.Canvas, round = false,
                        ) {
                            AuroraText("Версии", small = true)
                        }
                    }
                }
                AuroraControl(close, touch = touch, enabled = !markup.saving, background = AuroraColors.Canvas, round = false) {
                    AuroraText("Закрыть", small = true)
                }
            }
            if (touch) HtmlMarkupToolbar(markup)
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)
                .padding(if (touch) AuroraLayout.ContentInset else AuroraLayout.HtmlViewerDesktopInset)) {
                val available = IntSize(
                    maxWidth.value.roundToInt().coerceAtLeast(1),
                    maxHeight.value.roundToInt().coerceAtLeast(1),
                )
                val fallback = htmlViewportSize(viewportMode, previewSize, freeSize, available, touch)
                val measurePreview = viewportMode == HtmlViewportMode.Preview
                val viewport = measuredPreviewSize?.takeIf { measurePreview && it.width == fallback.width } ?: fallback
                SideEffect {
                    availableSize = available
                    markup.useViewport(viewport)
                }
                FittedHtmlViewport(
                    viewport, Modifier.fillMaxSize(), scrollTall = viewportMode == HtmlViewportMode.Preview,
                ) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(AuroraLayout.ChatSurfaceRadius))) {
                        page.content(
                            HtmlLivePage.Options(
                                active = true,
                                restoredHeight = (measuredPreviewSize ?: previewSize)?.height,
                                onContentHeight = if (measurePreview) {
                                    { height -> measuredPreviewSize = IntSize(fallback.width, height) }
                                } else null,
                                onAction = onAction,
                            ),
                        )
                        HtmlMarkupOverlay(markup)
                    }
                }
            }
            if (viewportMode == HtmlViewportMode.Free) {
                Box(Modifier.fillMaxWidth().padding(horizontal = AuroraLayout.ContentInset),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    HtmlViewportDimensions(freeSize ?: availableSize, !markup.saving, touch) { freeSize = it }
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .height(if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight)
                    .padding(end = AuroraLayout.ContentInset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    HtmlMarkupFooter(markup)
                }
                HtmlViewportMenu(viewportMode, !markup.saving, touch) {
                    if (it == HtmlViewportMode.Free && freeSize == null) freeSize = availableSize
                    viewportMode = it
                }
            }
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
    val number = (preview as? HtmlPreviewState.Ready)?.number ?: file.htmlVersion
    Row(
        Modifier.fillMaxWidth().height(if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight).padding(horizontal = AuroraLayout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space), verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space), verticalAlignment = Alignment.CenterVertically) {
            AuroraText(file.name, Modifier.weight(1f, fill = false), small = touch, lines = 1)
            number?.let { AuroraText("v$it", small = true, color = AuroraColors.Muted) }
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
    val expired = file.htmlVersionEvicted ||
        (file.htmlVersion != null && file.openId in LocalRemovedAttachmentLinks.current)
    val state = when {
        expired -> HtmlPreviewState.Evicted
        !active -> HtmlPreviewState.Loading
        else -> LocalHtmlPreviews.current[request].withCachedPreview(page) ?: HtmlPreviewState.Loading
    }
    if (state is HtmlPreviewState.Ready) SideEffect { page.loaded = state }
    val retryLoad = { page.retry(onAction) }
    Box(Modifier.fillMaxSize().background(AuroraColors.Canvas)) {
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
            Box(Modifier.fillMaxSize().background(AuroraColors.Canvas)) {
                HtmlAttachmentStatus("Загружаем HTML…")
            }
        }
    }
}

@Composable
private fun HtmlAttachmentStatus(label: String, canRetry: Boolean = false, onRetry: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = AuroraLayout.Glyph),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start,
    ) {
        AuroraText(label)
        if (canRetry) {
            AuroraControl(onRetry, Modifier.padding(top = AuroraLayout.Space), background = AuroraColors.ViewerSurface, round = false) {
                AuroraText("Повторить", small = true)
            }
        }
    }
}

private const val HtmlLoadTimeoutMillis = 30_000L
