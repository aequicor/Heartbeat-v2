package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.zIndex
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as AuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraWorkspace as Chrome
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.StepStatus
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.DetailFormat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ToolOperation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEvent
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection.Kind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.WorkEventKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.commandCodeDetails
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.diffCodeDetails
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.readCodeDetails
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AuroraWorkEvent(
    event: WorkEvent,
    expanded: Boolean,
    current: Boolean,
    connectedBelow: Boolean,
    touch: Boolean,
    axis: Dp = AuroraLayout.WorkAxis,
    standalone: Boolean = false,
    connectedAbove: Boolean = true,
    markerDiameter: Dp = AuroraLayout.NavigationStatus,
    modifier: Modifier = Modifier,
    entrance: AuroraWorkEventEntrance? = null,
    next: AuroraWorkEventEntrance? = null,
    reveal: Boolean = false,
    reference: AuroraReferenceSelection? = null,
    heightAnimations: MutableSet<() -> Boolean>? = null,
    foldingStage: Boolean = false,
    closingAnimation: FiniteAnimationSpec<Float>? = null,
    fileContent: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val thinking = event.kind == WorkEventKind.Thinking
    val disclosureAnimation = closingAnimation.takeUnless { expanded } ?: tween(HbMotions.Default.ordinaryTransitionMs)
    val transition = rememberThinkingHeaderTransition(thinking, expanded, disclosureAnimation)
    val scope = if (transition != null) rememberCoroutineScope() else null
    val toggle = {
        if (scope != null) transition?.holdPlacedProgress(scope)
        onClick()
    }
    val motion = transition?.takeIf { it.isActive(expanded) }
    val sharedCaption = if (!touch && thinking) rememberSharedThinkingCaption(event) else null
    val previewDocument = sharedCaption.takeIf { event.hasUnloadedDetails || event.summary.trim() == event.details.trim() }
    val thinkingPreview = if (thinking) rememberThinkingPreview(event, previewDocument) else null
    val targetExpansion = if (expanded) 1f else 0f
    val detailsExpansion = if (thinking || HbTheme.motion == HbMotionPreference.Reduced) null else {
        val animation = remember(event.id) { Animatable(targetExpansion) }
        LaunchedEffect(targetExpansion) {
            animation.animateTo(targetExpansion, disclosureAnimation)
        }
        animation
    }
    val keepExpandingDetails by remember(detailsExpansion) {
        derivedStateOf { (detailsExpansion?.value ?: 0f) > 0f }
    }
    if (heightAnimations != null && (motion != null || detailsExpansion != null)) {
        DisposableEffect(motion, expanded, detailsExpansion, heightAnimations) {
            val resizing = { motion?.isResizing(expanded) ?: (detailsExpansion?.value != targetExpansion) }
            heightAnimations.add(resizing)
            onDispose { heightAnimations.remove(resizing) }
        }
    }
    val target = if (touch) AuroraLayout.WorkEventTarget else AuroraLayout.WorkTitleLine
    var headerHeight by remember { mutableIntStateOf(with(density) { target.roundToPx() }) }
    var lastLabelLine by remember(event.id, event.kind, touch) { mutableIntStateOf(0) }
    // Desktop rows hug their content; the 8dp rhythm comes from the inter-row gap, not padding.
    val inset = if (touch) AuroraLayout.ControlGap else Dp.Hairline
    val titleLine = HbTypography.Label.lineHeight
    // Thinking hugs its content like any tool row: no extra centering inset / bottom space.
    val titleInset = inset
    val titleCenter = with(density) { titleInset.roundToPx() + (titleLine.toPx() / 2f) }
    val marker = Modifier.timelineMarker(
        event.status, axis, Dp.Hairline, before = connectedAbove, after = connectedBelow, touch, event = true,
        diameter = markerDiameter,
        filled = standalone,
        offsetY = { if (thinking) titleCenter else headerHeight / 2f },
        entrance = entrance,
        next = next,
        headerHeight = {
            if (sharedCaption != null || expanded || keepExpandingDetails || motion?.drawDetails == true) headerHeight
            else Int.MAX_VALUE
        },
        hasFollowingLines = { lastLabelLine > 0 },
    ).padding(start = if (touch) AuroraLayout.DesktopTarget else AuroraLayout.DesktopWorkContentInset)
    val ready = entrance?.ready != false
    val opacity = if (entrance == null) null else animateFloatAsState(
        if (ready) 1f else 0f, tween(HbMotions.Default.smallStateChangeMs), label = "Work row entrance",
    )
    val shape = RoundedCornerShape(AuroraLayout.SmallRadius)
    val tint = when {
        !touch || thinking -> Color.Transparent
        current -> AuroraColors.Current
        expanded -> AuroraColors.WorkHistory
        else -> Color.Transparent
    }
    val background = if (tint == Color.Transparent) Modifier
    else Modifier.drawBehind { drawRect(tint, alpha = opacity?.value ?: 1f) }
    var wasExpanded by remember { mutableStateOf(expanded) }
    SideEffect { wasExpanded = expanded }
    val thinkingWidth = if (thinking) Modifier.widthIn(min = Chrome.ThinkingMinWidth * HbTheme.textScale)
    else Modifier
    val streamingThought = thinking && event.status == StepStatus.Current
    var streamedThought by remember(event.id) { mutableStateOf(streamingThought) }
    if (streamingThought && !streamedThought) SideEffect { streamedThought = true }
    // Keep the measured row through the handoff. Dropping its height animation when
    // the thought finishes would expose the unanimated Markdown height in a single frame.
    val rowSize = if (!touch && (streamingThought || streamedThought) &&
        HbTheme.motion != HbMotionPreference.Reduced) {
        val height = remember(event.id) { ThinkingRowHeight() }
        val outgoingHeight = remember(height, foldingStage) {
            height.visible.takeIf { foldingStage && it > 0 }
        }
        DisposableEffect(height, outgoingHeight, heightAnimations) {
            val resizing = { outgoingHeight == null && height.visible != height.content }
            heightAnimations?.add(resizing)
            onDispose { heightAnimations?.remove(resizing) }
        }
        Modifier.onSizeChanged { height.visible = it.height }
            .clipToBounds().layout { measurable, constraints ->
                val content = measurable.measure(constraints)
                val shown = outgoingHeight?.let(constraints::constrainHeight) ?: content.height
                layout(content.width, shown) { content.placeRelative(0, 0) }
            }
            .auroraHeightMotion(HbMotions.Default.smallStateChangeMs, finalResize = false) {}
            .onSizeChanged { height.content = it.height }
    } else Modifier
    Column(modifier.then(marker).then(thinkingWidth).fillMaxWidth().then(rowSize).clip(shape).then(background)) {
        val admission = if (ready) Modifier else Modifier.clearAndSetSemantics {}
        val arrival = if (opacity == null) Modifier else Modifier.graphicsLayer { alpha = opacity.value }
        val header: @Composable () -> Unit = {
            AuroraReferenceRegion(reference?.takeUnless { thinking }, event.summary, objectSelectable = true) {
                AuroraWorkEventHeader(
                    event, expanded, current, touch, motion, sharedCaption != null, thinkingPreview, titleInset, titleCenter,
                    ready, toggle, onLastLabelLine = { lastLabelLine = it },
                    modifier = admission.then(arrival).zIndex(1f)
                        .then(if (touch) Modifier.heightIn(min = target) else Modifier)
                        .onSizeChanged {
                            headerHeight = it.height
                            transition?.recordHeight(expanded, it.height)
                        },
                )
            }
        }
        if (reveal) AuroraWorkReveal(animateInitial = entrance != null, ready = ready, content = header)
        else header()
        if (sharedCaption != null && thinkingPreview != null) {
            AuroraSharedThinkingCaption(
                sharedCaption, event, thinkingPreview, reference, transition?.progress ?: { targetExpansion },
                expanded, ready, admission.then(arrival), toggle,
                onPlaced = { transition?.recordPlacement(it) },
            )
            return@Column
        }
        val fade = if (motion == null) Modifier.auroraFadeInOnEntry(!wasExpanded) else Modifier
            .layout { measurable, constraints ->
                val details = measurable.measure(constraints)
                val placedProgress = motion.progress()
                val height = constraints.constrainHeight(motion.visibleDetailsHeight(expanded, details.height))
                layout(details.width, height) {
                    motion.recordPlacement(placedProgress)
                    // Apply the offset with the header's placement. A graphics translation can
                    // use the new offset while the panel is still at the previous position.
                    details.placeRelative(0, motion.heightOffset(expanded).roundToInt())
                }
            }
            .graphicsLayer { alpha = motion.detailsOpacity() }
        val outgoing = if (motion != null && !expanded) {
            Modifier.clearAndSetSemantics { hideFromAccessibility() }
        } else Modifier
        // The row has one readable width in both disclosure states. Its expanded text wraps
        // to that width without contributing an unwrapped intrinsic size of its own.
        val panelSize = if (thinking) WorkMarkdownIntrinsicSize.fillMaxWidth()
        else Modifier.fillMaxWidth().widthIn(min = Chrome.ThinkingMinWidth * HbTheme.textScale)
        val panel = outgoing.then(fade).then(panelSize)
            .then(if (touch) Modifier else Modifier.padding(end = AuroraLayout.Space))
            .clip(shape).background(AuroraColors.WorkAccess)
            .border(AuroraLayout.Stroke, AuroraColors.WorkDivider, shape)
        val body: @Composable () -> Unit = {
            val resize = Modifier.animateConsoleGrowth(event, expanded, current, heightAnimations.takeUnless { touch })
            AuroraWorkDetailsBody(event, touch, resize.then(panel), reference, fileContent)
        }
        val revealedBody: @Composable () -> Unit = {
            if (reveal) {
                AuroraWorkReveal(
                    animateInitial = !wasExpanded,
                    streaming = event.status == StepStatus.Current,
                    content = body,
                )
            } else body()
        }
        if (expanded || keepExpandingDetails || motion?.drawDetails == true) {
            if (detailsExpansion == null) {
                revealedBody()
            } else {
                // Use the same measured height for the visible panel, its axis, and the reply below it.
                val visiblePanel = Modifier.clipToBounds().layout { measurable, constraints ->
                    val details = measurable.measure(constraints)
                    val shown = (details.height * detailsExpansion.value).roundToInt()
                    layout(details.width, constraints.constrainHeight(shown)) { details.placeRelative(0, 0) }
                }.graphicsLayer { alpha = detailsExpansion.value }
                Box(visiblePanel) { revealedBody() }
            }
        }
    }
}

