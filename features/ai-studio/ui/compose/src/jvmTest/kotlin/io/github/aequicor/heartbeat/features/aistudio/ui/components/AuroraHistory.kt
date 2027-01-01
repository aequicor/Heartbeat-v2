@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraOutline
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.LiveText
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Message
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences.Part
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

// Original display used by the pre-migration interaction and pixel regression tests.
@Composable
internal fun AuroraHistory(
    state: AiStudioScreenState,
    liveText: StateFlow<LiveText>,
    list: LazyListState,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    readingWidth: Dp = Dp.Infinity,
    viewportHeight: Dp = Dp.Hairline,
    tailFollow: AuroraTailFollow? = null,
    preparedHistory: AuroraCompletedDocuments? = null,
) {
    val live = state.live
    val history = state.messages
    val prepend = if (live == null) 0 else 1
    fun messageAt(index: Int): Message = if (index == 0 && live != null) live else history[index - prepend]
    val usableHeight = (viewportHeight - padding.calculateTopPadding() - padding.calculateBottomPadding())
        .coerceAtLeast(Dp.Hairline)
    val currentHeight = rememberUpdatedState(usableHeight)
    val newest = live ?: history.firstOrNull()
    val tail = tailFollow ?: remember(list) { AuroraTailFollow(list, newest?.id) }
    val initialNewestId = tail.initialNewestId
    val newestReply = newest as? Reply
    val incomingReply = newestReply?.takeUnless { it.id == initialNewestId }
    var startedLive by remember(list, newest?.id) { mutableStateOf(live != null) }
    val committedReply = rememberUpdatedState(newestReply?.id.takeIf { !touch && (startedLive || live != null) })
    SideEffect { if (live != null) startedLive = true }
    val reflow = remember(list, newest?.id, tail) {
        val openingAnchor = state.restoreAnchor.takeIf { newest?.id == initialNewestId }
        AuroraHistoryReflow(
            list, tail, openingAnchor, incomingReply?.id, committedReplyId = { committedReply.value },
        ) { currentHeight.value }
    }
    SideEffect(newest?.id, tail) {
        val preceding = if (live == null) history.getOrNull(1) else history.firstOrNull()
        val beforePrompt = if (preceding is User && preceding.id == newestReply?.promptId) {
            history.getOrNull(if (live == null) 2 else 1)?.id
        } else null
        tail.newestChanged(newest?.id, preceding?.id, beforePrompt, newestReply != null, incomingReply != null)
    }
    LaunchedEffect(list, tail) {
        snapshotFlow {
            list.canScrollBackward to list.isScrollInProgress
        }.collect { tail.observePosition() }
    }
    if (newest is Reply) {
        ObserveAuroraReplyHeight(newest, liveText, list, reflow)
    }
    val density = LocalDensity.current
    val readingBottom = remember(list) { mutableFloatStateOf(0f) }
    val insets = remember(padding, reflow, density) {
        with(density) {
            padding.withAuroraReflowInsets(
                tail = { reflow.tailPixels().toDp() },
                above = { reflow.shortHistoryTopShift.toDp() },
            )
        }
    }
    val completedDocuments = preparedHistory ?: remember(list) { AuroraCompletedDocuments() }
    val jump = state.referenceJump
    val highlight = remember(list, jump) { jump?.let(::AuroraReferenceHighlight) }
    val reducedMotion = HbTheme.motion == HbMotionPreference.Reduced
    LaunchedEffect(highlight) {
        if (jump == null || highlight == null) return@LaunchedEffect
        val index = if (jump.target.messageId == live?.id) 0 else {
            history.indexOfFirst { it.id == jump.target.messageId }.takeIf { it >= 0 }?.plus(prepend)
        } ?: return@LaunchedEffect
        highlight.show(reducedMotion) {
            val visible = list.layoutInfo.visibleItemsInfo.any { it.index == index }
            if (!jump.isEditingJump || !visible) {
                tail.userScroll()
                if (jump.isEditingJump && !reducedMotion) list.animateScrollToItem(index) else list.scrollToItem(index)
            }
        }
    }
    CompositionLocalProvider(
        LocalAuroraCompletedDocuments provides completedDocuments,
        LocalAuroraReferenceHighlight provides highlight,
        LocalAuroraHistoryReflow provides reflow,
    ) {
        LazyColumn(
            modifier = modifier.clipToBounds().nestedScroll(reflow).onGloballyPositioned {
                readingBottom.floatValue =
                    it.positionInRoot().y + it.size.height - with(density) { insets.calculateBottomPadding().toPx() }
            }.graphicsLayer { translationY = reflow.activeWorkViewportOffset() },
            state = list,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(
                if (touch) AuroraLayout.MessageGap else Dp.Hairline, Alignment.Top,
            ),
            contentPadding = insets,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(
                count = history.size + prepend,
                key = { messageAt(it).id },
                contentType = { if (messageAt(it) is User) "user" else "reply" },
            ) { index ->
                val message = messageAt(index)
                val older = history.getOrNull(index + 1 - prepend)
                val stream = liveText.takeIf { message.id == live?.id }
                val paddingBefore = Modifier.padding(top = message.auroraGapBefore(older, touch))
                AuroraReplyArrival(message, newestReply, stream, reflow, readingBottom, paddingBefore) { row ->
                    AuroraMessageRow(
                        message, state.expandedWork, state.expandedSteps, state.expandedEvents,
                        touch, onAction, readingWidth, reflow, modifier = row, liveText = stream,
                    )
                }
            }
        }
    }
}

