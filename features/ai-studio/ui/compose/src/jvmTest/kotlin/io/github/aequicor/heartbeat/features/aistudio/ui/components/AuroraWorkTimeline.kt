package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Transition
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Reply
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyHistoryContent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Step
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout

// Original display used by the pre-migration interaction and pixel regression tests.
/**
 * Completed stages do not change while the turn runs. Retaining their draw commands in a layer
 * keeps a long work history from being re-recorded for every frame of the live stage.
 */
private val RetainedStageLayer = Modifier.graphicsLayer { }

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
    val reflow = LocalAuroraHistoryReflow.current
    val timelineHeight = remember(reply.id, reflow) { WorkTimelineHeight(reply.id, reflow) }
    val region = if (!active && workMenu != null) {
        workMenu.region(AiStudioAction.ToggleWork(reply.id), "Свернуть ход работы")
    } else Modifier
    Column(
        modifier.then(region).fillMaxWidth()
            .padding(horizontal = if (touch) AuroraLayout.ContentInset else AuroraLayout.DesktopMessageHorizontalInset)
            .padding(vertical = inset),
    ) {
        if (preparation != null) {
            val lineHeight = HbTypography.Body.lineHeight
            val firstLine = with(LocalDensity.current) { lineHeight.toDp() }
            var textEnd by remember(reply.id) { mutableStateOf(0) }
            val standalone = reply.steps.isEmpty()
            val promotion = LocalAuroraReplyPromotion.current
            AuroraWorkResult(
                preparation, reply.interimContent, touch,
                Modifier.fillMaxWidth().timelineMarker(
                    StepStatus.Done, axis, firstLine / 2, before = false, after = reply.steps.isNotEmpty(), touch = false,
                    hasFollowingLines = { textEnd > 0 },
                    tailEnd = if (standalone) ({ textEnd.toFloat() }) else null,
                ).padding(start = workContentInset(touch), bottom = AuroraLayout.Space)
                    .trackWorkTextLines {
                        textEnd = it
                        if (standalone) promotion?.interimLineEnd = it
                    },
                reveal = entrance != null, animateOnEntry = entrance?.interim == false,
            )
        }
        var previousHandoff: StageHandoff? = null
        reply.steps.forEachIndexed { index, step ->
            key(step.id) {
                val stageHeight = remember { WorkStageHeight() }
                DisposableEffect(stageHeight, timelineHeight) {
                    timelineHeight.stages += stageHeight
                    onDispose { timelineHeight.stages -= stageHeight }
                }
                val current = step.status == StepStatus.Current ||
                    fadingPromotedWork && entrance?.currentStepId == step.id
                val newStage = entrance != null && index >= entrance.stepCount
                val followsInterim = index > 0 && reply.steps[index - 1].result != null
                val predecessor = previousHandoff
                val handoff = rememberStageHandoff(
                    current, step.result != null, active, timelineHeight, stageAnimations,
                )
                previousHandoff = handoff
                val enter = stageEntrance(
                    newStage && index > 0, followsInterim, predecessor, axis, stageHeight.outer,
                    timelineHeight, stageAnimations,
                )
                val stage: @Composable () -> Unit = {
                    AuroraWorkStage(
                        reply.id, step, "${reply.id}/${step.id}" in expandedSteps, expandedEvents,
                        earlierPhase = preparation != null || index > 0, laterPhase = index < reply.steps.lastIndex,
                        axis, interruptedSingleEvent, touch, onAction, onDisclosure, workMenu, entrance,
                        workingReply = active, stageAnimations = stageAnimations, current = current,
                        trailingInterim = touch && index == reply.steps.lastIndex && interim != null,
                        modifier = enter.then(if (current) Modifier else RetainedStageLayer),
                        gapBefore = index > 0 && (!touch || followsInterim),
                        handoff = handoff,
                        stageHeight = stageHeight,
                        timelineHeight = timelineHeight,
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
    val workspaceInk = AuroraColors.current
    val title = step.activeTitle.ifBlank { "Агент работает" }
    val grouped = step.events.isNotEmpty() || earlierPhase && (touch || step.activeTitle.isNotBlank())
    val ink = if (grouped) workspaceInk.WorkMuted else workspaceInk.WorkInk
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
    handoff: StageHandoff?,
    stageHeight: WorkStageHeight,
    timelineHeight: WorkTimelineHeight,
) {
    val workspaceInk = AuroraColors.current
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
        updateTransition(StageEventsDisclosure(showEvents, current), label = "Stage disclosure")
    }
    if (visibility != null && stageAnimations != null) {
        DisposableEffect(visibility, stageAnimations) {
            val running = { visibility.currentState != visibility.targetState || visibility.isRunning }
            stageAnimations += running
            onDispose { stageAnimations -= running }
        }
    }
    val titleTransition = visibility?.animateFloat(
        transitionSpec = { if (stageMotion) handoffTween(step.result != null) else snap() },
        label = "Stage header handoff",
    ) { disclosure -> if (disclosure.current) 0f else 1f }
    val automaticHandoff = handoff?.takeIf { !current && step.result != null }
    val headerHandoff = automaticHandoff?.completion?.asState() ?: titleTransition
    val finishingStage by remember(automaticHandoff) {
        derivedStateOf { automaticHandoff != null && automaticHandoff.completion.value < 1f }
    }
    val eventBounds = stageHeight.events
    val disclosureScope = rememberCoroutineScope()
    var heldExpansion by remember { mutableStateOf<Float?>(null) }
    var tookOverDisclosure by remember(automaticHandoff) { mutableStateOf(false) }
    val takesOverNow = finishingStage && !standalone && expanded
    if (takesOverNow) SideEffect { tookOverDisclosure = true }
    val manualTakeover = tookOverDisclosure || takesOverNow
    val foldingGroup = finishingStage && !showEvents && !manualTakeover
    val targetExpansion = if (showEvents) 1f else 0f
    val expansion = if (visibility == null) null else remember(foldingGroup) {
        Animatable(if (manualTakeover) eventBounds.visibleFraction ?: targetExpansion else targetExpansion)
    }
    if (manualTakeover && !finishingStage) {
        val settled by remember(expansion, targetExpansion) {
            derivedStateOf { expansion?.value == targetExpansion }
        }
        if (settled) SideEffect { tookOverDisclosure = false }
    }
    val fraction = remember(foldingGroup, headerHandoff, expansion) {
        if (foldingGroup && headerHandoff != null) {
            { 1f - headerHandoff.value }
        } else {
            { heldExpansion ?: expansion?.value ?: 1f }
        }
    }
    SideEffect {
        // A disclosure can take over after the automatic animator has published this frame's
        // height. Rebind and publish from the amount still visible when the operator clicked.
        if (eventBounds.follow(fraction)) timelineHeight.publish()
    }
    if (expansion != null && !foldingGroup) {
        LaunchedEffect(expansion, showEvents, current) {
            if (!stageMotion) {
                expansion.snapTo(targetExpansion)
            } else {
                val hasExpandedOutput = step.events.any { "$replyId/${step.id}/${it.id}" in expandedEvents }
                val animation = if (hasExpandedOutput) StageCompletionTween else tween(HbMotions.Default.ordinaryTransitionMs)
                expansion.animateTo(targetExpansion, animation) { timelineHeight.publish() }
            }
        }
        if (stageAnimations != null) {
            DisposableEffect(expansion, stageAnimations, showEvents) {
                val running = { expansion.value != if (showEvents) 1f else 0f }
                stageAnimations += running
                onDispose { stageAnimations.remove(running) }
            }
        }
    }
    val departingEvents by remember(expansion) { derivedStateOf { (expansion?.value ?: 0f) > 0f } }
    val keepEvents = showEvents || departingEvents || foldingGroup && step.events.isNotEmpty()
    var lastOpenEvents by remember { mutableStateOf(expandedEvents) }
    if (!foldingGroup) SideEffect { lastOpenEvents = expandedEvents }
    val visibleExpandedEvents = if (foldingGroup) lastOpenEvents else expandedEvents
    val outgoingGoal = headerHandoff?.takeIf { standalone && finishingStage }?.let { state -> { 1f - state.value } }
    val showDetails = !keepEvents && expanded && step.details.isNotBlank()
    val hasFollowingContent = laterPhase || step.result != null || trailingInterim
    val connectHeader = keepEvents || showDetails || hasFollowingContent
    val header = remember { WorkStageHeaderGeometry() }
    val arrivals = if (keepEvents && entrance != null) step.events.map { event ->
        key(event.id) {
            rememberWorkEventEntrance((step.id to event.id) !in entrance.events) { timelineHeight.publish() }
        }
    } else emptyList()
    val region = if (open && !current && !standalone && workMenu != null) {
        workMenu.region(AiStudioAction.SetWorkExpanded(replyId, false, step.id), "Свернуть этап")
    } else Modifier
    Column(modifier.then(region)) {
        if (gapBefore) {
            Spacer(Modifier.fillMaxWidth().height(AuroraLayout.Space).timelineLine(axis))
        }
        if (!standalone || outgoingGoal != null) {
            val placement = if (headerHandoff == null) Modifier else Modifier.layout { measurable, constraints ->
                val title = measurable.measure(constraints)
                val baseline = title[WorkTitleBaseline]
                if (current) header.record(title.height, baseline)
                val remaining = 1f - headerHandoff.value
                val initialHeight = header.currentHeight ?: title.height
                val height = if (automaticHandoff != null && !standalone) {
                    stageHeight.title.measure(initialHeight.toFloat(), title.height.toFloat(), constraints) {
                        headerHandoff.value
                    }
                } else constraints.constrainHeight(
                    (title.height + (initialHeight - title.height) * remaining).roundToInt(),
                )
                val shift = header.titleShift(baseline, title.height) * remaining
                layout(title.width, height) {
                    title.placeRelative(0, shift.roundToInt())
                }
            }
            if (current || outgoingGoal != null) {
                val goal = if (outgoingGoal == null) Modifier else {
                    Modifier.revealWorkHeight(stageHeight.title, outgoingGoal).graphicsLayer { alpha = outgoingGoal() }
                }
                Box(goal.then(placement)) {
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
                    if (expanded || !open) {
                        val visible = eventBounds.visibleFraction
                        if (!foldingGroup && expansion?.isRunning == true && visible != null) {
                            // An animator can publish a value just before the click, while layout
                            // still shows the prior frame. Hold that measured position on reversal.
                            heldExpansion = visible
                            timelineHeight.publish()
                            disclosureScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    expansion.snapTo(visible)
                                } finally {
                                    heldExpansion = null
                                    timelineHeight.publish()
                                }
                            }
                        }
                        onAction(AiStudioAction.ToggleStep(replyId, step.id))
                    }
                }
            }
        }
        if (keepEvents) {
            val interaction = if (showEvents) Modifier.onFocusChanged {
                eventsHaveFocus = it.hasFocus
                if (current || standalone || !it.hasFocus) retainFocusedEvents = it.hasFocus
            }.focusGroup() else Modifier.closingWorkStageEvents()
            val fades = foldingGroup || manualTakeover
            val track = if (fades && hasFollowingContent) Modifier.timelineLine(axis) else Modifier
            val height = if (expansion == null) track else track.revealWorkHeight(eventBounds, fraction)
            val presentation = if (fades) height.graphicsLayer {
                val visible = fraction()
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = visible
                translationY = -AuroraLayout.SmallGap.toPx() * (1f - visible)
            } else height
            AuroraStageEvents(
                replyId, step, visibleExpandedEvents, earlierPhase, hasFollowingContent, standalone, axis,
                interruptedSingleEvent, touch, current,
                onAction = onAction,
                modifier = presentation.then(interaction),
                outgoingGroupGap = outgoingGoal,
                foldingStage = foldingGroup,
                workMenu = workMenu,
                arrivals = arrivals,
                reveal = entrance != null,
                stageAnimations = stageAnimations,
                rowHeights = stageHeight.rows,
            )
        } else if (showDetails) {
            val selection = rememberSelectionState()
            AuroraReferenceRegion(
                AuroraReferenceSelection(replyId, Kind.Reasoning, step.id), step.details, selection,
                Modifier.fillMaxWidth().timelineLine(axis),
            ) {
                SelectionContainer(state = selection) {
                    AuroraReplyText(
                        step.details, Modifier.padding(
                            start = workTextInset(touch), top = if (touch) Dp.Hairline else AuroraLayout.Space,
                        ),
                        HbTypography.Detail.copy(color = workspaceInk.WorkInk),
                    )
                }
            }
        }
        // The live interim message of a running turn is carried by the current stage until stopReason
        // promotes it to the final answer, so the result must render for the current stage as well.
        AuroraStageResult(
            step.result, step.resultContent, axis, touch,
            reveal = entrance != null, animateOnEntry = entrance?.results?.contains(step.id) == false, stepId = step.id,
            modifier = stageResultEntrance(handoff, current, stageHeight.result),
        )
    }
}

private data class StageEventsDisclosure(val show: Boolean, val current: Boolean)

private val StageCompletionTween = tween<Float>(
    HbMotions.Default.deliberateTransitionMs, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f),
)