private class ThinkingRowHeight {

    var visible = 0
    var content = 0
}

@Composable
private fun Modifier.animateConsoleGrowth(
    event: WorkEvent,
    expanded: Boolean,
    current: Boolean,
    heightAnimations: MutableSet<() -> Boolean>?,
): Modifier {
    if (heightAnimations == null || !event.isCommand || HbTheme.motion == HbMotionPreference.Reduced) return this
    val output = remember(event.id) { VisibleConsoleOutput() }
    val height = remember(event.id) { AuroraMeasuredHeight() }
    val running = expanded && current && event.status == StepStatus.Current
    // Key the episode by output so opening or closing alone uses its existing transition.
    val animate = remember(event.details) {
        running && output.running && event.details.length > output.text.length && event.details.startsWith(output.text)
    }
    SideEffect {
        output.text = event.details
        output.running = running
    }
    DisposableEffect(heightAnimations, height) {
        val resizing = { height.isResizing }
        heightAnimations.add(resizing)
        onDispose { heightAnimations.remove(resizing) }
    }
    return then(auroraMeasuredHeightMotion(
        height, HbMotions.Default.ordinaryTransitionMs, onResizeEnd = {}, streaming = !animate,
    ) { _, _ -> })
}

private class VisibleConsoleOutput {
    var text = ""
    var running = false
}