private const val ReplyArrivalMillis = 960

@Composable
private fun AuroraReplyArrival(
    message: Message,
    newestReply: Reply?,
    liveText: StateFlow<LiveText>?,
    reflow: AuroraHistoryReflow,
    readingBottom: State<Float>,
    modifier: Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val reply = newestReply?.takeIf { it.id == message.id }
    val tail = reflow.tail
    if (reply?.status == ReplyStatus.Working &&
        (!reply.interim.isNullOrBlank() || reply.steps.any { !it.result.isNullOrBlank() })
    ) {
        // The result is already visible in the work line; promotion must not start another sweep.
        SideEffect { tail.workTextShown(reply.id) }
    }
    val progress = if (reply != null && HbTheme.motion != HbMotionPreference.Reduced) {
        remember(reply.id) { Animatable(0f) }
    } else null
    val revealReady = reply != null && tail.revealsReply(reply.id)
    if (progress != null && reply != null) {
        DisposableEffect(tail, reply.id) {
            // A lazy row can leave the composition while its viewport stays alive.
            onDispose { tail.finishReplyArrival(reply.id) }
        }
        if (revealReady) LaunchedEffect(progress, tail) {
            progress.animateTo(1f, tween(ReplyArrivalMillis, easing = LinearEasing))
            tail.finishReplyArrival(reply.id)
        }
    }
    val drawRow = if (reply == null) modifier else Modifier.drawWithContent {
        val live = liveText?.value
        val storedAnswerPlaced = reply.hasPlacedAnswer(reflow)
        val hasAnswer = storedAnswerPlaced || (live?.replyId == reply.id && live.text.isNotBlank())
        val completedAnswer = storedAnswerPlaced && reply.status == ReplyStatus.Completed
        if (hasAnswer && tail.waitsForReplyArrival(reply.id, size.height.toInt(), progress != null, completedAnswer)) {
            return@drawWithContent
        }
        drawContent()
    }.then(modifier)
    // Create the arrival trackers unconditionally; the progress gate lives in the draw-phase
    // `front` lambda so the 960 ms sweep does not recompose the message subtree every frame.
    val origin = if (progress != null) remember(message.id) { mutableFloatStateOf(0f) } else null
    val rowBottom = if (progress != null) remember(message.id) { mutableFloatStateOf(0f) } else null
    val front = if (origin != null && rowBottom != null && progress != null) remember(message.id, tail, readingBottom) {
        {
            if (progress.value >= 1f || !tail.revealsReply(message.id)) Float.POSITIVE_INFINITY
            else {
                val visibleHeight = (minOf(readingBottom.value, rowBottom.floatValue) - origin.floatValue)
                    .coerceAtLeast(0f)
                origin.floatValue + progress.value * visibleHeight
            }
        }
    } else null
    val paint = remember(front, tail, message.id) {
        front?.let { ReplyArrivalPaint({ tail.revealsReply(message.id) }, it) }
    }
    val row = if (origin == null || rowBottom == null) drawRow else drawRow.onGloballyPositioned {
        origin.floatValue = it.positionInRoot().y
        rowBottom.floatValue = origin.floatValue + it.size.height
    }
    CompositionLocalProvider(LocalAuroraReplyArrival provides paint) {
        content(row)
    }
}

@Composable
private fun ObserveAuroraReplyHeight(
    reply: Reply, liveText: StateFlow<LiveText>, list: LazyListState, reflow: AuroraHistoryReflow,
) {
    val current by rememberUpdatedState(reply)
    val id = reply.id
    LaunchedEffect(id, list, reflow, liveText) {
        snapshotFlow {
            val layout = list.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == 0 && it.key == id }
            row?.let {
                val viewport = layout.viewportSize.height - layout.beforeContentPadding - layout.afterContentPadding
                Triple(it.size, viewport, current.hasPlacedAnswer(reflow))
            }
        }.collect { measured ->
            if (measured != null) {
                val live = liveText.value
                val hasAnswer = measured.third || (live.replyId == id && live.text.isNotBlank())
                val completedAnswer = measured.third && current.status == ReplyStatus.Completed
                if (!reflow.ownsWorkResize(id)) {
                    reflow.tail.observeReplyHeight(id, measured.first, measured.second, hasAnswer, completedAnswer)
                }
            }
        }
    }
}

