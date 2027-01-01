package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DeferredTargetAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraOutline
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import ru.aequicor.uikit.workspace.WorkspaceChrome as Chrome
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
internal class AuroraWorkAccess(startedLive: Boolean) {
    val requester = FocusRequester()
    val hover = MutableInteractionSource()
    var focusWithinReply by mutableStateOf(false)
        private set
    var restoringAfterToggle = false
    var headerHeight by mutableIntStateOf(0)
    val historyHeight = AuroraMeasuredHeight()
    val stageAnimations = mutableSetOf<() -> Boolean>()
    val answerHeight = AuroraMeasuredHeight()
    var timelineHeight = 0
    val displayedHistoryHeight get() = historyHeight.displayed
    private var pendingEvent: EventDisclosure? = null
    var continuedFromStream by mutableStateOf(startedLive)
        private set

    fun finishStreamResize() {
        continuedFromStream = false
    }

    fun group(modifier: Modifier): Modifier = modifier
        .onFocusChanged { focusWithinReply = it.hasFocus }
        .focusGroup()

    fun beforeToggle(
        id: String,
        clearance: State<Int>?,
        reflow: AuroraHistoryReflow?,
        scope: CoroutineScope,
    ) {
        restoringAfterToggle = true
        finishStreamResize()
        reflow?.beforeToggle(id, displayedHistoryHeight, answerHeight.displayed, clearance, scope)
    }

    fun expectEventDisclosure(action: AiStudioAction.ToggleWorkEvent, expanded: Set<String>, scrollInput: Int) {
        val key = "${action.replyId}/${action.stepId}/${action.eventId}"
        pendingEvent = EventDisclosure(key, key !in expanded, scrollInput)
    }

    fun isApplyingEventDisclosure(expanded: Set<String>, scrollInput: Int): Boolean =
        pendingEvent?.let { it.open == (it.key in expanded) && it.scrollInput == scrollInput } == true

    fun restoreEventAnchor(
        expanded: Set<String>, id: String, reflow: AuroraHistoryReflow?, scope: CoroutineScope,
        keepVisualTop: Boolean,
    ) {
        val request = pendingEvent ?: return
        if (request.open != (request.key in expanded)) return
        pendingEvent = null
        if (reflow != null && request.scrollInput == reflow.tail.inputGeneration) {
            reflow.beforeToggle(id, displayedHistoryHeight, answerHeight.displayed, null, scope, keepVisualTop)
        }
    }

    private data class EventDisclosure(val key: String, val open: Boolean, val scrollInput: Int)
}