private fun Transition.Segment<StageEventsDisclosure>.handoffTween(hasResult: Boolean) =
    if (initialState.current && !targetState.current && hasResult) {
        StageCompletionTween
    } else tween(HbMotions.Default.ordinaryTransitionMs)

private class StageHandoff(current: Boolean, hasResult: Boolean) {

    val completion = Animatable(if (current) 0f else 1f)
    val result = Animatable(if (hasResult) 1f else 0f)
    var resultReadability by mutableFloatStateOf(if (hasResult) 1f else 0f)
}

@Composable
private fun rememberStageHandoff(
    current: Boolean,
    hasResult: Boolean,
    active: Boolean,
    timelineHeight: WorkTimelineHeight,
    stageAnimations: MutableSet<() -> Boolean>?,
): StageHandoff? {
    if (!active || HbTheme.motion == HbMotionPreference.Reduced) return null
    val handoff = remember { StageHandoff(current, hasResult) }
    LaunchedEffect(handoff, current, hasResult) {
        if (current) {
            handoff.completion.snapTo(0f)
            if (hasResult) {
                handoff.result.animateTo(1f, StageCompletionTween) { timelineHeight.publish() }
            } else handoff.result.snapTo(0f)
        } else if (hasResult) {
            handoff.completion.animateTo(1f, StageCompletionTween) { timelineHeight.publish() }
        } else {
            handoff.completion.snapTo(1f)
        }
    }
    if (stageAnimations != null && hasResult) {
        DisposableEffect(handoff, current, stageAnimations) {
            val running = {
                if (current) handoff.result.value < 1f else handoff.completion.value < 1f
            }
            stageAnimations.add(running)
            onDispose { stageAnimations.remove(running) }
        }
    }
    return handoff
}