private fun Reply.hasPlacedAnswer(reflow: AuroraHistoryReflow): Boolean =
    text.isNotBlank() && (historyContent?.plain != false || !reflow.isPreparingIncomingAnswer(id))

@Composable
private fun AuroraMessageRow(
    message: Message,
    expandedWork: Set<String>,
    expandedSteps: Set<String>,
    expandedEvents: Set<String>,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    readingWidth: Dp,
    reflow: AuroraHistoryReflow,
    modifier: Modifier = Modifier,
    liveText: StateFlow<LiveText>? = null,
) {
    var workAccessVisible by remember(message.id) { mutableStateOf(false) }
    val selection = rememberSelectionState()
    val workMenu = if (message is Reply) remember(message.id) { AuroraWorkMenu() } else null
    val onMenuAction: (AiStudioAction) -> Unit = { action ->
        workMenu?.beforeDisclosure?.invoke(action)
        onAction(action)
    }
    val workAction = (message as? Reply)?.fullDisclosureAction(
        message.id in expandedWork, expandedSteps, expandedEvents, onMenuAction,
    )
    val extraWidth = if (!touch && readingWidth.value.isFinite()) {
        (readingWidth - AuroraLayout.Header).coerceAtLeast(Dp.Hairline)
    } else Dp.Hairline
    val revision = when (message) {
        is User -> message.revisionId
        is Reply -> message.revisionId
    }
    val referenceSource = AuroraReferenceSelection(message.id, Kind.Message, revisionId = revision)
    val rawText = when (message) {
        is User -> message.references?.originalText ?: message.text
        is Reply -> message.text
    }
    val geometry = if (reflow.commitsReplyHeight(message.id)) {
        Modifier.auroraCommitReplyHeight(message.id, reflow) { selection.selectedTexts.isNotEmpty() }
    } else Modifier
    val row = remember(referenceSource, selection) { AuroraReferenceRow(referenceSource, selection) }
    // Clipboard mapping also needs the source region without a desktop reference menu.
    CompositionLocalProvider(LocalAuroraReferenceRow provides row) {
        AuroraMessageMenu(
            message, touch, onMenuAction, readingWidth, AuroraLayout.Transcript + extraWidth,
            selection, modifier.then(geometry).zIndex(if (workAccessVisible) 1f else 0f), liveText,
            workMenu = workMenu, workAction = workAction,
        ) { hoverOverMenu ->
            AuroraReferenceRegion(referenceSource, rawText, selection) {
                when (message) {
                    is User -> AuroraUserBubble(message, touch, onAction, selection, extraWidth)
                    is Reply -> if (message.showArchivedAnswer(liveText)) {
                        AuroraArchivedAnswer(message, touch, onAction, selection, reflow, extraWidth)
                        if (workAccessVisible) SideEffect { workAccessVisible = false }
                    } else AuroraAgentMessage(
                        message, message.id in expandedWork, expandedSteps, expandedEvents, touch, onAction,
                        liveText = liveText, selection = selection, hoverOverMenu = hoverOverMenu,
                        reflow = reflow,
                        onWorkAccessVisibility = { workAccessVisible = it },
                        workMenu = workMenu,
                        extraWidth = extraWidth,
                    )
                }
            }
        }
    }
}

@Composable
private fun Reply.showArchivedAnswer(liveText: StateFlow<LiveText>?): Boolean {
    val answerOnly = status == ReplyStatus.Completed && steps.isEmpty() && liveText == null
    // Replies that started live retain their existing selection and resize animation at completion.
    return remember(id) { answerOnly } && answerOnly
}

@Composable
private fun AuroraArchivedAnswer(
    reply: Reply, touch: Boolean, onAction: (AiStudioAction) -> Unit, selection: SelectionState,
    reflow: AuroraHistoryReflow, extraWidth: Dp,
) {
    val workspaceInk = AuroraColors.current
    val outline = HbAuroraOutline(workspaceInk.AgentMessage, workspaceInk.MessageOutline, AuroraLayout.MessageRadius)
    val reveal = rememberArchiveReveal(reply, reflow, archive = true)
    Box(
        Modifier.widthIn(max = AuroraLayout.AgentBubble + extraWidth)
            .focusGroup().auroraReplySurfaceArrival(touch).then(outline)
            .trackReplyHeight(reply, reflow, selection, reply.historyContent?.plain == false, reveal),
    ) {
        AuroraReplyAnswer(
            reply, touch, onAction, null, selection, false, {}, reflow.viewportHeight, reveal,
            keepStartDuringResize = reflow.tail.keepsReplyStart(reply.id),
            extraWidth = extraWidth,
        )
    }
}

