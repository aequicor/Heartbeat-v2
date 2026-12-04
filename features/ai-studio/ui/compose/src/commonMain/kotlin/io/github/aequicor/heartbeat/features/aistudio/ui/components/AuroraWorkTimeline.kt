package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import kotlin.math.roundToInt

@Composable
internal fun AuroraWorkTimeline(
    reply: Reply,
    expandedSteps: Set<String>,
    expandedEvents: Set<String>,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    onDisclosure: () -> Unit = {},
    workMenu: AuroraWorkMenu? = null,
    stageAnimations: MutableSet<() -> Boolean>? = null,
    fadingPromotedWork: Boolean = false,
) {
    val active = reply.status == ReplyStatus.Working || fadingPromotedWork
    val inset = AuroraLayout.Space
    val axis = if (touch) AuroraLayout.WorkAxis else AuroraLayout.DesktopWorkAxis - inset
    val interruptedSingleEvent = !touch && (reply.status == ReplyStatus.Failed || reply.status == ReplyStatus.Stopped) &&
        reply.steps.singleOrNull()?.events?.size == 1
    val interim = reply.interim?.takeUnless { text -> reply.steps.any { it.result == text } }
    val preparation = interim?.takeUnless { touch }
    val entrance = remember(reply.id) { ShownWork(reply) }.takeIf { it.live }
    if (entrance != null) SideEffect { entrance.record(reply) }
    if (reply.steps.isEmpty() && interim == null) return
    val region = if (!active && workMenu != null) {
        workMenu.region(AiStudioAction.ToggleWork(reply.id), "Свернуть ход работы")
    } else Modifier
    Column(
        modifier.then(region).fillMaxWidth()
            .padding(horizontal = if (touch) AuroraLayout.ContentInset else AuroraLayout.DesktopMessageHorizontalInset)
            // The answer supplies the spacing on the other side of the divider.
            .padding(top = inset, bottom = if (active) inset else Dp.Hairline),
    ) {
        if (preparation != null) {
            val lineHeight = HbTypography.Body.lineHeight
            val firstLineCenter = with(LocalDensity.current) { lineHeight.toDp() / 2 }
            AuroraWorkResult(
                preparation, reply.interimContent, touch,
                Modifier.fillMaxWidth().timelineMarker(
                    StepStatus.Done, axis, firstLineCenter, before = false, after = true, touch = false,
                ).padding(start = workContentInset(touch), bottom = AuroraLayout.Space),
                reveal = entrance != null, animateOnEntry = entrance?.interim == false,
            )
        }
        reply.steps.forEachIndexed { index, step ->
            key(step.id) {
                val current = step.status == StepStatus.Current ||
                    fadingPromotedWork && entrance?.currentStepId == step.id
                val newStage = entrance != null && index >= entrance.stepCount
                val enter = stageEntrance(newStage && index > 0, stageAnimations)
                val stage: @Composable () -> Unit = {
                    AuroraWorkStage(
                        reply.id, step, "${reply.id}/${step.id}" in expandedSteps, expandedEvents,
                        earlierPhase = preparation != null || index > 0, laterPhase = index < reply.steps.lastIndex,
                        axis, interruptedSingleEvent, touch, onAction, onDisclosure, workMenu, entrance,
                        workingReply = active, stageAnimations = stageAnimations, current = current,
                        trailingInterim = touch && index == reply.steps.lastIndex && interim != null,
                        modifier = enter,
                        gapBefore = index > 0 && reply.steps[index - 1].result != null,
                    )
                }
                if (entrance == null) stage() else AuroraWorkReveal(animateInitial = newStage, content = stage)
            }
        }
        if (touch && interim != null) {
            AuroraWorkResult(
                interim, reply.interimContent, touch,
                Modifier.fillMaxWidth().timelineLine(axis).padding(
                    start = workContentInset(touch), top = AuroraLayout.Space,
                ),
                reveal = entrance != null, animateOnEntry = entrance?.interim == false,
            )
        }
    }
}