@Composable
internal fun AuroraReplyWork(
    reply: Reply,
    expanded: Boolean,
    touch: Boolean,
    onToggle: () -> Unit,
    focus: AuroraWorkAccess,
    reflow: AuroraHistoryReflow?,
    finalResize: Boolean,
    onResizeEnd: () -> Unit,
    promotion: AuroraReplyPromotion.Heights? = null,
    disclosure: State<Float>? = rememberAuroraWorkDisclosure(reply, expanded, finalResize, promotion != null),
    finishCollapse: MutableFloatState? = null,
    work: @Composable (fadingPromotedWork: Boolean) -> Unit,
) {
    val workspaceInk = AuroraColors.current
    val finished = reply.status != ReplyStatus.Working
    val hasWork = reply.steps.isNotEmpty()
    val showWork = !finished || hasWork && expanded
    val finishing = finishCollapse != null
    val startHeight = remember(finishCollapse) { promotion?.work ?: focus.displayedHistoryHeight }
    val settled = !finalResize && focus.displayedHistoryHeight == 0
    if (finished && !hasWork && settled) return
    val animateWork = HbTheme.motion != HbMotionPreference.Reduced
    val disclosureTarget = if (showWork) 1f else 0f
    val dividerHeight = with(LocalDensity.current) { if (hasWork) AuroraLayout.Stroke.roundToPx() else 0 }
    val scope = rememberCoroutineScope()
    fun completeBatch() {
        if (!focus.historyHeight.applyingWorkBatch) return
        focus.historyHeight.applyingWorkBatch = false
        reflow?.finishWorkBatch(reply.id, scope)
    }
    LaunchedEffect(finished) {
        if (finished) completeBatch()
    }
    val resize = auroraWorkHeightMotion(
        focus, finalResize || finishing, {
            completeBatch()
            onResizeEnd()
        },
        followStageHeight = {
            (disclosure != null && disclosure.value != disclosureTarget) ||
                (showWork && promotion == null && !finalResize && focus.stageAnimations.any { it() })
        },
        onStageFrame = { height, delta, settled ->
            if (reflow?.ownsWorkResize(reply.id) == true) {
                reflow.workResized(reply.id, height, scope, settled)
            } else {
                reflow?.preCompensateWorkGrowth(reply.id, delta, scope)
            }
        },
    ) { height, target ->
        finishCollapse?.floatValue = ((height - dividerHeight).toFloat() / (startHeight - dividerHeight).coerceAtLeast(1))
            .coerceIn(0f, 1f)
        promotion?.followWorkHeight(height, if (showWork) dividerHeight else target)
        if (reflow?.ownsWorkResize(reply.id) == true) {
            reflow.workResized(reply.id, height, scope, settled = height == target)
        } else {
            // Compensate scroll in the animator frame (pre-measure) so growth does not show a
            // one-frame jump while reading the start/middle of the reply.
            reflow?.preCompensateWorkGrowth(reply.id, height - focus.historyHeight.displayed, scope)
        }
    }
    // Keep streaming thoughts readable even before their Markdown contributes an intrinsic width.
    val hasThinking = reply.steps.any { step -> step.events.any { it.kind == WorkEventKind.Thinking } }
    val minWidth = if (hasThinking) Chrome.ThinkingMinWidth * HbTheme.textScale else Dp.Hairline
    val dividerColor = workspaceInk.MessageDivider
    val hasDivider = finished && hasWork
    val divider = if (!hasDivider) Modifier else Modifier.drawWithContent {
        drawContent()
        // The content may already have its target height while the visible panel is still expanding.
        val stroke = AuroraLayout.Stroke.roundToPx().toFloat().coerceAtMost(size.height)
        drawRect(dividerColor, Offset(0f, size.height - stroke), Size(size.width, stroke))
    }
    Column(Modifier.trackReplyArrivalBlock().then(divider).then(resize).widthIn(min = minWidth)) {
        if (finished && hasWork && touch) {
            AuroraWorkHeader(
                reply.steps.size, expanded, onToggle,
                Modifier.focusRequester(focus.requester).auroraFadeInOnEntry(true),
            )
        }
        if (disclosure != null) {
            val visible by remember(disclosure) { derivedStateOf { disclosure.value > 0f } }
            if (showWork || visible) {
                // Measure both disclosures in the same frame, so a tool can begin while the history still opens.
                Box(
                    Modifier.clipToBounds().layout { measurable, constraints ->
                        val timeline = measurable.measure(constraints)
                        focus.timelineHeight = timeline.height
                        val shown = (timeline.height * disclosure.value).roundToInt()
                        layout(timeline.width, constraints.constrainHeight(shown)) { timeline.placeRelative(0, 0) }
                    }.graphicsLayer { alpha = if (showWork) 1f else disclosure.value },
                ) { work(false) }
            }
        } else if (animateWork && !touch) {
            if (showWork || finishing) {
                Box(
                    Modifier.layout { measurable, constraints ->
                        val timeline = measurable.measure(constraints)
                        // The outer height modifier clips and moves the answer in that same frame.
                        val height = if (showWork) timeline.height else 0
                        layout(timeline.width, height) { timeline.placeRelative(0, 0) }
                    }.graphicsLayer {
                        // The visible rows stay readable until the moving edge reaches them.
                        alpha = finishCollapse?.let { sqrt(it.floatValue) } ?: 1f
                    },
                ) { work(finishing && !showWork) }
            }
        } else if (animateWork) {
            AnimatedVisibility(
                visible = showWork,
                enter = EnterTransition.None,
                exit = fadeOut(tween(HbMotions.Default.ordinaryTransitionMs)),
            ) { work(false) }
        } else if (showWork) {
            work(false)
        }
        if (hasDivider) Spacer(Modifier.height(AuroraLayout.Stroke))
    }
}