@Composable
internal fun AuroraUserBubble(
    user: User, touch: Boolean, onAction: (AiStudioAction) -> Unit, selection: SelectionState, extraWidth: Dp = Dp.Hairline,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val sending = user.delivery == Delivery.Sending
    var resizeDelivery by remember(user.id) { mutableStateOf(sending) }
    if (sending && !resizeDelivery) SideEffect { resizeDelivery = true }
    val deliveryMotion = if (resizeDelivery || sending) {
        Modifier.auroraHeightMotion(HbMotions.Default.ordinaryTransitionMs, finalResize = false) {
            if (!sending) resizeDelivery = false
        }
    } else Modifier
    val surface = if (user.delivery == Delivery.Failed) {
        HbAuroraOutline(workspaceInk.User, workspaceInk.Error, AuroraLayout.MessageRadius)
    } else {
        Modifier.background(workspaceInk.User, workspaceShapes.rounded(AuroraLayout.MessageRadius))
    }
    val references = user.references
    val referenceInteraction = LocalAuroraReferenceInteraction.current
    val textPresent = user.text.isNotEmpty() || references?.hasQuotes == true
    val attachmentLayout = !touch && user.files.isNotEmpty()
    val measureTimestampTail = textPresent || user.files.isNotEmpty()
    val inlineTime = user.delivery == Delivery.Sent && measureTimestampTail
    val width = if (!touch && user.files.isEmpty()) AuroraLayout.DesktopMessageBubble else AuroraLayout.UserBubble
    val horizontalInset = when {
        touch -> AuroraLayout.ContentInset
        attachmentLayout -> AuroraLayout.MessageAttachmentInset
        else -> AuroraLayout.DesktopMessageHorizontalInset
    }
    val desktopDeliveryError = !touch && user.delivery == Delivery.Failed
    val top = when {
        touch -> AuroraLayout.Space
        desktopDeliveryError -> AuroraLayout.DesktopCompactMessageTopInset
        attachmentLayout -> AuroraLayout.MessageAttachmentInset
        else -> AuroraLayout.DesktopMessageVerticalInset
    }
    val bottom = when {
        touch -> null
        desktopDeliveryError -> AuroraLayout.DesktopCompactMessageBottomInset
        attachmentLayout -> AuroraLayout.MessageAttachmentInset
        else -> AuroraLayout.DesktopMessageVerticalInset
    }
    AuroraMessageTimestamp(
        user.time,
        inlineAllowed = inlineTime,
        textSetsWidth = user.files.isEmpty() && textPresent && references == null && user.markdownContent.plain,
        modifier = Modifier.widthIn(max = width + extraWidth).then(surface).then(deliveryMotion).padding(
            start = horizontalInset, end = horizontalInset, top = top,
        ),
        bottomPadding = bottom,
        status = { AuroraDeliveryStatus(user, touch) },
    ) { onTextLayout ->
        val gap = if (attachmentLayout) AuroraLayout.MessageAttachmentGap else AuroraLayout.SmallGap
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            user.files.forEachIndexed { index, file ->
                val open = { onAction(AiStudioAction.OpenFile(file.openId)) }
                val attachmentTail = measureTimestampTail && !textPresent && index == user.files.lastIndex
                if (attachmentLayout) {
                    AuroraMessageAttachment(file, onAction, open, measureTimestampTail = attachmentTail)
                } else {
                    val issue = messageAttachmentSourceIssue(file)
                    if (issue?.blocksPreview(file) == true) {
                        AuroraUnavailableFileRow(file.name, issue)
                    } else {
                        AuroraControl(
                            open, modifier = if (attachmentTail) Modifier.attachmentTimestampTail() else Modifier,
                            touch = touch, background = Color.Transparent, round = false,
                        ) {
                            AuroraFileLabel(file, Modifier.padding(vertical = AuroraLayout.SmallGap))
                        }
                    }
                }
            }
            references?.reply?.let { source ->
                AuroraReplyReference(source, onOpen = { referenceInteraction?.jump(source) })
            }
            if (references?.hasQuotes == true) UserSelection(selection) {
                val lastVisiblePart = references.nodes.indexOfLast { it !is Part.Text || it.value.isNotEmpty() }
                Column(verticalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap)) {
                    references.nodes.forEachIndexed { index, part ->
                        when (part) {
                            is Part.Text -> if (part.value.isNotEmpty()) {
                                CompositionLocalProvider(LocalAuroraReferenceSourceOffset provides part.sourceOffset) {
                                    AuroraUserMarkdown(
                                        part.value, part.markdownContent, touch,
                                        measureTimestampTail = measureTimestampTail && index == lastVisiblePart,
                                    )
                                }
                            }
                            is Part.Quote -> AuroraQuoteReference(
                                part.reference, touch, onOpen = { referenceInteraction?.jump(part.reference) },
                            )
                        }
                    }
                }
            } else if (textPresent) UserSelection(selection) {
                AuroraUserMarkdown(
                    user.text, user.markdownContent, touch,
                    measureTimestampTail = measureTimestampTail, onTextLayout = onTextLayout,
                )
            }
        }
    }
}