private class ShownWork(initial: Reply) {
    val live = initial.status == ReplyStatus.Working
    val stepCount = initial.steps.size
    val events = mutableSetOf<Pair<String, String>>()
    val results = mutableSetOf<String>()
    var interim = false
        private set
    var currentStepId: String? = null
        private set
    private var steps: List<Step>? = null

    init {
        record(initial)
    }

    fun record(reply: Reply) {
        interim = interim || reply.interim != null
        if (steps === reply.steps) return
        steps = reply.steps
        if (reply.status == ReplyStatus.Working) {
            currentStepId = reply.steps.lastOrNull { it.status == StepStatus.Current }?.id
        }
        for (step in reply.steps) {
            if (step.result != null) results.add(step.id)
            step.events.forEach { events.add(step.id to it.id) }
        }
    }
}

@Composable
internal fun Modifier.auroraFadeInOnEntry(animateOnEntry: Boolean): Modifier {
    val animate = remember { animateOnEntry } && HbTheme.motion != HbMotionPreference.Reduced
    if (!animate) return this
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(opacity) {
        opacity.animateTo(1f, tween(HbMotions.Default.smallStateChangeMs, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer { alpha = opacity.value }
}

@Composable
private fun AuroraCurrentWorkTitle(
    step: Step,
    earlierPhase: Boolean,
    laterMarker: Boolean,
    axis: Dp,
    touch: Boolean,
    next: AuroraWorkEventEntrance?,
    titleRevealKey: Any,
) {
    val title = step.activeTitle.ifBlank { "Агент работает" }
    val grouped = step.events.isNotEmpty() || earlierPhase && (touch || step.activeTitle.isNotBlank())
    val ink = if (grouped) AuroraColors.WorkMuted else AuroraColors.WorkInk
    if (touch) {
        AuroraWorkText(
            step.activeTitle.ifBlank { "Агент работает…" }, AuroraWorkRole.Detail,
            Modifier.timelineMarker(
                StepStatus.Current, axis, AuroraLayout.WorkTitleLine / 2, earlierPhase, after = laterMarker, touch = true, next = next,
            ).padding(start = AuroraLayout.WorkTextInset),
            color = ink, revealKey = titleRevealKey,
        )
    } else {
        AuroraDesktopWorkGoal(
            title, before = earlierPhase, after = laterMarker, ink = ink, next = next,
            titleModifier = Modifier.workTitleBaseline(), revealKey = titleRevealKey,
        )
    }
}

@Composable
internal fun AuroraDesktopWorkGoal(
    text: String,
    modifier: Modifier = Modifier,
    before: Boolean = false,
    after: Boolean = false,
    ink: Color = AuroraColors.WorkInk,
    next: AuroraWorkEventEntrance? = null,
    titleModifier: Modifier = Modifier,
    revealKey: Any? = null,
) {
    val axis = AuroraLayout.DesktopWorkAxis - AuroraLayout.Space
    var firstLineCenter by remember { mutableFloatStateOf(0f) }
    Row(
        modifier.timelineMarker(StepStatus.Current, axis, Dp.Hairline, before, after, touch = false,
            offsetY = { firstLineCenter }, next = next,
        ).padding(start = axis + AuroraLayout.ActiveMarker / 2 + AuroraLayout.DesktopWorkGoalGap),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.WorkActivityDotsGap),
        verticalAlignment = Alignment.Top,
    ) {
        AuroraReplyText(
            text, Modifier.weight(1f, fill = false).then(titleModifier),
            style = HbTypography.Detail.copy(color = ink),
            revealKey = revealKey ?: remember { Any() },
            cascade = false,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout ->
                firstLineCenter = (layout.getLineTop(0) + layout.getLineBottom(0)) / 2f
            },
        )
        AuroraWorkActivityDots(Modifier.width(AuroraLayout.WorkActivityDotsWidth)
            .padding(top = AuroraLayout.DesktopWorkActivityDotsTopInset))
    }
}

@Composable
private fun AuroraWorkStage(
    replyId: String,
    step: Step,
    expanded: Boolean,
    expandedEvents: Set<String>,
    earlierPhase: Boolean,
    laterPhase: Boolean,
    axis: Dp,
    interruptedSingleEvent: Boolean,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    onDisclosure: () -> Unit,
    workMenu: AuroraWorkMenu?,
    entrance: ShownWork?,
    workingReply: Boolean,
    stageAnimations: MutableSet<() -> Boolean>?,
    current: Boolean,
    trailingInterim: Boolean,
    modifier: Modifier,
    gapBefore: Boolean,
) {
    // A single call is the whole stage: its own row carries the disclosure, so no group header above it.
    val standalone = !touch && !current && step.events.size == 1
    var retainFocusedEvents by remember { mutableStateOf(false) }
    var eventsHaveFocus by remember { mutableStateOf(false) }
    var previousStandaloneEvent by remember { mutableStateOf<String?>(null) }
    val stageFocus = remember { FocusRequester() }
    val titleRevealKey = remember { Any() }
    if (standalone) {
        // Keep the event's open details if a later tool adds a group header above it.
        val eventKey = "$replyId/${step.id}/${step.events.single().id}"
        SideEffect { previousStandaloneEvent = eventKey }
    }
    val open = expanded || retainFocusedEvents || previousStandaloneEvent?.let(expandedEvents::contains) == true
    val eventsRequested = (current || open || standalone) && step.events.isNotEmpty()
    val transferFocus = !current && !standalone && !expanded &&
        (step.result != null && retainFocusedEvents || !eventsRequested && eventsHaveFocus)
    LaunchedEffect(transferFocus) {
        if (transferFocus && stageFocus.requestFocus()) retainFocusedEvents = false
    }
    val showEvents = eventsRequested || transferFocus
    var wasWorking by remember { mutableStateOf(workingReply) }
    SideEffect { wasWorking = workingReply }
    val stageMotion = !current && (workingReply || !wasWorking)
    val visibility = if (HbTheme.motion == HbMotionPreference.Reduced) null else {
        updateTransition(StageEventsDisclosure(showEvents, current), label = "Stage events disclosure")
    }
    if (visibility != null && stageAnimations != null) {
        DisposableEffect(visibility, stageAnimations) {
            val running = { visibility.currentState != visibility.targetState || visibility.isRunning }
            stageAnimations += running
            onDispose { stageAnimations -= running }
        }
    }
    val expansion = visibility?.animateFloat(
        transitionSpec = { if (stageMotion) tween(HbMotions.Default.ordinaryTransitionMs) else snap() },
        label = "Stage events height",
    ) { disclosure -> if (disclosure.show) 1f else 0f }
    val headerHandoff = visibility?.animateFloat(
        transitionSpec = { if (stageMotion) tween(HbMotions.Default.ordinaryTransitionMs) else snap() },
        label = "Stage header handoff",
    ) { disclosure -> if (disclosure.current) 0f else 1f }
    val keepEvents = showEvents || visibility?.currentState?.show == true
    val showDetails = !keepEvents && expanded && step.details.isNotBlank()
    val hasFollowingContent = laterPhase || step.result != null || trailingInterim
    val connectHeader = keepEvents || showDetails || hasFollowingContent
    val header = remember { WorkStageHeaderGeometry() }
    val arrivals = if (keepEvents && entrance != null) step.events.map { event ->
        key(event.id) { rememberWorkEventEntrance((step.id to event.id) !in entrance.events) }
    } else emptyList()
    val region = if (open && !current && !standalone && workMenu != null) {
        workMenu.region(AiStudioAction.SetWorkExpanded(replyId, false, step.id), "Свернуть этап")
    } else Modifier
    Column(modifier.then(region)) {
        if (gapBefore) {
            Spacer(Modifier.fillMaxWidth().height(AuroraLayout.Space).timelineLine(axis))
        }
        if (!standalone) {
            val placement = if (headerHandoff == null) Modifier else Modifier.layout { measurable, constraints ->
                val title = measurable.measure(constraints)
                val baseline = title[WorkTitleBaseline]
                if (current) header.record(title.height, baseline)
                val remaining = 1f - headerHandoff.value
                val height = title.height + ((header.currentHeight ?: title.height) - title.height) * remaining
                val shift = header.titleShift(baseline, title.height) * remaining
                layout(title.width, constraints.constrainHeight(height.roundToInt())) {
                    title.placeRelative(0, shift.roundToInt())
                }
            }
            if (current) {
                Box(placement) {
                    AuroraCurrentWorkTitle(
                        step, earlierPhase, connectHeader, axis, touch, arrivals.firstOrNull(), titleRevealKey,
                    )
                }
            } else {
                AuroraPastWorkHeader(
                    step, open, earlierPhase, connectHeader, axis, touch, stageFocus,
                    arrivals.firstOrNull(), titleRevealKey, placement,
                    headerProgress = { headerHandoff?.value ?: 1f },
                ) {
                    onDisclosure()
                    retainFocusedEvents = false
                    previousStandaloneEvent = null
                    if (expanded || !open) onAction(AiStudioAction.ToggleStep(replyId, step.id))
                }
            }
        }
        if (keepEvents) {
            val interaction = if (showEvents) Modifier.onFocusChanged {
                eventsHaveFocus = it.hasFocus
                if (current || standalone || !it.hasFocus) retainFocusedEvents = it.hasFocus
            }.focusGroup() else Modifier.closingWorkStageEvents()
            val height = if (expansion == null) Modifier else Modifier.revealWorkHeight { expansion.value }
            AuroraStageEvents(
                replyId, step, expandedEvents, earlierPhase, hasFollowingContent, standalone, axis,
                interruptedSingleEvent, touch, current,
                onAction = onAction,
                modifier = height.then(interaction),
                workMenu = workMenu,
                arrivals = arrivals,
                reveal = entrance != null,
                stageAnimations = stageAnimations,
            )
        } else if (showDetails) {
            val selection = rememberSelectionState()
            AuroraReferenceRegion(
                AuroraReferenceSelection(replyId, Kind.Reasoning, step.id), step.details, selection,
                Modifier.fillMaxWidth().timelineLine(axis),
            ) {
                SelectionContainer(state = selection) {
                    AuroraReplyText(
                        step.details, Modifier.padding(start = workTextInset(touch)),
                        HbTypography.Detail.copy(color = AuroraColors.WorkInk),
                    )
                }
            }
        }
        // The live interim message of a running turn is carried by the current stage until stopReason
        // promotes it to the final answer, so the result must render for the current stage as well.
        AuroraStageResult(
            step.result, step.resultContent, axis, touch,
            reveal = entrance != null, animateOnEntry = entrance?.results?.contains(step.id) == false, stepId = step.id,
        )
    }
}

private data class StageEventsDisclosure(val show: Boolean, val current: Boolean)

@Composable
private fun stageEntrance(newStage: Boolean, stageAnimations: MutableSet<() -> Boolean>?): Modifier {
    if (!remember { newStage } || HbTheme.motion == HbMotionPreference.Reduced) return Modifier
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(HbMotions.Default.ordinaryTransitionMs))
    }
    if (stageAnimations != null) {
        DisposableEffect(progress, stageAnimations) {
            val running = { progress.value < 1f }
            stageAnimations.add(running)
            onDispose { stageAnimations.remove(running) }
        }
    }
    return Modifier.revealWorkHeight { progress.value }
}