@Composable
internal fun rememberAuroraWorkDisclosure(
    reply: Reply,
    expanded: Boolean,
    finalResize: Boolean,
    promoting: Boolean,
    onFrame: (Float) -> Unit = {},
): State<Float>? {
    if (reply.status == ReplyStatus.Working || reply.steps.isEmpty() || finalResize || promoting ||
        HbTheme.motion == HbMotionPreference.Reduced
    ) return null
    val target = if (expanded) 1f else 0f
    val disclosure = remember(reply.id) { Animatable(target) }
    val updateFrame by rememberUpdatedState(onFrame)
    LaunchedEffect(disclosure, target) {
        if (disclosure.value != target) {
            disclosure.animateTo(target, tween(HbMotions.Default.ordinaryTransitionMs)) {
                updateFrame(value)
            }
        }
    }
    return disclosure.asState()
}

@Composable
private fun AuroraWorkHeader(
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = AuroraColors.current
    val surface = if (expanded) Color.Transparent else workspaceInk.WorkAccess
    AuroraControl(onClick, modifier.fillMaxWidth(), touch = true, background = surface, round = false) {
        AuroraWorkChevron(expanded, tint = workspaceInk.Muted)
        AuroraWorkText(
            auroraWorkTitle(count), AuroraWorkRole.Action,
            Modifier.padding(start = AuroraLayout.Space), color = workspaceInk.WorkMuted,
        )
    }
}

private const val WorkHoverExitDelayMillis = 500L

@Composable
internal fun rememberAuroraWorkReveal(
    hovered: Boolean,
    hoverOverMenu: Boolean,
    focusVisible: Boolean,
    selectingText: Boolean,
): AuroraMessageReveal {
    val pinned = focusVisible
    val reveal = rememberAuroraMessageReveal(
        hovered = hovered || hoverOverMenu,
        pinned = pinned,
        dwellOnTarget = hovered,
        exitDelayMillis = WorkHoverExitDelayMillis,
        holdHover = selectingText,
    )
    val pinnedOpacity = rememberUpdatedState(1f)
    return if (pinned) reveal.copy(opacity = pinnedOpacity) else reveal
}

@Composable
internal fun RestoreAuroraWorkFocus(access: AuroraWorkAccess, hasWork: Boolean, expanded: Boolean, finished: Boolean) {
    val focusedAtCompletion = finished && access.focusWithinReply
    SideEffect(expanded, finished) {
        if (hasWork && (access.restoringAfterToggle || focusedAtCompletion)) access.requester.requestFocus()
        access.restoringAfterToggle = false
    }
}