@Composable
private fun UserSelection(selection: SelectionState, content: @Composable () -> Unit) {
    ProvideRichSelectionClipboard(selection) { SelectionContainer(state = selection, content = content) }
}

@Composable
private fun AuroraDeliveryStatus(user: User, touch: Boolean) {
    val workspaceInk = AuroraColors.current
    when (user.delivery) {
        Delivery.Failed -> if (touch) AuroraTouchDeliveryError(user.error) else AuroraDesktopDeliveryError(user.error)
        Delivery.Sending -> AuroraText("Отправляем…", small = true, color = workspaceInk.MessageMuted)
        Delivery.Sent -> Unit
    }
}

@Composable
private fun AuroraDesktopDeliveryError(error: String?) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val reason = error?.takeIf { it.isNotBlank() }
    val style = auroraTimestampStyle().copy(color = workspaceInk.Error)
    var focused by remember { mutableStateOf(false) }
    val focus = if (focused && HbFocusIndication.keyboardNavigation) {
        Modifier.border(AuroraLayout.Stroke, workspaceInk.Primary, workspaceShapes.rounded(AuroraLayout.SmallRadius))
    } else Modifier
    HbTooltip(reason.orEmpty(), enabled = reason != null) {
        Row(
            focus.onFocusChanged { focused = it.isFocused }.focusable(enabled = reason != null),
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitText("Ошибка отправки", style = style)
            if (reason != null) KitText("ⓘ", style = style)
        }
    }
}

@Composable
private fun AuroraTouchDeliveryError(error: String?) {
    val workspaceInk = AuroraColors.current
    AuroraMenu(listOf(HbMenuAction(error.orEmpty(), {}, enabled = false))) { trigger, open ->
        AuroraControl(
            open, trigger, label = "Причина ошибки отправки", touch = true,
            background = Color.Transparent, round = false,
        ) {
            AuroraText("Ошибка отправки  ⓘ", small = true, color = workspaceInk.Error)
        }
    }
}