private fun Modifier.revealWorkHeight(progress: () -> Float): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val body = measurable.measure(constraints)
        val height = constraints.constrainHeight((body.height * progress()).roundToInt())
        layout(body.width, height) { body.placeRelative(0, 0) }
    }

// Metadata has a separate baseline. Follow the stage title when the disclosure header takes over.
private val WorkTitleBaseline = HorizontalAlignmentLine(::minOf)

private fun Modifier.workTitleBaseline(): Modifier = layout { measurable, constraints ->
    val title = measurable.measure(constraints)
    layout(title.width, title.height, mapOf(WorkTitleBaseline to title[FirstBaseline])) {
        title.placeRelative(0, 0)
    }
}

private class WorkStageHeaderGeometry {

    var currentHeight: Int? = null
        private set
    private var currentTitleBaseline = AlignmentLine.Unspecified

    fun record(height: Int, baseline: Int) {
        currentHeight = height
        currentTitleBaseline = baseline
    }

    fun titleShift(baseline: Int, height: Int): Int =
        if (currentTitleBaseline != AlignmentLine.Unspecified && baseline != AlignmentLine.Unspecified) {
            currentTitleBaseline - baseline
        } else {
            ((currentHeight ?: height) - height) / 2
        }
}

private fun Modifier.closingWorkStageEvents(): Modifier = focusProperties { canFocus = false }
    .clearAndSetSemantics { hideFromAccessibility() }
    .pointerInput(Unit) {
        awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume() }
    }