@Composable
private fun stageResultEntrance(handoff: StageHandoff?, current: Boolean, bounds: StageHeight): Modifier {
    if (handoff == null) return Modifier
    // If the following stage arrives during the introduction, continue from the amount already shown.
    val carried = remember(handoff, current) { handoff.result.value }
    val lineHeight = auroraMessageStyle().lineHeight
    val progress = if (current) handoff.result::value else handoff.completion::value
    return Modifier.clipToBounds().layout { measurable, constraints ->
        val result = measurable.measure(constraints)
        val start = if (current) 0f else result.height * carried
        val height = bounds.measure(start, result.height.toFloat(), constraints, progress)
        val top = AuroraLayout.Space.roundToPx()
        val line = minOf(lineHeight.roundToPx(), result.height - top).coerceAtLeast(1)
        val lineEnd = minOf(top + line, result.height)
        val readable = minOf(top + (line * 0.7f).roundToInt(), lineEnd - 1)
        handoff.resultReadability = ((height - readable).toFloat() / (lineEnd - readable)).coerceIn(0f, 1f)
        layout(result.width, height) { result.placeRelative(0, 0) }
    }
}

@Composable
private fun stageEntrance(
    newStage: Boolean, followsInterim: Boolean, predecessor: StageHandoff?, axis: Dp,
    bounds: StageHeight, timelineHeight: WorkTimelineHeight,
    stageAnimations: MutableSet<() -> Boolean>?,
): Modifier {
    val workspaceInk = AuroraColors.current
    if (!remember { newStage } || HbTheme.motion == HbMotionPreference.Reduced) return Modifier
    val shared = remember { predecessor?.takeIf { followsInterim && it.completion.value < 1f } }
    if (shared != null) {
        // Reserve the successor's space on the same curve as the outgoing stage, then show
        // its title once the result can be read. Keep the connector visible through that space.
        return Modifier.drawBehind {
            if (shared.resultReadability < 1f) {
                val x = axis.toPx()
                drawLine(workspaceInk.StageLine, Offset(x, 0f), Offset(x, size.height), AuroraLayout.Stroke.toPx())
            }
        }.revealWorkHeight(bounds) { shared.completion.value }
            .graphicsLayer { alpha = shared.resultReadability }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        val animation = if (followsInterim) StageCompletionTween else tween(HbMotions.Default.ordinaryTransitionMs)
        progress.animateTo(1f, animation) { timelineHeight.publish() }
    }
    if (stageAnimations != null) {
        DisposableEffect(progress, stageAnimations) {
            val running = { progress.value < 1f }
            stageAnimations.add(running)
            onDispose { stageAnimations.remove(running) }
        }
    }
    return Modifier.revealWorkHeight(bounds) { progress.value }
}