@Composable
internal fun AuroraAgentMessage(
    incomingReply: Reply,
    expanded: Boolean,
    expandedSteps: Set<String>,
    expandedEvents: Set<String>,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    liveText: StateFlow<LiveText>? = null,
    selection: SelectionState = rememberSelectionState(),
    hoverOverMenu: Boolean = false,
    reflow: AuroraHistoryReflow? = null,
    onWorkAccessVisibility: (Boolean) -> Unit = {},
    workMenu: AuroraWorkMenu? = null,
    extraWidth: Dp = Dp.Hairline,
) {
    val workSelections = remember(incomingReply.id) { AuroraWorkResultSelections() }
    val reply = workSelections.keepSelectedRevision(incomingReply)
    val finished = reply.status != ReplyStatus.Working
    val hasWork = reply.steps.isNotEmpty()
    val focus = remember(reply.id) { AuroraWorkAccess(liveText != null) }
    val desktopHistory = hasWork && finished && !touch
    val workTitle = if (desktopHistory) auroraWorkTitle(reply.steps.size) else null
    val headerMinWidth = if (workTitle != null) auroraWorkHeaderMinWidth(workTitle) else Dp.Hairline
    val headerSelection = if (desktopHistory) rememberSelectionState() else null
    val scope = rememberCoroutineScope()
    val clearance = if (desktopHistory && reflow != null) {
        rememberAuroraWorkHeaderClearance(focus.headerHeight, expanded)
    } else null
    val lowerWork = remember(reply.id) { AuroraLowerWorkBuffer(reply.id) }
    val latestReply by rememberUpdatedState(reply)
    val canHoldLowerWork = !finished && !touch && HbTheme.motion != HbMotionPreference.Reduced
    val onToggle = {
        focus.beforeToggle(reply.id, clearance, reflow, scope)
        onAction(AiStudioAction.ToggleWork(reply.id))
    }
    RestoreAuroraWorkFocus(focus, hasWork, expanded, finished)

    var accessFocused by remember { mutableStateOf(false) }
    var headerTextFocused by remember { mutableStateOf(false) }
    val visibleFocus = (accessFocused || headerTextFocused) && HbFocusIndication.keyboardNavigation
    val reveal = if (headerSelection != null) {
        val hovered by focus.hover.collectIsHoveredAsState()
        rememberAuroraWorkReveal(
            hovered,
            hoverOverMenu,
            expanded || visibleFocus,
            selection.selectedTexts.isNotEmpty() || headerSelection.selectedTexts.isNotEmpty(),
        )
            .takeIf { it.drawn }
    } else null
    val accessVisible = reveal != null
    val surface = focus.replySurface(
        expandedHistory = desktopHistory && expanded,
        headerOpacity = reveal?.let { header -> { header.opacity.value } },
    )
    val hoverTarget = if (desktopHistory) Modifier.hoverable(focus.hover) else Modifier
    val roomAbove = if (clearance != null) Modifier.auroraWorkHeaderClearance(clearance) else Modifier
    SideEffect {
        workMenu?.beforeDisclosure = { action ->
            when {
                action is AiStudioAction.ToggleWork ||
                    action is AiStudioAction.SetWorkExpanded && action.stepId == null && action.expanded != expanded ->
                    focus.beforeToggle(reply.id, clearance, reflow, scope)
                action is AiStudioAction.SetWorkExpanded ->
                    reflow?.beforeToggle(
                        reply.id, focus.displayedHistoryHeight, focus.answerHeight.displayed, null, scope,
                        keepVisualTop = !touch && action.eventId != null,
                    )
                else -> Unit
            }
        }
        onWorkAccessVisibility(accessVisible)
        focus.restoreEventAnchor(expandedEvents, reply.id, reflow, scope, keepVisualTop = !touch || !finished)
    }
    Box(focus.group(modifier.widthIn(max = AuroraLayout.AgentBubble + extraWidth).then(roomAbove)).then(hoverTarget)) {
        if (workTitle != null) {
            Box(Modifier.matchParentSize()) {
                AuroraWorkKeyboardAccess(
                    workTitle, expanded, focus.requester, { accessFocused = it }, onToggle,
                )
            }
        }
        AuroraAgentMessageBody(
            reply, expanded, touch, onAction, onToggle, liveText,
            selection, focus, reflow, expandedEvents, extraWidth,
            modifier = surface.widthIn(min = headerMinWidth),
        ) { fadingPromotedWork ->
            CompositionLocalProvider(LocalAuroraWorkResultSelections provides workSelections) {
                val visibleSteps = if (canHoldLowerWork) lowerWork.visibleSteps(reply.steps) else reply.steps
                val timelineReply = if (visibleSteps === reply.steps) reply else reply.copy(steps = visibleSteps)
                val timelineExpandedSteps = if (canHoldLowerWork) lowerWork.visibleExpandedSteps(expandedSteps)
                else expandedSteps
                val timelineExpandedEvents = if (canHoldLowerWork) lowerWork.visibleExpandedEvents(expandedEvents)
                else expandedEvents
                AuroraWorkTimeline(
                    timelineReply, timelineExpandedSteps, timelineExpandedEvents, touch,
                    onAction = { action ->
                        if (action is AiStudioAction.ToggleWorkEvent && reflow != null) {
                            lowerWork.flushForLowerDisclosure(action.stepId)
                            val input = reflow.tail.inputGeneration
                            focus.expectEventDisclosure(action, expandedEvents, input)
                            if (canHoldLowerWork && reply.steps.any { step ->
                                    step.id == action.stepId && step.events.any { event ->
                                        event.id == action.eventId &&
                                            (event.kind == WorkEventKind.Search || event.operation == ToolOperation.READ)
                                    }
                                }
                            ) {
                                lowerWork.hold(reply.steps, action.stepId, expandedSteps, expandedEvents, scope) {
                                    val latest = latestReply
                                    if (latest.status == ReplyStatus.Working &&
                                        lowerWork.visibleSteps(latest.steps) != latest.steps
                                    ) {
                                        focus.historyHeight.applyingWorkBatch = true
                                        reflow.beforeWorkBatch(
                                            reply.id, focus.displayedHistoryHeight, focus.answerHeight.displayed,
                                            scope, input,
                                        )
                                    }
                                }
                            }
                        }
                        if (action is AiStudioAction.ToggleStep) lowerWork.flushForLowerDisclosure(action.stepId)
                        onAction(action)
                    },
                    onDisclosure = {
                        reflow?.beforeToggle(
                            reply.id, focus.displayedHistoryHeight, focus.answerHeight.displayed, null, scope,
                        )
                    },
                    workMenu = workMenu.takeUnless { touch },
                    stageAnimations = focus.stageAnimations,
                    fadingPromotedWork = fadingPromotedWork,
                )
            }
        }
        if (reveal != null && headerSelection != null && workTitle != null) {
            Box(Modifier.matchParentSize()) {
                AuroraDesktopWorkHeader(
                    workTitle, expanded, visibleFocus, focus.hover, headerSelection, reveal, onToggle,
                    onTextFocus = { headerTextFocused = it },
                    modifier = Modifier.onSizeChanged { focus.headerHeight = it.height },
                    workMenu = workMenu,
                )
            }
        }
    }
}