@Composable
private fun AuroraStageResult(
    result: String?, content: ReplyHistoryContent?, axis: Dp, touch: Boolean,
    reveal: Boolean, animateOnEntry: Boolean, stepId: String,
) {
    if (result != null) {
        // Equal 8dp above and below every intermediate result (operator: «8dp оптимально»).
        AuroraWorkResult(
            result, content, touch,
            Modifier.fillMaxWidth().timelineLine(axis).padding(
                start = workContentInset(touch),
                top = AuroraLayout.Space,
            ),
            reveal = reveal, animateOnEntry = animateOnEntry, stepId = stepId,
        )
    }
}

@Composable
private fun AuroraStageEvents(
    replyId: String,
    step: Step,
    expandedEvents: Set<String>,
    earlierPhase: Boolean,
    connectedBelow: Boolean,
    standalone: Boolean,
    axis: Dp,
    interruptedSingleEvent: Boolean,
    touch: Boolean,
    current: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    workMenu: AuroraWorkMenu? = null,
    arrivals: List<AuroraWorkEventEntrance?>,
    reveal: Boolean,
    stageAnimations: MutableSet<() -> Boolean>?,
) {
    val gap = if (touch) AuroraLayout.SmallGap else AuroraLayout.Space
    Column(modifier) {
        step.events.forEachIndexed { index, event ->
            key(event.id) {
                val entrance = arrivals.getOrNull(index)
                if (!standalone) {
                    val connector = Modifier.timelineLine(axis, progress = entrance?.let { { it.gapProgress } })
                    Spacer(connector.fillMaxWidth().height(gap))
                }
                val open = "$replyId/${step.id}/${event.id}" in expandedEvents
                val after = connectedBelow || index < step.events.lastIndex
                val region = if (open && workMenu != null) {
                    val label = if (event.kind == WorkEventKind.Thinking) "Свернуть размышления" else "Свернуть инструмент"
                    workMenu.region(AiStudioAction.SetWorkExpanded(replyId, false, step.id, event.id), label)
                } else Modifier
                AuroraWorkEvent(
                    event, open, current, connectedBelow = after, touch, axis,
                    standalone = standalone, connectedAbove = !standalone || earlierPhase,
                    markerDiameter = if (interruptedSingleEvent) AuroraLayout.ActiveMarker else AuroraLayout.NavigationStatus,
                    modifier = region,
                    entrance = entrance,
                    next = arrivals.getOrNull(index + 1),
                    reveal = reveal,
                    reference = AuroraReferenceSelection(replyId, Kind.ToolCall, step.id, event.id),
                    heightAnimations = stageAnimations,
                    fileContent = {
                        AuroraArtifactRows(
                            event.files, replyId, touch, onAction,
                            Modifier.padding(top = AuroraLayout.SmallGap, end = AuroraLayout.Space),
                        )
                    },
                ) {
                    onAction(AiStudioAction.ToggleWorkEvent(replyId, step.id, event.id))
                }
            }
        }
    }
}