@Composable
private fun rememberThinkingHeaderTransition(
    thinking: Boolean, expanded: Boolean, disclosureAnimation: FiniteAnimationSpec<Float>,
): ThinkingHeaderTransition? {
    if (!thinking || HbTheme.motion == HbMotionPreference.Reduced) return null
    val target = if (expanded) 1f else 0f
    // Already settled rows need no animation coroutine or layers until the user toggles disclosure.
    val transition = remember { ThinkingHeaderTransition(target) }
    if (transition.isActive(expanded)) {
        val animation = remember { Animatable(transition.initialProgress) }
        SideEffect { transition.begin(animation) }
        LaunchedEffect(target) { animation.animateTo(target, disclosureAnimation) }
    }
    return transition
}

private class ThinkingHeaderTransition(val initialProgress: Float) {
    private var animation by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    private var heldProgress by mutableStateOf<Float?>(null)
    private var placedProgress = initialProgress
    val progress: () -> Float = { heldProgress ?: animation?.value ?: initialProgress }

    fun isActive(expanded: Boolean): Boolean = animation != null || expanded != (initialProgress == 1f)

    fun begin(animation: Animatable<Float, AnimationVector1D>) {
        this.animation = animation
    }

    fun recordPlacement(progress: Float) {
        placedProgress = progress
    }

    fun holdPlacedProgress(scope: CoroutineScope) {
        val active = animation ?: return
        val visible = placedProgress
        if (!active.isRunning && active.value == visible) return
        // An animation frame may already have updated its value before the list places that frame.
        heldProgress = visible
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                active.snapTo(visible)
            } finally {
                heldProgress = null
            }
        }
    }

    private var collapsedHeight by mutableIntStateOf(0)
    private var expandedHeight by mutableIntStateOf(0)
    val drawPreview by derivedStateOf { previewOpacity() > 0f }
    val drawDetails by derivedStateOf { progress() > 0f }

    fun isResizing(expanded: Boolean): Boolean = progress() != if (expanded) 1f else 0f

    // Overlap the fades so the thinking text remains visible during the handoff.
    fun previewOpacity(): Float = ((0.75f - progress()) / 0.75f).coerceIn(0f, 1f)

    fun detailsOpacity(): Float = ((progress() - 0.25f) / 0.75f).coerceIn(0f, 1f)

    fun recordHeight(expanded: Boolean, height: Int) {
        if (expanded) expandedHeight = height else collapsedHeight = height
    }

    fun heightOffset(expanded: Boolean): Float = headerHeightDifference * remaining(expanded)

    fun visibleDetailsHeight(expanded: Boolean, fullHeight: Int): Int {
        // Interpolate the total height even after the outgoing text has faded away.
        val offset = if (expanded) headerHeightDifference else 0
        return (offset + (fullHeight - headerHeightDifference) * progress()).roundToInt().coerceAtLeast(0)
    }

    private val headerHeightDifference: Int
        get() = if (collapsedHeight == 0 || expandedHeight == 0) 0 else collapsedHeight - expandedHeight

    private fun remaining(expanded: Boolean): Float = if (expanded) 1f - progress() else -progress()
}

