package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.FileRow
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.HtmlPreviewState
import kotlinx.coroutines.delay

internal val LocalHtmlInlineEnabled = compositionLocalOf { true }
internal val LocalHtmlPreviews = compositionLocalOf<Map<String, HtmlPreviewState>> { mapOf() }

@Composable
internal fun AuroraInlineHtml(
    file: File,
    replyId: String,
    touch: Boolean,
    preparing: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    val request = "reply:$replyId:${file.openId}"
    val state = LocalHtmlPreviews.current[request]
    val reflow = LocalAuroraHistoryReflow.current
    val density = LocalDensity.current
    var contentHeight by rememberSaveable(request) { mutableStateOf<Int?>(null) }
    val headerHeight = if (touch) AuroraLayout.HtmlTouchToolbarHeight else AuroraLayout.HtmlDesktopToolbarHeight
    val placeholderHeight = if (touch) AuroraLayout.HtmlInlineTouchHeight else AuroraLayout.HtmlInlineDesktopHeight
    val cardHeight = contentHeight?.takeUnless { state == HtmlPreviewState.Failed || state == HtmlPreviewState.Evicted }
        ?.let { headerHeight + it.dp }
        ?: placeholderHeight
    val shape = RoundedCornerShape(AuroraLayout.ChatSurfaceRadius)
    Column(
        Modifier.fillMaxWidth().height(cardHeight).trackReplyArrivalBlock()
            .onGloballyPositioned { visible = !it.boundsInRoot().isEmpty }
            .clip(shape).border(AuroraLayout.Stroke, AuroraColors.MessageDivider, shape)
            .background(AuroraColors.ViewerSurface),
    ) {
        HtmlAttachmentHeader(file, state, touch) {
            if (state is HtmlPreviewState.Ready && !file.htmlVersionEvicted) {
                AuroraControl(
                    { onAction(AiStudioAction.OpenArtifact(replyId, file.id)) },
                    touch = touch, background = AuroraColors.Canvas, round = false,
                ) { AuroraText("Развернуть", small = true) }
            }
        }
        val active = visible && !preparing && LocalHtmlInlineEnabled.current
        AuroraHtmlContent(
            file, request, active, onAction, Modifier.weight(1f),
            initialHeight = (placeholderHeight - headerHeight).value.toInt(),
            restoredHeight = contentHeight,
            onContentHeight = { height ->
                contentHeight?.let { previous ->
                    val delta = with(density) { (headerHeight + height.dp).roundToPx() - (headerHeight + previous.dp).roundToPx() }
                    reflow?.beforeHtmlResize(replyId, delta)
                }
                contentHeight = height
            },
        )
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
) {
    val markup = remember(file.openId) { HtmlMarkupEditor(draft) }
    val save = rememberHtmlMarkupSave(file, sessionId, markup, onAction)
    val close: () -> Unit = { if (!markup.saving) onAction(AiStudioAction.CloseViewer) }
    AuroraAttachmentLayer(close) {
        var history by remember(file.htmlArtifactId) { mutableStateOf(false) }
        val request = "viewer:${file.openId}"
        Column(Modifier.fillMaxSize().background(AuroraColors.ViewerSurface)) {
            HtmlAttachmentHeader(
                file, LocalHtmlPreviews.current[request], touch,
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
            Box(Modifier.fillMaxWidth().weight(1f).padding(if (touch) AuroraLayout.ContentInset else AuroraLayout.HtmlViewerDesktopInset)) {
                val shape = RoundedCornerShape(AuroraLayout.ChatSurfaceRadius)
                Box(Modifier.fillMaxSize().clip(shape)) {
                    AuroraHtmlContent(file, request, true, onAction, Modifier.fillMaxSize(), markup = markup.browser)
                    HtmlMarkupOverlay(markup)
                }
            }
            Box(Modifier.fillMaxWidth().height(AuroraLayout.HtmlDesktopToolbarHeight), contentAlignment = Alignment.CenterStart) {
                HtmlMarkupFooter(markup)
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
private fun AuroraHtmlContent(
    file: File,
    request: String,
    active: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    initialHeight: Int? = null,
    restoredHeight: Int? = null,
    onContentHeight: ((Int) -> Unit)? = null,
    markup: HtmlMarkupBrowser? = null,
) {
    val send by rememberUpdatedState(onAction)
    val expired = file.htmlVersionEvicted ||
        (file.htmlVersion != null && file.openId in LocalRemovedAttachmentLinks.current)
    var retry by remember(request) { mutableIntStateOf(0) }
    DisposableEffect(request, file.openId, active, expired, retry) {
        val shouldLoad = active && !expired
        if (shouldLoad) send(AiStudioAction.LoadHtmlPreview(request, file))
        onDispose { if (shouldLoad) send(AiStudioAction.ReleaseHtmlPreview(request)) }
    }
    val state = when {
        expired -> HtmlPreviewState.Evicted
        !active -> HtmlPreviewState.Loading
        else -> LocalHtmlPreviews.current[request] ?: HtmlPreviewState.Loading
    }
    Box(modifier.fillMaxWidth().background(AuroraColors.Canvas)) {
        when (state) {
            HtmlPreviewState.Loading -> HtmlAttachmentStatus("Подготавливаем HTML…")
            HtmlPreviewState.Evicted -> HtmlAttachmentStatus("Версия больше не хранится")
            HtmlPreviewState.Failed -> HtmlAttachmentStatus("Не удалось открыть HTML", canRetry = true) { retry++ }
            is HtmlPreviewState.Ready -> key(request, state.source, retry) {
                HtmlExecution(state.source, initialHeight, restoredHeight, onContentHeight, markup) { retry++ }
            }
        }
    }
}

@Composable
private fun HtmlExecution(
    source: String,
    initialHeight: Int?,
    restoredHeight: Int?,
    onContentHeight: ((Int) -> Unit)?,
    markup: HtmlMarkupBrowser?,
    onRetry: () -> Unit,
) {
    val heightAtMount = remember { restoredHeight }
    var rendered by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(rendered) {
        if (!rendered) {
            delay(HtmlLoadTimeoutMillis)
            failed = true
        }
    }
    if (failed) {
        HtmlAttachmentStatus("Не удалось запустить HTML", canRetry = true, onRetry = onRetry)
    } else {
        if (!rendered) HtmlAttachmentStatus("Загружаем HTML…")
        AuroraHtmlBrowser(
            source, Modifier.fillMaxSize(), initialHeight, onContentHeight, { rendered = true }, { failed = true }, markup,
            restoredHeight = heightAtMount,
        )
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