@Composable
internal fun AuroraReplyLayout(
    history: @Composable () -> Unit,
    answer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    historyHeight: AuroraMeasuredHeight?,
    expandToFitHistory: Boolean = false,
    liveStageCount: Int = 0,
    promotion: AuroraReplyPromotion.Heights? = null,
    keepAnswerLayer: Boolean = false,
    workDisclosure: State<Float>? = null,
    finishCollapse: State<Float>? = null,
) {
    val measuredWidth = if (liveStageCount > 0 && HbTheme.motion != HbMotionPreference.Reduced) {
        remember { DeferredTargetAnimation(Int.VectorConverter) }
    } else null
    val scope = rememberCoroutineScope()
    val widthSpec = tween<Int>(HbMotions.Default.ordinaryTransitionMs)
    val widths = remember { WorkReplyWidths() }
    Layout(contents = listOf(history, answer), modifier = modifier) { (historySlot, answerSlot), constraints ->
        val workContent = historySlot.singleOrNull()
        val withoutMinimumHeight = constraints.copy(minHeight = 0)
        val progress = workDisclosure?.value ?: 0f
        val historyWidth = if ((expandToFitHistory || progress > 0f) && workContent != null) {
            constraints.constrainWidth(workContent.maxIntrinsicWidth(Constraints.Infinity))
        } else {
            constraints.minWidth
        }
        // A later stage can expand the bubble. Keep the space that was already visible when a
        // stage folds, so the result and the next stage do not reflow after the vertical motion.
        val liveTargetWidth = if (liveStageCount > 0) {
            constraints.constrainWidth(maxOf(historyWidth, widths.live)).also { widths.live = it }
        } else {
            widths.live = 0
            historyWidth
        }
        val liveWidth = measuredWidth?.updateTarget(liveTargetWidth, scope, widthSpec) ?: liveTargetWidth
        val minimumWidth = when {
            workDisclosure != null && progress == 0f -> constraints.minWidth
            workDisclosure != null -> {
                val start = constraints.constrainWidth(widths.collapsed)
                val end = maxOf(start, historyWidth)
                start + ((end - start) * progress).roundToInt()
            }
            liveStageCount > 0 -> constraints.constrainWidth(liveWidth)
            else -> historyWidth
        }
        val answerMaxWidth = promotion?.answerMaxWidth(constraints.maxWidth) ?: constraints.maxWidth
        val reply = answerSlot.single().measure(
            withoutMinimumHeight.copy(minWidth = minimumWidth.coerceAtMost(answerMaxWidth), maxWidth = answerMaxWidth),
        )
        if (workDisclosure != null && progress == 0f) widths.collapsed = reply.width
        val collapsedWidth = if (finishCollapse != null) {
            if (widths.closing == 0) widths.closing = widths.placed
            val extra = (widths.closing - reply.width).coerceAtLeast(0)
            reply.width + (extra * finishCollapse.value).roundToInt()
        } else {
            widths.closing = 0
            reply.width
        }
        val width = constraints.constrainWidth(promotion?.surfaceWidth(reply.width) ?: collapsedWidth)
        widths.placed = width
        historyHeight?.viewportWidth = constraints.maxWidth
        // The surface clips the timeline as it opens. Keep the timeline measured at its open
        // width so its text does not wrap again on each frame of the same disclosure.
        val workWidth = when {
            workDisclosure != null -> maxOf(width, historyWidth)
            promotion != null -> constraints.constrainWidth(promotion.workWidth(width))
            finishCollapse != null -> constraints.constrainWidth(maxOf(width, widths.closing))
            else -> width
        }
        val work = workContent?.measure(withoutMinimumHeight.copy(minWidth = workWidth, maxWidth = workWidth))
        val workHeight = work?.height ?: 0
        layout(width, workHeight + reply.height) {
            work?.placeRelative(0, 0)
            // A recorded answer should follow the work height through placement, including when an ancestor is clipped.
            if (keepAnswerLayer) reply.placeRelativeWithLayer(0, workHeight)
            else reply.placeRelative(0, workHeight)
        }
    }
}

private class WorkReplyWidths {

    var collapsed = 0
    var live = 0
    var placed = 0
    var closing = 0
}

@Composable
internal fun Modifier.auroraExpandedWorkSurface(headerHeight: Int): Modifier {
    val workspaceInk = AuroraColors.current
    val above = with(LocalDensity.current) {
        if (headerHeight > 0) headerHeight.toDp() else AuroraLayout.DesktopWorkHeaderHeight
    }
    return layout { measurable, constraints ->
        // The header occupies the same space above the reply in hover and expanded states.
        val header = above.roundToPx()
        val surface = measurable.measure(constraints.offset(vertical = header))
        layout(surface.width, (surface.height - header).coerceAtLeast(0)) {
            surface.placeRelative(0, -header)
        }
    }.then(HbAuroraOutline(workspaceInk.AgentMessage, workspaceInk.MessageOutline, AuroraLayout.MessageRadius))
        .padding(top = above)
}

@Composable
internal fun AuroraWorkKeyboardAccess(
    title: String,
    expanded: Boolean,
    requester: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onToggle: () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = AuroraLayout.DesktopWorkHeaderHeight)
            .semantics {
                contentDescription = title
                stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто"
                role = Role.Button
                onClick { onToggle(); true }
            }
            .focusRequester(requester).onFocusChanged { onFocus(it.isFocused) }
            .toggleWorkOnKey(onToggle)
            .focusable(),
    )
}

@Composable
internal fun auroraWorkHeaderMinWidth(title: String): Dp {
    val text = rememberTextMeasurer().measure(title, style = HbTypography.Caption, maxLines = 1)
    return with(LocalDensity.current) {
        (text.size.width + AuroraLayout.Glyph.roundToPx() + AuroraLayout.Space.roundToPx() * 3).toDp()
    }
}