@Composable
private fun AuroraWorkEventHeader(
    event: WorkEvent,
    expanded: Boolean,
    current: Boolean,
    touch: Boolean,
    transition: ThinkingHeaderTransition?,
    sharedCaption: Boolean,
    thinkingPreview: AnnotatedString?,
    inset: Dp,
    titleCenter: Float,
    ready: Boolean,
    onClick: () -> Unit,
    onLastLabelLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val keyboardNavigation = rememberUpdatedState(HbFocusIndication.keyboardNavigation)
    val showControls = remember(hovered) {
        derivedStateOf { hovered.value || focused && keyboardNavigation.value }
    }
    val thinking = event.kind == WorkEventKind.Thinking
    val compactTool = !touch && !thinking
    val hoverProgress = if (touch) rememberUpdatedState(1f) else rememberWorkHoverProgress(showControls, compactTool)
    val controls = if (touch) Modifier else workHoverControl(showControls.value, hoverProgress, compactTool)
    val tint = when {
        !touch -> AuroraColors.DesktopInk
        current -> AuroraColors.Ink
        else -> AuroraColors.Primary
    }
    val hoverColor = if (touch && hovered.value && !thinking) AuroraColors.WorkHover else Color.Transparent
    val labelTransition = transition.takeUnless { sharedCaption }
    AuroraControl(
        onClick,
        modifier.fillMaxWidth().then(thinkingHeaderClip(labelTransition, expanded))
            .onFocusChanged { focused = it.isFocused }.hoverable(interaction).semantics {
                val disclosure = if (expanded) "Развёрнуто" else "Свёрнуто"
                stateDescription = if (compactTool) disclosure else "${event.status.label} · $disclosure"
            },
        touch = touch, background = hoverColor, round = false,
        horizontalPadding = if (touch) AuroraLayout.Space else Dp.Hairline,
        minimumTarget = when {
            touch -> AuroraLayout.TouchTarget
            else -> AuroraLayout.WorkTitleLine
        },
        clipContent = labelTransition == null, enabled = ready,
    ) {
        val glyph = event.glyph()
        val icon = if (thinking) Modifier.alignBy { it.measuredHeight / 2 } else Modifier
        if (touch) {
            Box(icon.width(AuroraLayout.FileTile - AuroraLayout.Glyph), contentAlignment = Alignment.Center) {
                HbIcon(glyph, tint = tint, size = AuroraLayout.Glyph)
            }
        } else {
            HbIcon(glyph, icon.workIconOutline(glyph), tint = tint, size = AuroraLayout.Glyph)
        }
        if (compactTool) {
            AuroraToolLabels(
                event, expanded, controls, hoverProgress,
                Modifier.weight(1f).padding(start = AuroraLayout.Space, top = inset, bottom = inset),
            )
        } else {
            val text = Modifier.weight(1f).padding(horizontal = AuroraLayout.Space, vertical = inset)
            // The subtitle contributes its width even when its rendering moves into the details.
            val captionWidth = if (!touch && thinkingPreview != null) Modifier.thinkingPreviewWidth(thinkingPreview)
            else Modifier
            val showPreview = !sharedCaption && (!thinking || !expanded)
            val labels = if (thinking) text.alignBy { titleCenter.toInt() } else text
            AuroraWorkStackedLabels(
                event, touch, showPreview, labelTransition, thinkingPreview, cascadeReplacement = !expanded,
                modifier = labels.then(captionWidth).trackWorkTextLines(onLastLabelLine),
            )
            val chevron = if (touch) icon else icon.padding(end = AuroraLayout.Space).then(controls)
            AuroraWorkChevron(
                expanded, chevron,
                tint = if (touch) AuroraColors.Muted else AuroraColors.DesktopInk,
                expansion = transition?.progress,
            )
        }
    }
}

@Composable
private fun rememberWorkHoverProgress(visibility: State<Boolean>, phased: Boolean): State<Float> {
    val visible = visibility.value
    val target = if (visible) 1f else 0f
    if (HbTheme.motion == HbMotionPreference.Reduced) return rememberUpdatedState(target)
    val shown = remember { mutableFloatStateOf(target) }
    LaunchedEffect(visible, phased) {
        val start = shown.floatValue
        if (start == target) return@LaunchedEffect
        val duration = HbMotions.Default.smallStateChangeMs
        val spec = if (phased) {
            val remaining = (duration * 2 * abs(target - start)).roundToInt().coerceAtLeast(1)
            tween<Float>(remaining, easing = LinearEasing)
        } else tween(duration)
        Animatable(start).animateTo(target, spec) {
            // Frame callbacks can run before recomposition sees the new hover target.
            if (visibility.value == visible) shown.floatValue = value
        }
    }
    return shown
}