@Composable
private fun AuroraAgentMessageBody(
    reply: Reply,
    expanded: Boolean,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    onToggle: () -> Unit,
    liveText: StateFlow<LiveText>?,
    selection: SelectionState,
    focus: AuroraWorkAccess,
    reflow: AuroraHistoryReflow?,
    expandedEvents: Set<String>,
    extraWidth: Dp,
    modifier: Modifier = Modifier,
    work: @Composable (fadingPromotedWork: Boolean) -> Unit,
) {
    val finished = reply.status != ReplyStatus.Working
    val finalResize = finished && focus.continuedFromStream
    val canPromote = !touch && reflow != null && HbTheme.motion != HbMotionPreference.Reduced
    val promotion = remember(reply.id) { if (canPromote && !finished) AuroraReplyPromotion() else null }
    val density = LocalDensity.current
    val initial = remember(reply.status, promotion) {
        with(density) {
            val hasFiles = reply.result != null || reply.artifacts.isNotEmpty()
            val leadingFiles = reply.result != null || reply.artifacts.any { !it.isHtml }
            val inset = if (hasFiles) AuroraLayout.MessageAttachmentInset else AuroraLayout.DesktopMessageHorizontalInset
            val top = if (hasFiles) AuroraLayout.MessageAttachmentInset else AuroraLayout.Space
            val gap = if (leadingFiles) AuroraLayout.MessageAttachmentGap else Dp.Hairline
            promotion?.takeIf { canPromote && !expanded && finalResize && reply.status == ReplyStatus.Completed }?.startingHeights(
                reply, inset.roundToPx(), top.roundToPx() + gap.roundToPx(),
                AuroraLayout.DesktopMessageHorizontalInset.roundToPx(),
            )
        }
    }
    val standalonePromotion = initial?.work == 0
    if (initial?.animatesStandalone == true) LaunchedEffect(initial) { initial.settleStandalone() }
    val animateWork = !touch && HbTheme.motion != HbMotionPreference.Reduced
    var showedLiveWork by remember(reply.id) { mutableStateOf(false) }
    if (!finished && reply.steps.isNotEmpty() && !showedLiveWork) SideEffect { showedLiveWork = true }
    val collapseStart = remember(reply.id, reply.status) {
        (initial?.work ?: focus.displayedHistoryHeight)
            .takeIf { animateWork && showedLiveWork && finished && !expanded && reply.steps.isNotEmpty() && it > 0 }
    }
    val collapseProgress = remember(collapseStart) { mutableFloatStateOf(1f) }
    var collapsingWork by remember(collapseStart) { mutableStateOf(collapseStart != null) }
    val collapse = collapseProgress.takeIf { collapsingWork }
    val collapsingPromotion = initial != null && !standalonePromotion && collapsingWork
    val scope = rememberCoroutineScope()
    val dividerHeight = with(density) { AuroraLayout.Stroke.roundToPx() }
    val disclosure = rememberAuroraWorkDisclosure(reply, expanded, finalResize, collapsingWork) { progress ->
        if (!touch && focus.timelineHeight > 0 && reflow?.ownsWorkResize(reply.id) == true) {
            // The lazy list reads its anchor before measuring children. Apply the matching
            // scroll offset in the animation frame so the header stays under the pointer.
            val height = (focus.timelineHeight * progress).roundToInt() + dividerHeight
            reflow.workResized(reply.id, height, scope, settled = false)
        }
    }
    SideEffect(initial) {
        if (initial != null) {
            if (!standalonePromotion) {
                focus.historyHeight.openingFrame = initial.work
                focus.answerHeight.openingFrame = initial.answer
            }
            reflow?.tail?.keepPromotedReplyVisible(reply.id)
        }
    }
    // While the turn runs, a tail message with work above is an interim result inside the work
    // line, not the final answer; do not stream it into the answer bubble until stopReason.
    val answerLive = liveText.takeUnless { finished || reply.steps.isNotEmpty() || reply.interim != null }
    val tracksHeight = answerLive != null || finalResize || initial?.animatesStandalone == true ||
        reply.historyContent?.plain == false
    val reveal = rememberArchiveReveal(reply, reflow, archive = false)
    val surface = Modifier.auroraReplySurfaceArrival(touch)
        .then(modifier)
        .trackReplyHeight(reply, reflow, selection, tracksHeight, reveal)
    val onResizeEnd = { if (finalResize) focus.finishStreamResize() }
    val applyingDisclosure = reflow != null && focus.isApplyingEventDisclosure(expandedEvents, reflow.tail.inputGeneration)
    CompositionLocalProvider(
        LocalAuroraReplyPromotion provides promotion.takeUnless { finished },
        LocalAuroraPromotedReplyHeights provides initial,
    ) {
        AuroraReplyLayout(
            history = {
                if (!standalonePromotion) AuroraReplyWork(
                    reply, expanded, touch, onToggle, focus, reflow, finalResize,
                    onResizeEnd = {
                        collapsingWork = false
                        onResizeEnd()
                    },
                    promotion = initial.takeIf { collapsingPromotion },
                    disclosure = disclosure,
                    finishCollapse = collapse,
                    work = work,
                )
            },
            answer = {
                AuroraReplyAnswer(
                    reply, touch, onAction, answerLive, selection, finalResize, onResizeEnd,
                    viewportHeight = reflow?.viewportHeight ?: Dp.Hairline,
                    archiveReveal = reveal,
                    keepStartDuringResize = reflow?.tail?.keepsReplyStart(reply.id) == true,
                    anchoredHeight = focus.answerHeight.takeIf { reply.steps.isNotEmpty() && reflow != null },
                    anchoringWork = applyingDisclosure || reflow?.ownsWorkResize(reply.id) == true,
                    movingPromotion = collapsingPromotion || standalonePromotion,
                    onAnchoredHeight = { height, target -> reflow?.answerResized(reply.id, height, target, scope) },
                    extraWidth = extraWidth,
                )
            },
            modifier = if (promotion == null || finished) surface else surface.onGloballyPositioned(promotion::recordLayout),
            historyHeight = focus.historyHeight.takeUnless { touch || finalResize || collapsingWork },
            expandToFitHistory = (expanded || !finished) && (reply.steps.isNotEmpty() || reply.interim != null),
            liveStageCount = if (finished) 0 else reply.steps.size,
            promotion = initial,
            keepAnswerLayer = initial != null || finished && expanded && reply.steps.isNotEmpty(),
            workDisclosure = disclosure.takeUnless { touch },
            finishCollapse = collapse.takeIf { initial == null },
        )
    }
}

