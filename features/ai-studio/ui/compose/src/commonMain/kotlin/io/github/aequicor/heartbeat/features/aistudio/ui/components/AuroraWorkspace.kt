@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.LocalHbTooltipLabel
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Draft
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.ui.BindHtmlWidgetDisplay
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.new_session
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.projects_sessions
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraWorkspace(
    state: AiStudioScreenState,
    draft: StateFlow<Draft>,
    liveText: StateFlow<LiveText>,
    backdrop: AuroraBackdrop?,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    showNavigation: Boolean,
    modifier: Modifier = Modifier,
    captionOverlap: Dp = Dp.Hairline,
    caption: HbWindowCaption = HbWindowCaption.current,
    castsSidebarShadow: Boolean = false,
    startPaneSplitterOverlap: Dp = Dp.Hairline,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val chatId = state.chat?.id
    var preferredWidth by rememberSaveable { mutableStateOf(AuroraLayout.Header.value) }
    var readingResizePointerHeld by remember { mutableStateOf(false) }
    val onReadingResizePointerHeldChange = remember { { held: Boolean -> readingResizePointerHeld = held } }
    // The chat key recreates the header, so the requested focus target lives in the workspace.
    var focusedBootstrapChatId by rememberSaveable { mutableStateOf<String?>(null) }
    var subagentFocusTarget by remember { mutableStateOf<String?>(null) }
    val clearance = auroraCaptionClearance(captionOverlap)
    val frame = if (touch) {
        Modifier.auroraWindowFrame(clearance, caption.height, caption.leftInset > Dp.Hairline)
    } else {
        val shape = workspaceShapes.joined(
            topStart = AuroraLayout.ChatSurfaceRadius,
            bottomStart = AuroraLayout.ChatSurfaceRadius,
        )
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
        val shadow = if (castsSidebarShadow) {
            Modifier.dropShadow(
                shape,
                Shadow(
                    radius = AuroraLayout.ChatPanelShadowRadius,
                    color = workspaceInk.ChatPanelShadow,
                    offset = DpOffset(AuroraLayout.ChatPanelShadowOffset * direction, Dp.Hairline),
                ),
            ).dropShadow(
                shape,
                Shadow(
                    radius = AuroraLayout.ChatPanelContactRadius,
                    color = workspaceInk.ChatPanelContactShadow,
                    offset = DpOffset(AuroraLayout.Stroke * direction, Dp.Hairline),
                ),
            )
        } else Modifier
        shadow.clip(shape).auroraHeldResizeCursor(readingResizePointerHeld)
    }
    val floatingBackdrop = if (touch) null else rememberAuroraFloatingBackdrop()
    val tooltipLabel: @Composable (String) -> Unit = if (touch) LocalHbTooltipLabel.current else {
        { label -> AuroraFloatingTooltipLabel(label) }
    }
    val composer = remember(chatId, state.sessionBootstrap?.id) { ComposerFocus() }
    val surface = composer.observeChat(modifier.then(frame), LocalFocusManager.current)
    Box(if (touch) surface.auroraBackdrop(backdrop) else surface) {
        CompositionLocalProvider(
            LocalAuroraFloatingBackdrop provides floatingBackdrop,
            LocalHbTooltipLabel provides tooltipLabel,
            LocalAuroraReadingResizePointerHeldChange provides onReadingResizePointerHeldChange,
        ) {
            if (floatingBackdrop != null) {
                Box(Modifier.matchParentSize().then(floatingBackdrop.recordWallpaper()).auroraBackdrop(backdrop))
            }
            val subagent = state.subagentConversation
            val bootstrap = state.sessionBootstrap
            if (bootstrap != null) {
                key(bootstrap.id) {
                    AuroraBootstrapWorkspace(
                        state, bootstrap, touch, showNavigation, preferredWidth.dp, clearance, caption,
                        onAction, composer,
                    )
                }
            } else if (subagent != null) {
                HostedSubagentConversation(
                    subagent, state.openProtocolSubagentId ?: subagent.title, touch, clearance, onAction,
                )
            } else if (chatId != null) {
                AuroraChatHost(chatId) {
                    val chatAction: (AiStudioAction) -> Unit = { action ->
                        onAction(
                            when (action) {
                                AiStudioAction.Send -> AiStudioAction.SendChatDraft(chatId)
                                AiStudioAction.CancelTurn -> AiStudioAction.CancelChatTurn(chatId)
                                is AiStudioAction.AnswerPermission -> action.copy(chatId = chatId)
                                else -> action
                            },
                        )
                    }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val width = maxWidth
                        val corridor = preferredWidth.dp.coerceAtMost(width)
                        val gutter = (width - corridor) / 2f
                        val edge = (AuroraLayout.ContentInset - gutter).coerceAtLeast(Dp.Hairline)
                        BindHtmlWidgetDisplay(width, corridor, touch, chatAction)
                        val header = HostedHeaderOptions(
                            showNavigation = showNavigation,
                            edgeInset = edge,
                            captionClearance = headerCaptionClearance(clearance, gutter + edge),
                            caption = caption,
                            onHeaderAction = { action ->
                                if (!touch && action is AiStudioAction.OpenChat) subagentFocusTarget = action.id
                                onAction(action)
                            },
                            onDesktopTitleReady = { focus ->
                                if (subagentFocusTarget == chatId) focus.requestFocus()
                                subagentFocusTarget = null
                            },
                        )
                        val chrome = HostedChatChrome(
                            touch = touch,
                            contentWidth = preferredWidth.dp,
                            focusComposer = !touch && state.composerFocusAfterBootstrap == chatId &&
                                chatId != focusedBootstrapChatId && chatId !in state.submittingDrafts && state.request == null,
                            onAutoFocus = { focusedBootstrapChatId = chatId },
                            overlay = { list, padding, onScroll ->
                                val track = auroraTrackPadding(touch, padding, clearance, caption)
                                AuroraChatScrollbar(list, touch, track, onScroll)
                                AuroraResizeHandles(touch, width, corridor, gutter, padding, startPaneSplitterOverlap) {
                                    preferredWidth = it.value
                                }
                            },
                            header = header,
                        )
                        HostedChatViewport(state, draft, liveText, chrome, chatAction)
                    }
                }
            } else if (state.loading) {
                AuroraText("Загрузка истории…", Modifier.align(Alignment.Center))
            } else {
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space)) {
                    if (showNavigation) {
                        AuroraChip(
                            stringResource(Res.string.projects_sessions), { onAction(AiStudioAction.ExpandChats) },
                            touch = touch,
                        )
                    }
                    AuroraChip(
                        stringResource(Res.string.new_session), { onAction(AiStudioAction.CreateSessionWithoutProject) },
                        touch = touch,
                    )
                }
            }
        }
    }
}