private fun workHoverControl(visible: Boolean, progress: State<Float>, phased: Boolean): Modifier =
    Modifier.graphicsLayer {
        alpha = if (phased) compactToolHoverPhase(progress.value, reveal = true) else progress.value
    }
        .then(if (visible) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() })

private fun thinkingHeaderClip(transition: ThinkingHeaderTransition?, expanded: Boolean): Modifier =
    if (transition == null) Modifier else Modifier.drawWithContent {
        val shownHeight = size.height + transition.heightOffset(expanded)
        clipRect(bottom = shownHeight) { this@drawWithContent.drawContent() }
    }

@Composable
private fun AuroraWorkStackedLabels(
    event: WorkEvent, touch: Boolean, showPreview: Boolean, transition: ThinkingHeaderTransition?,
    thinkingPreview: AnnotatedString?,
    cascadeReplacement: Boolean,
    modifier: Modifier = Modifier,
) {
    val title = event.visibleTitle.orEmpty().ifBlank {
        if (event.kind == WorkEventKind.Thinking) "Размышления" else ""
    }
    Column(modifier) {
        if (title.isNotBlank()) {
            AuroraWorkText(
                title, AuroraWorkRole.Action,
                color = if (touch) AuroraColors.WorkInk else AuroraColors.DesktopInk,
                maxLines = if (event.kind == WorkEventKind.Thinking) Int.MAX_VALUE else 1,
                cascadeReplacement = cascadeReplacement,
            )
        }
        if (showPreview || transition?.drawPreview == true) {
            val preview = Modifier.thinkingPreviewTransition(showPreview, transition)
            val color = if (touch) AuroraColors.WorkMuted else AuroraColors.DesktopWorkMuted
            if (thinkingPreview != null) {
                AuroraThinkingPreview(
                    event, thinkingPreview, color, cascadeReplacement, preview.then(WorkMarkdownIntrinsicSize),
                )
            } else {
                val text = event.commandPreview ?: event.preview.takeUnless { it == title }
                if (text != null) AuroraWorkText(
                    text, AuroraWorkRole.Summary, preview, color,
                    maxLines = if (event.command != null) 2 else Int.MAX_VALUE,
                    cascadeReplacement = cascadeReplacement,
                )
            }
        }
    }
}

private fun Modifier.thinkingPreviewTransition(showPreview: Boolean, transition: ThinkingHeaderTransition?): Modifier {
    if (transition == null) return this
    val semantics = if (showPreview) Modifier else Modifier.semantics { hideFromAccessibility() }
    // Draw the leaving preview at its old size without adding it to the timeline's target height.
    return layout { measurable, constraints ->
        val preview = measurable.measure(constraints)
        layout(preview.width, if (showPreview) preview.height else 0) { preview.placeRelative(0, 0) }
    }.graphicsLayer { alpha = transition.previewOpacity() }.then(semantics)
}

@Composable
private fun AuroraToolLabels(
    event: WorkEvent,
    expanded: Boolean,
    controls: Modifier,
    hoverProgress: State<Float>,
    modifier: Modifier = Modifier,
) {
    val title = event.commandPreview ?: event.title.orEmpty().ifBlank {
        event.summary.takeUnless { it == event.status.label }.orEmpty()
    }
    val status = event.status
    val separatorGap = AuroraLayout.DesktopWorkSeparatorGap * HbTheme.textScale
    val textMeasurer = rememberTextMeasurer(cacheSize = StepStatus.entries.size)
    val statusStyle = HbTypography.Metadata
    val statusWidth = with(LocalDensity.current) {
        StepStatus.entries.maxOf { textMeasurer.measure(it.label, statusStyle, maxLines = 1).size.width }.toDp()
    }
    val hasCounter = event.detailsFormat == DetailFormat.Diff && event.summary.isNotBlank()
    val showCounter = hasCounter && status == StepStatus.Done
    Layout(
        modifier = modifier,
        measurePolicy = remember(hoverProgress, showCounter) { ToolLabelsMeasurePolicy(hoverProgress, showCounter) },
        content = {
            AuroraWorkText(
                event.operationLabel(), AuroraWorkRole.Summary, Modifier.toolOperationColumn(separatorGap),
                color = AuroraColors.DesktopWorkMuted, maxLines = 1,
                cascadeReplacement = !expanded,
            )
            var titleClipped by remember(title) { mutableStateOf(false) }
            HbTooltip(title, enabled = titleClipped) {
                AuroraWorkText(
                    title, AuroraWorkRole.Action, Modifier.fillMaxWidth(), color = AuroraColors.DesktopInk,
                    maxLines = 1, onTextLayout = { titleClipped = it.hasVisualOverflow },
                    cascadeReplacement = !expanded,
                )
            }
            val counterSemantics = if (hasCounter && !showCounter) {
                Modifier.clearAndSetSemantics { hideFromAccessibility() }
            } else Modifier
            Box(counterSemantics) {
                if (hasCounter) {
                    AuroraWorkText(
                        event.summary, AuroraWorkRole.Metadata, color = AuroraColors.DesktopWorkMuted,
                        maxLines = 1, animateReveal = false,
                    )
                }
            }
            Row(controls, verticalAlignment = Alignment.CenterVertically) {
                AuroraWorkText(
                    status.label, AuroraWorkRole.Metadata,
                    Modifier.weight(1f, fill = false).padding(start = AuroraLayout.Space)
                        .width(statusWidth).wrapContentWidth(Alignment.End),
                    color = when (status) {
                        StepStatus.Done -> AuroraColors.Green
                        StepStatus.Failed -> AuroraColors.Error
                        else -> AuroraColors.DesktopWorkMuted
                    },
                    maxLines = 1, animateReveal = false,
                )
                AuroraWorkChevron(expanded, Modifier.padding(start = AuroraLayout.Space), tint = AuroraColors.DesktopInk)
            }
        },
    )
}