private class WorkTimelineHeight(
    private val replyId: String,
    private val reflow: AuroraHistoryReflow?,
) {

    val stages = mutableSetOf<WorkStageHeight>()

    fun publish() {
        if (reflow != null && !reflow.commitsReplyHeight(replyId)) {
            reflow.stageResizingBeforeMeasure(replyId, stages.sumOf { it.delta() })
        }
    }
}

private class WorkStageHeight {

    val outer = StageHeight()
    val title = StageHeight()
    val result = StageHeight()
    val events = StageHeight()
    val rows = mutableSetOf<StageHeight>()

    // Rows grow inside the group's clip, and the group can grow inside an entering stage.
    // Round at each measured boundary so their changes contribute to the viewport only once.
    fun delta(): Int = outer.delta(title.delta() + result.delta() + events.delta(rows.sumOf { it.delta() }))
}

private class StageHeight {

    private var start = 0f
    private var end = 0f
    private var constraints: Constraints? = null
    private var visibleHeight = 0
    private var progress: () -> Float = { 1f }

    var visibleFraction: Float? = null
        private set

    fun follow(progress: () -> Float): Boolean {
        if (this.progress === progress) return false
        this.progress = progress
        return true
    }

    fun measure(start: Float, end: Float, constraints: Constraints, progress: () -> Float): Int {
        this.start = start
        this.end = end
        this.constraints = constraints
        this.progress = progress
        val fraction = progress()
        visibleFraction = fraction
        visibleHeight = heightAt(constraints, fraction, 0)
        return visibleHeight
    }