@Composable
private fun AuroraPastWorkHeader(
    step: Step, expanded: Boolean, before: Boolean, after: Boolean, axis: Dp, touch: Boolean,
    focus: FocusRequester, next: AuroraWorkEventEntrance?, titleRevealKey: Any, placement: Modifier,
    headerProgress: () -> Float, onClick: () -> Unit,
) {
    val target = if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopWorkDisclosureTarget
    val expandable = step.events.isNotEmpty() || step.details.isNotBlank()
    val labelInset = if (expandable && !touch) AuroraLayout.SmallGap else Dp.Hairline
    // The connector owns the interpolated row bounds. Only its content follows the title baseline.
    val touchMarkerShift = with(LocalDensity.current) { ((AuroraLayout.WorkTitleLine - target) / 2).toPx() }
    val marker = Modifier.fillMaxWidth().timelineMarker(
        step.status, axis, if (touch) target / 2 else null, before, after, touch, next = next,
        offsetY = { if (touch) touchMarkerShift * (1f - headerProgress()) else 0f },
    ).then(placement).padding(start = workContentInset(touch) - labelInset)
    val role = if (touch) AuroraWorkRole.Action else AuroraWorkRole.StageTitle
    val ink = AuroraColors.WorkMuted
    val inset = if (touch) AuroraLayout.ControlGap else AuroraLayout.SmallGap
    if (!expandable) {
        val textInset = if (touch) inset else with(LocalDensity.current) {
            maxOf(Dp.Hairline, (target - HbTypography.PaneTitle.lineHeight.toDp()) / 2)
        }
        AuroraWorkText(
            step.title, role, marker.padding(vertical = textInset).workTitleBaseline(),
            color = ink, revealKey = titleRevealKey,
        )
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val showChevron = hovered || focused && HbFocusIndication.keyboardNavigation
    val reducedMotion = HbTheme.motion == HbMotionPreference.Reduced
    val chevronAlpha by animateFloatAsState(
        if (showChevron) 1f else 0f, tween(HbMotions.Default.smallStateChangeMs), label = "Stage chevron",
    )
    val calls = step.events.size
    val running = step.events.count { it.status == StepStatus.Current }
    AuroraControl(
        onClick,
        marker.focusRequester(focus).onFocusChanged { focused = it.isFocused }.hoverable(interaction, enabled = !touch)
            .semantics { stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто" },
        touch = touch, background = Color.Transparent,
        round = false, horizontalPadding = Dp.Hairline,
        minimumTarget = target,
    ) {
        if (touch) {
            AuroraWorkText(step.title, role, Modifier.weight(1f, fill = false), color = ink, revealKey = titleRevealKey)
            AuroraWorkChevron(expanded, Modifier.padding(start = AuroraLayout.Space))
        } else {
            Row(
                Modifier.weight(1f).padding(start = labelInset, end = AuroraLayout.Space).padding(vertical = Dp.Hairline),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuroraWorkText(
                    step.title, role, Modifier.weight(1f, fill = false)
                        .workTitleBaseline(), color = ink, revealKey = titleRevealKey,
                )
                AuroraWorkChevron(
                    expanded,
                    Modifier.padding(start = AuroraLayout.Space)
                        .offset(y = AuroraLayout.DesktopWorkStageChevronOffset * HbTheme.textScale)
                        .graphicsLayer {
                            alpha = if (reducedMotion) (if (showChevron) 1f else 0f) else chevronAlpha
                        },
                    tint = AuroraColors.WorkMuted,
                )
            }
            if (calls > 0) {
                val count = if (running > 0) "$running в работе" else auroraWorkCount(calls, "вызов", "вызова", "вызовов")
                AuroraWorkText(
                    count, AuroraWorkRole.Metadata, Modifier.padding(end = AuroraLayout.DesktopWorkCountEndInset),
                    color = AuroraColors.WorkMuted, maxLines = 1,
                )
            }
        }
    }
}

private fun workContentInset(touch: Boolean) =
    if (touch) AuroraLayout.DesktopTarget else AuroraLayout.DesktopWorkContentInset

/** Indent of an event's TEXT (right of the axis line); interim/results align under the line. */
private fun workTextInset(touch: Boolean) =
    workContentInset(touch) +
        (if (touch) AuroraLayout.FileTile - AuroraLayout.Glyph else AuroraLayout.Glyph) +
        AuroraLayout.Space

@Composable
internal fun AuroraWorkChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = AuroraColors.Muted,
    expansion: (() -> Float)? = null,
) {
    val rotation = if (expansion == null) {
        val target = if (expanded) 0f else ChevronRightRotation
        if (HbTheme.motion == HbMotionPreference.Reduced) {
            modifier.rotate(target)
        } else {
            val angle by animateFloatAsState(target, tween(HbMotions.Default.smallStateChangeMs), label = "Work chevron")
            modifier.graphicsLayer { rotationZ = angle }
        }
    } else modifier.graphicsLayer { rotationZ = ChevronRightRotation * (1f - expansion()) }
    HbIcon(HbIconGlyph.ChevronDown, rotation, tint = tint, size = AuroraLayout.Glyph)
}

internal fun Modifier.timelineMarker(
    status: StepStatus,
    axis: Dp,
    y: Dp?,
    before: Boolean,
    after: Boolean,
    touch: Boolean,
    event: Boolean = false,
    diameter: Dp = if (status == StepStatus.Current && !event) AuroraLayout.ActiveMarker else AuroraLayout.NavigationStatus,
    filled: Boolean = !event && status == StepStatus.Done,
    offsetY: () -> Float = { 0f },
    entrance: AuroraWorkEventEntrance? = null,
    next: AuroraWorkEventEntrance? = null,
    headerHeight: (() -> Int)? = null,
): Modifier = drawBehind {
    val point = Offset(axis.toPx(), (y?.toPx() ?: size.height / 2f) + offsetY())
    val radius = diameter.toPx() / 2
    val lineWidth = AuroraLayout.Stroke.toPx()
    val color = if (!touch && filled && status == StepStatus.Done) {
        AuroraColors.StageComplete
    } else status.markerColor(event)
    val progress = entrance?.markerProgress ?: 1f
    if (before && progress > 0f) {
        drawLine(AuroraColors.StageLine, Offset(point.x, 0f), Offset(point.x, point.y * progress), lineWidth)
    }
    if (progress < 1f) return@drawBehind
    val tail = when {
        // Expanded details already have a line; a new tool must not restart that segment.
        headerHeight?.let { size.height > it() } == true -> 1f
        after -> next?.previousProgress ?: 1f
        else -> 0f
    }
    if (tail > 0f) {
        drawLine(AuroraColors.StageLine, point, Offset(point.x, point.y + (size.height - point.y) * tail), lineWidth)
    }
    if (filled) {
        drawCircle(color, radius = radius, center = point)
    } else {
        drawCircle(AuroraColors.Pearl, radius = radius, center = point)
        val stroke = if (event) AuroraLayout.WorkEventStroke.toPx() else lineWidth * 2
        val strokeRadius = if (touch) radius else radius - stroke / 2
        drawCircle(color, radius = strokeRadius, center = point, style = Stroke(stroke))
    }
}

private fun StepStatus.markerColor(event: Boolean): Color = when (this) {
    StepStatus.Current -> if (event) AuroraColors.WorkRunning else AuroraColors.Primary
    StepStatus.Done -> if (event) AuroraColors.Green else AuroraColors.StageComplete
    StepStatus.Stopped -> AuroraColors.WorkRunning
    StepStatus.Failed -> AuroraColors.Error
}

private const val ChevronRightRotation = -90f

private fun Modifier.timelineLine(axis: Dp, progress: (() -> Float)? = null): Modifier = drawBehind {
    val x = axis.toPx()
    val end = size.height * (progress?.invoke() ?: 1f)
    if (end > 0f) drawLine(AuroraColors.StageLine, Offset(x, 0f), Offset(x, end), AuroraLayout.Stroke.toPx())
}