private class ToolLabelsMeasurePolicy(
    private val hoverProgress: State<Float>,
    private val showCounter: Boolean,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints) =
        with(constraints) {
            val (operation, title, counter, controls) = measurables
            val gap = AuroraLayout.Space.roundToPx()
            val minimumTitle = AuroraLayout.DesktopTarget.roundToPx()
            val width = if (hasBoundedWidth) maxWidth else constrainWidth(maxIntrinsicWidth(measurables, maxHeight))
            val rightEdge = (width - gap).coerceAtLeast(0)
            val trailingBudget = (rightEdge - gap - minimumTitle).coerceAtLeast(0)
            val trailing = controls.measure(Constraints(maxWidth = trailingBudget, maxHeight = maxHeight))
            val count = counter.measure(Constraints(maxWidth = trailingBudget - trailing.width, maxHeight = maxHeight))
            // The operation stays in the same column throughout the hover animation.
            val prefixWidth = (rightEdge - trailing.width - count.width - gap).coerceAtLeast(0)
            val prefix = operation.measure(Constraints(maxWidth = prefixWidth, maxHeight = maxHeight))
            val slotProgress = compactToolHoverPhase(hoverProgress.value, reveal = false)
            val reserved = (trailing.width * slotProgress).roundToInt()
            val countWidth = if (showCounter) count.width else 0
            val titleGap = if (countWidth > 0) gap else (gap * slotProgress).roundToInt()
            val labelWidth = (rightEdge - prefix.width - titleGap - countWidth - reserved).coerceAtLeast(0)
            val label = title.measure(Constraints(minWidth = labelWidth, maxWidth = labelWidth, maxHeight = maxHeight))
            val height = constrainHeight(maxOf(prefix.height, label.height, count.height, trailing.height))
            layout(width, height) {
                prefix.placeRelative(0, (height - prefix.height) / 2)
                label.placeRelative(prefix.width, (height - label.height) / 2)
                if (showCounter) count.placeRelative(rightEdge - reserved - count.width, (height - count.height) / 2)
                trailing.placeRelative(rightEdge - trailing.width, (height - trailing.height) / 2)
            }
        }

    // Natural width includes the metadata in every phase, independently of what is currently visible.
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.sumOf { it.maxIntrinsicWidth(height) } + AuroraLayout.Space.roundToPx() * 2

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.sumOf { it.minIntrinsicWidth(height) } + AuroraLayout.Space.roundToPx() * 2
}

private fun compactToolHoverPhase(progress: Float, reveal: Boolean): Float {
    // Make room before the right-hand glyphs become visible. Reversing progress fades them first.
    val phase = 2f * progress - if (reveal) 1f else 0f
    return FastOutSlowInEasing.transform(phase.coerceIn(0f, 1f))
}

private fun Modifier.toolOperationColumn(separatorGap: Dp): Modifier = layout { measurable, constraints ->
    val label = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val columnWidth = label.width + separatorGap.roundToPx()
    val titleMinimum = AuroraLayout.DesktopTarget.roundToPx()
    if (constraints.maxWidth >= columnWidth + titleMinimum) {
        layout(columnWidth, label.height) { label.placeRelative(0, 0) }
    } else layout(0, 0) {}
}

private fun Modifier.workIconOutline(glyph: HbIconGlyph): Modifier = layout { measurable, constraints ->
    // Visible outline bounds in the bundled vector viewports, including round stroke caps.
    val (from, to) = when (glyph) {
        HbIconGlyph.Search -> 2f / 24f to 22f / 24f
        HbIconGlyph.Document -> 3f / 24f to 21f / 24f
        HbIconGlyph.Thinking -> 1f / 24f to 23f / 24f
        HbIconGlyph.Terminal -> 1f / 16f to 15f / 16f
        else -> 0f to 1f
    }
    val icon = measurable.measure(constraints)
    val width = constraints.constrainWidth(AuroraLayout.DesktopWorkIconColumn.roundToPx())
    val outlineWidth = (to - from) * icon.width
    val scale = if (outlineWidth > width) width / outlineWidth else 1f
    layout(width, icon.height) {
        icon.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0.5f)
            scaleX = scale
            scaleY = scale
            translationX = -from * icon.width * scale
        }
    }
}