private fun auroraTrackPadding(
    touch: Boolean,
    historyPadding: PaddingValues,
    captionClearance: Dp,
    caption: HbWindowCaption,
): PaddingValues {
    if (touch) return historyPadding
    return if (caption.leftInset > Dp.Hairline || captionClearance <= Dp.Hairline) {
        PaddingValues(vertical = AuroraLayout.FrameRadius)
    } else {
        val corner = AuroraLayout.WindowFrameRadius - AuroraLayout.FrameStroke
        PaddingValues(top = caption.height + AuroraLayout.WindowJoinBelowCaption + corner, bottom = corner)
    }
}

@Composable
private fun BoxScope.AuroraResizeHandles(
    touch: Boolean,
    viewportWidth: Dp,
    corridor: Dp,
    gutter: Dp,
    historyPadding: PaddingValues,
    startPaneSplitterOverlap: Dp,
    onWidthChange: (Dp) -> Unit,
) {
    if (touch || viewportWidth <= AuroraLayout.ReadingMinWidth) return
    val resize: (Dp) -> Unit = { requested ->
        onWidthChange(requested.coerceIn(AuroraLayout.ReadingMinWidth, viewportWidth))
    }
    val reset = { onWidthChange(AuroraLayout.Header) }
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val offset = gutter - AuroraLayout.Space
    val maxOffset = viewportWidth - AuroraLayout.Space
    val fromStart = offset.coerceIn(startPaneSplitterOverlap, maxOffset)
    val fromEnd = offset.coerceIn(AuroraReadingScrollbarGutter, maxOffset)
    AuroraResizeHandle(
        corridor, -towardsEnd, resize, reset,
        hitAreaPadding = historyPadding,
        modifier = Modifier.align(Alignment.CenterStart).offset(x = fromStart),
    )
    AuroraResizeHandle(
        corridor, towardsEnd, resize, reset,
        hitAreaPadding = historyPadding,
        modifier = Modifier.align(Alignment.CenterEnd).offset(x = -fromEnd),
    )
}

internal fun Modifier.auroraLowerLayout(touch: Boolean, corridor: Dp): Modifier =
    widthIn(max = corridor).padding(
        start = if (touch) AuroraLayout.ContentInset else Dp.Hairline,
        end = if (touch) AuroraLayout.ContentInset else Dp.Hairline,
        top = if (touch) AuroraLayout.ChromeInset else Dp.Hairline,
        bottom = if (touch) AuroraLayout.ChromeInset else AuroraLayout.DesktopComposerBottom,
    )

internal fun LazyListState.preserveReadingOnComposerResize(previousHeight: Int, nextHeight: Int) {
    if (previousHeight <= 0 || nextHeight == previousHeight) return
    if (canScrollBackward && !isScrollInProgress) {
        requestScrollToItem(firstVisibleItemIndex, firstVisibleItemScrollOffset + nextHeight - previousHeight)
    }
}

internal fun headerCaptionClearance(caption: Dp, sides: Dp): Dp =
    if (caption > Dp.Hairline) {
        (caption + AuroraLayout.HeaderCaptionGap - sides - AuroraLayout.FrameStroke).coerceAtLeast(Dp.Hairline)
    } else Dp.Hairline