@Composable
private fun rememberArchiveReveal(reply: Reply, reflow: AuroraHistoryReflow?, archive: Boolean): ArchiveReveal? {
    if (reply.historyContent?.plain != false || !supportsAuroraStagedRichLayout()) return null
    val offset = reflow?.openingOffset(reply.id) ?: 0
    val incoming = remember(reply.id) { reflow?.isIncomingReply(reply.id) == true }
    if (!archive && offset <= 0 && !incoming) return null
    return remember(reply.id) { ArchiveReveal(offset, reserveSpace = !incoming) { reflow?.finishOpening(reply.id) } }
}

@Composable
private fun Modifier.trackReplyHeight(
    reply: Reply,
    reflow: AuroraHistoryReflow?,
    selection: SelectionState,
    tracksHeight: Boolean,
    reveal: ArchiveReveal?,
): Modifier {
    if (reflow?.commitsReplyHeight(reply.id) == true) return this
    val scope = rememberCoroutineScope()
    val tracker = remember(reply.id) { ReplyHeightTracker() }
    return layout { measurable, constraints ->
        // Final Markdown preparation can finish after the stream's first completed frame.
        tracker.tracked = tracker.tracked || tracksHeight
        Snapshot.withoutReadObservation {
            tracker.before = reflow?.tail?.beforeResize()
            // A child can finish opening its archive or settle a disclosure during this measure.
            val restoring = reveal != null && reveal.initialOffset > 0 && !reveal.isPlaced
            tracker.anchored = restoring || reflow?.ownsWorkResize(reply.id) == true
        }
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }.onSizeChanged { size ->
        val previous = tracker.height
        tracker.height = size.height
        val htmlCompensated = reflow?.consumeHtmlResize(reply.id) == true
        if (tracker.anchored || htmlCompensated) return@onSizeChanged
        val before = tracker.before
        if (previous > 0 && tracker.tracked && before != null) {
            reflow?.streamingReplyResized(
                reply.id, size.height - previous, before, scope, selection.selectedTexts.isNotEmpty(),
            )
        }
    }
}

private class ReplyHeightTracker {
    var height = 0
    var tracked = false
    var anchored = false
    var before: AuroraTailFollow.BeforeResize? = null
}

@Composable
private fun AuroraWorkAccess.replySurface(expandedHistory: Boolean, headerOpacity: (() -> Float)?): Modifier {
    val workspaceInk = AuroraColors.current
    if (expandedHistory) {
        return Modifier.auroraExpandedWorkSurface(headerHeight)
    }
    val radius = AuroraLayout.MessageRadius
    return if (headerOpacity == null) {
        HbAuroraOutline(workspaceInk.AgentMessage, workspaceInk.MessageOutline, radius)
    } else {
        HbAuroraOutline.joiningHeader(workspaceInk.AgentMessage, workspaceInk.MessageOutline, radius, headerOpacity)
    }
}