@Composable
private fun AuroraWorkDetailsBody(
    event: WorkEvent,
    touch: Boolean,
    modifier: Modifier,
    reference: AuroraReferenceSelection?,
    fileContent: @Composable () -> Unit,
) {
    val desktopTool = !touch && event.kind != WorkEventKind.Thinking
    val verticalInset = if (touch) AuroraLayout.ContentInset else AuroraLayout.Space
    val startInset = if (touch) AuroraLayout.WorkTextInset else AuroraLayout.Space
    val endInset = if (touch) AuroraLayout.ContentInset else AuroraLayout.Space
    val fullWidthMarkdown = event.detailsFormat == DetailFormat.Markdown && event.details.isNotBlank() &&
        !(event.isCommand && event.command != null)
    val textInsets = if (fullWidthMarkdown) PaddingValues(start = startInset, end = endInset) else null
    val headerInset = if (fullWidthMarkdown) Modifier.padding(start = startInset) else Modifier
    val label = event.detailLabel
    val selection = rememberSelectionState()
    val divider = if (touch) {
        Modifier.drawBehind {
            val stroke = AuroraLayout.Stroke.toPx()
            val y = stroke / 2
            drawLine(AuroraColors.WorkDivider, Offset(0f, y), Offset(size.width, y), stroke)
        }
    } else Modifier
    val source = reference?.copy(kind = if (event.kind == WorkEventKind.Thinking) Kind.Reasoning else Kind.ToolResult)
    AuroraReferenceRegion(source, event.details.ifBlank { event.command.orEmpty() }, selection, modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().then(divider).padding(
                start = if (fullWidthMarkdown) Dp.Hairline else startInset,
                top = if (desktopTool) AuroraLayout.SmallGap else verticalInset,
                bottom = verticalInset,
            ),
        ) {
            if (event.isCommand && event.command != null ||
                (event.detailsFormat == DetailFormat.Code || event.detailsFormat == DetailFormat.Diff) && event.details.isNotBlank()
            ) {
                AuroraWorkCode(event, touch, selection)
                fileContent()
                return@Column
            }
            if (desktopTool) {
                Box(
                    Modifier.fillMaxWidth().then(headerInset).padding(end = AuroraLayout.SmallGap)
                        .workOutputHeaderDivider().heightIn(min = AuroraLayout.DesktopWorkCopyTarget),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    AuroraWorkCopy(event.details, Modifier.align(Alignment.TopEnd))
                    if (label != null) {
                        SelectionContainer(
                            Modifier.padding(end = AuroraLayout.DesktopWorkCopyTarget + AuroraLayout.Space),
                        ) {
                            AuroraWorkText(label, AuroraWorkRole.Metadata, color = AuroraColors.DesktopWorkMuted)
                        }
                    }
                }
            }
            SelectionContainer(
                state = selection,
                modifier = Modifier.fillMaxWidth().padding(end = if (fullWidthMarkdown) Dp.Hairline else endInset),
            ) {
                Column {
                    val metadataInset = if (textInsets != null) Modifier.padding(textInsets) else Modifier
                    if (!desktopTool && label != null) {
                        val header = if (event.kind == WorkEventKind.Thinking) Modifier
                        else Modifier.fillMaxWidth().workOutputHeaderDivider()
                        AuroraWorkText(
                            label, AuroraWorkRole.Action,
                            metadataInset.then(header).padding(bottom = AuroraLayout.Space),
                            color = if (touch) AuroraColors.WorkMuted else AuroraColors.DesktopInk,
                        )
                    }
                    event.command?.let { command ->
                        AuroraReplyText(
                            command, metadataInset.then(WorkDetailWidth).padding(bottom = AuroraLayout.SmallGap),
                            HbTypography.Code.copy(color = if (touch) AuroraColors.WorkInk else AuroraColors.DesktopInk),
                        )
                    }
                    if (event.details.isNotBlank() || event.files.isEmpty()) {
                        AuroraWorkDetailContent(event, touch, selection, textInsets)
                    }
                }
            }
            if (fullWidthMarkdown) Column(headerInset) { fileContent() } else fileContent()
        }
    }
}

private fun Modifier.workOutputHeaderDivider() = drawWithContent {
    drawContent()
    val stroke = AuroraLayout.Stroke.roundToPx().coerceAtLeast(1).toFloat()
    drawRect(AuroraColors.WorkDivider, Offset(0f, size.height - stroke), Size(size.width, stroke))
}