@Composable
internal fun AuroraDesktopWorkHeader(
    title: String,
    expanded: Boolean,
    focusVisible: Boolean,
    interaction: MutableInteractionSource,
    selection: SelectionState,
    reveal: AuroraMessageReveal,
    onToggle: () -> Unit,
    onTextFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    workMenu: AuroraWorkMenu? = null,
) {
    val workspaceInk = AuroraColors.current
    val headerInteraction = remember { MutableInteractionSource() }
    val hovered by headerInteraction.collectIsHoveredAsState()
    val highlight = hovered || selection.selectedTexts.isNotEmpty()
    val background = if (highlight) workspaceInk.WorkAccessHover else workspaceInk.WorkAccess
    val outline = if (focusVisible) workspaceInk.Primary else workspaceInk.MessageOutline
    val stroke = if (focusVisible) AuroraLayout.FrameStroke else AuroraLayout.Stroke
    val toggle by rememberUpdatedState(onToggle)
    // The overlay is outside the bubble's layout bounds. Pass its click to the same menu in root coordinates.
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pointer = if (reveal.interactive) {
        Modifier.onGloballyPositioned { coordinates = it }.pointerInput(workMenu) {
            awaitEachGesture {
                // Observe taps before text selection handles the press. Drag consumption still cancels the tap.
                // Compose's awaitFirstDown only accepts the primary mouse button on Desktop.
                var down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }
                while (down == null) {
                    down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.changedToDown() }
                }
                if (currentEvent.buttons.isSecondaryPressed) {
                    val open = workMenu?.openAt
                    val header = coordinates
                    if (open != null && header?.isAttached == true) {
                        down.consume()
                        open(header.localToRoot(down.position))
                    }
                    return@awaitEachGesture
                }
                if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                waitForUpOrCancellation(PointerEventPass.Initial)?.let {
                    it.consume()
                    toggle()
                }
            }
        }
    } else Modifier
    val surface = HbAuroraOutline(background, outline, AuroraLayout.MessageRadius, Dp.Hairline, stroke)
    Row(
        Modifier.fillMaxWidth().aboveMessage().heightIn(min = AuroraLayout.DesktopWorkHeaderHeight)
            .then(modifier)
            .graphicsLayer { alpha = reveal.opacity.value }
            .then(surface)
            .hoverable(interaction, enabled = reveal.interactive)
            .hoverable(headerInteraction, enabled = reveal.interactive)
            .then(pointer)
            .toggleWorkOnKey(onToggle)
            .semantics { hideFromAccessibility() }
            .padding(horizontal = AuroraLayout.Space, vertical = AuroraLayout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuroraWorkChevron(expanded, tint = workspaceInk.WorkMuted)
        val inset = Modifier.padding(start = AuroraLayout.Space)
        if (reveal.interactive) {
            SelectionContainer(modifier = inset.onFocusChanged { onTextFocus(it.isFocused) }, state = selection) {
                AuroraWorkText(title, AuroraWorkRole.Summary, color = workspaceInk.WorkMuted, maxLines = 1)
            }
        } else AuroraWorkText(title, AuroraWorkRole.Summary, inset, color = workspaceInk.WorkMuted, maxLines = 1)
    }
}

private fun Modifier.toggleWorkOnKey(onToggle: () -> Unit): Modifier = onKeyEvent { event ->
    when (event.key) {
        Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
            if (event.type == KeyEventType.KeyUp) onToggle()
            true
        }
        else -> false
    }
}

internal fun auroraWorkTitle(count: Int): String =
    if (count == 0) "Ход работы" else "Ход работы · ${auroraWorkCount(count, "этап", "этапа", "этапов")}"

internal fun auroraWorkCount(count: Int, one: String, few: String, many: String): String {
    val units = when {
        count % 100 in 11..14 -> many
        count % 10 == 1 -> one
        count % 10 in 2..4 -> few
        else -> many
    }
    return "$count $units"
}

private fun Modifier.aboveMessage() = layout { measurable, constraints ->
    val header = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(header.width, 0) { header.place(0, -header.height) }
}