    fun delta(childrenDelta: Int = 0): Int =
        constraints?.let { heightAt(it, progress(), childrenDelta) - visibleHeight } ?: childrenDelta

    private fun heightAt(constraints: Constraints, fraction: Float, childrenDelta: Int): Int =
        constraints.constrainHeight((start + (end + childrenDelta - start) * fraction).roundToInt())
}

private fun Modifier.revealWorkHeight(bounds: StageHeight? = null, progress: () -> Float): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val body = measurable.measure(constraints)
        val height = bounds?.measure(0f, body.height.toFloat(), constraints, progress)
            ?: constraints.constrainHeight((body.height * progress()).roundToInt())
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
    reveal: Boolean, animateOnEntry: Boolean, stepId: String, modifier: Modifier,
) {
    if (result != null) {
        // Equal 8dp above and below every intermediate result (operator: «8dp оптимально»).
        AuroraWorkResult(
            result, content, touch,
            modifier.fillMaxWidth().timelineLine(axis).padding(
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
    rowHeights: MutableSet<StageHeight>,
    outgoingGroupGap: (() -> Float)? = null,
    foldingStage: Boolean = false,
) {
    Column(modifier) {
        step.events.forEachIndexed { index, event ->
            key(event.id) {
                val entrance = arrivals.getOrNull(index)
                val open = "$replyId/${step.id}/${event.id}" in expandedEvents
                val after = connectedBelow || index < step.events.lastIndex
                val region = if (open && workMenu != null) {
                    val label = if (event.kind == WorkEventKind.Thinking) "Свернуть размышления" else "Свернуть инструмент"
                    workMenu.region(AiStudioAction.SetWorkExpanded(replyId, false, step.id, event.id), label)
                } else Modifier
                val row = if (entrance == null) Modifier else {
                    val bounds = remember { StageHeight() }
                    DisposableEffect(bounds, rowHeights, stageAnimations) {
                        val running = { !entrance.ready }
                        rowHeights += bounds
                        stageAnimations?.add(running)
                        onDispose {
                            rowHeights -= bounds
                            stageAnimations?.remove(running)
                        }
                    }
                    Modifier.revealWorkHeight(bounds) { entrance.heightProgress }
                }
                Column(row) {
                    val followsGroupHeader = !standalone || outgoingGroupGap != null
                    val needsGap = if (touch) followsGroupHeader else index > 0 || followsGroupHeader
                    if (needsGap) {
                        val connector = Modifier.timelineLine(axis, progress = entrance?.let { { it.gapProgress } })
                        val gapHeight = outgoingGroupGap?.let { Modifier.revealWorkHeight(progress = it) } ?: Modifier
                        val gap = if (touch) AuroraLayout.SmallGap else AuroraLayout.Space
                        Spacer(gapHeight.then(connector).fillMaxWidth().height(gap))
                    }
                    AuroraWorkEvent(
                        event, open, current, connectedBelow = after, touch, axis,
                        standalone = standalone, connectedAbove = !standalone || earlierPhase || outgoingGroupGap != null,
                        markerDiameter = if (interruptedSingleEvent) AuroraLayout.ActiveMarker else AuroraLayout.NavigationStatus,
                        modifier = region,
                        entrance = entrance,
                        next = arrivals.getOrNull(index + 1),
                        reveal = reveal,
                        reference = AuroraReferenceSelection(replyId, Kind.ToolCall, step.id, event.id),
                        heightAnimations = stageAnimations,
                        foldingStage = foldingStage || outgoingGroupGap != null,
                        closingAnimation = StageCompletionTween.takeIf { outgoingGroupGap != null },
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
}

@Composable
private fun AuroraPastWorkHeader(
    step: Step, expanded: Boolean, before: Boolean, after: Boolean, axis: Dp, touch: Boolean,
    focus: FocusRequester, next: AuroraWorkEventEntrance?, titleRevealKey: Any, placement: Modifier,
    headerProgress: () -> Float, onClick: () -> Unit,
) {
    val workspaceInk = AuroraColors.current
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
    val ink = workspaceInk.WorkMuted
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
            AuroraWorkText(
                step.title, role, Modifier.weight(1f, fill = false), color = ink, revealKey = titleRevealKey,
            )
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
                    tint = workspaceInk.WorkMuted,
                )
            }
            if (calls > 0) {
                val count = if (running > 0) "$running в работе" else auroraWorkCount(calls, "вызов", "вызова", "вызовов")
                AuroraWorkText(
                    count, AuroraWorkRole.Metadata, Modifier.padding(end = AuroraLayout.DesktopWorkCountEndInset)
                        .graphicsLayer { alpha = headerProgress() },
                    color = workspaceInk.WorkMuted, maxLines = 1,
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
    hasFollowingLines: () -> Boolean = { false },
    markerOpacity: () -> Float = { 1f },
    tailEnd: (() -> Float)? = null,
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
        hasFollowingLines() -> 1f
        headerHeight?.let { size.height > it() } == true -> 1f
        after -> next?.previousProgress ?: 1f
        else -> 0f
    }
    val opacity = markerOpacity()
    val end = tailEnd?.invoke() ?: size.height
    if (tail > 0f && end > point.y && opacity > 0f) {
        drawLine(
            AuroraColors.StageLine, point, Offset(point.x, point.y + (end - point.y) * tail), lineWidth, alpha = opacity,
        )
    }
    if (filled) {
        drawCircle(color, radius = radius, center = point, alpha = opacity)
    } else {
        drawCircle(AuroraColors.Pearl, radius = radius, center = point)
        val stroke = if (event) AuroraLayout.WorkEventStroke.toPx() else lineWidth * 2
        val strokeRadius = if (touch) radius else radius - stroke / 2
        drawCircle(color, radius = strokeRadius, center = point, style = Stroke(stroke))
    }
}

internal fun Modifier.trackWorkTextLines(onChange: (Int) -> Unit): Modifier = layout { measurable, constraints ->
    val body = measurable.measure(constraints)
    layout(body.width, body.height) {
        body.placeRelative(0, 0)
        // A fallback font or emoji can make a single line taller without adding a baseline.
        val first = body[FirstBaseline]
        val last = body[LastBaseline]
        onChange(if (first != AlignmentLine.Unspecified && last > first && last <= body.height) last else 0)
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