@Composable
private fun AuroraWorkCode(event: WorkEvent, touch: Boolean, selection: SelectionState) {
    val diff = event.detailsFormat == DetailFormat.Diff
    val command = event.command.takeIf { event.isCommand }
    var wrap by rememberSaveable(event.id) { mutableStateOf(false) }
    val horizontal = rememberScrollState()
    val vertical = rememberLazyListState()
    val prepared by rememberLoadedState(event) {
        withContext(Dispatchers.Default) {
            val source = when {
                command != null -> event.commandCodeDetails()
                diff -> event.diffCodeDetails()
                else -> event.readCodeDetails()
            }
            source.heading to prepareAuroraCode(event.details, source.lines, previous = null)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = AuroraLayout.SmallGap).workOutputHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuroraWorkText(
            prepared?.first ?: if (command == null) "Фрагмент файла" else "Вывод команды", AuroraWorkRole.Metadata,
            Modifier.weight(1f), AuroraColors.DesktopWorkMuted,
        )
        SourceAction(
            AuroraSourceAction.Wrap, touch, { wrap = !wrap },
            modifier = Modifier.size(if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopWorkCopyTarget),
            selected = wrap,
        )
        val output = if (command == null) event.details else listOfNotNull(
            event.detailLabel?.let { "$it>" }, command, event.details.takeIf(String::isNotBlank),
        ).joinToString("\n")
        AuroraWorkCopy(output)
    }
    val code = prepared?.second
    if (code == null) {
        AuroraWorkText("Подготавливаем код…", AuroraWorkRole.Detail, WorkDetailWidth)
    } else {
        SelectionContainer(state = selection, modifier = WorkMarkdownIntrinsicSize.padding(end = AuroraLayout.Space)) {
            if (diff || command != null) {
                BoxWithConstraints {
                    AuroraCodeViewport(
                        code, wrap, touch, modal = false, horizontal, vertical, streaming = event.status == StepStatus.Current,
                        decoratedViewportWidth = maxWidth, separatorBeforeLine = command?.lineSequence()?.count(),
                    )
                }
            } else {
                AuroraCodeViewport(code, wrap, touch, modal = false, horizontal, vertical, streaming = false)
            }
        }
    }
}

@Composable
private fun AuroraWorkCopy(output: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val label = "Копировать вывод"
    val enabled = output.isNotBlank()
    var copies by remember(output) { mutableIntStateOf(0) }
    if (copies > 0) LaunchedEffect(copies) {
        delay(HbMotions.Default.copyFeedbackMs.toLong())
        copies = 0
    }
    HbTooltip(label, modifier, enabled = enabled) {
        AuroraControl(
            onClick = { if (runCatching { clipboard.setText(AnnotatedString(output)) }.isSuccess) copies++ },
            modifier = Modifier.size(AuroraLayout.DesktopWorkCopyTarget).semantics {
                if (copies > 0) {
                    stateDescription = "Скопировано"
                    liveRegion = LiveRegionMode.Polite
                }
            },
            label = label,
            enabled = enabled,
            round = false,
            minimumTarget = AuroraLayout.DesktopWorkCopyTarget,
            horizontalPadding = AuroraLayout.SmallGap,
            background = Color.Transparent,
            hoverBackground = AuroraColors.MessageActionHover,
        ) {
            HbIcon(
                if (copies > 0) HbIconGlyph.Check else HbIconGlyph.Copy,
                tint = if (enabled) AuroraColors.DesktopInk else AuroraColors.DesktopWorkMuted,
                size = AuroraLayout.Glyph,
            )
        }
    }
}

private val WorkEvent.shellName: String?
    get() = title?.takeIf { it.lowercase() in ShellToolTitles }

private val ShellToolTitles = setOf("bash", "powershell", "pwsh")

private val WorkEvent.isCommand: Boolean
    get() = operation == ToolOperation.EXECUTE || (operation == null || operation == ToolOperation.OTHER) && shellName != null

private val WorkEvent.commandPreview: String?
    get() = command?.lineSequence()?.firstOrNull { it.isNotBlank() }

private fun WorkEvent.operationLabel(): String {
    if (isCommand) return shellName?.takeIf { command != null }?.let { "$it ·" } ?: "Команда ·"
    return when (operation) {
        ToolOperation.READ -> "Чтение ·"
        ToolOperation.EDIT -> "Правка ·"
        ToolOperation.DELETE -> "Удаление ·"
        ToolOperation.MOVE -> "Перемещение ·"
        ToolOperation.SEARCH -> "Поиск ·"
        ToolOperation.EXECUTE -> "Команда ·"
        ToolOperation.THINK -> "Анализ ·"
        ToolOperation.FETCH -> "Загрузка ·"
        ToolOperation.SWITCH_MODE -> "Режим ·"
        ToolOperation.OTHER -> "Вызов ·"
        null -> when (kind) {
            WorkEventKind.File -> "Файл ·"
            WorkEventKind.Search -> "Поиск ·"
            WorkEventKind.Check -> "Вызов ·"
            WorkEventKind.Thinking -> "Размышления"
        }
    }
}

private fun WorkEvent.glyph() = if (isCommand) HbIconGlyph.Terminal else when (kind) {
    WorkEventKind.File -> HbIconGlyph.Document
    WorkEventKind.Search, WorkEventKind.Check -> HbIconGlyph.Search
    WorkEventKind.Thinking -> HbIconGlyph.Thinking
}
