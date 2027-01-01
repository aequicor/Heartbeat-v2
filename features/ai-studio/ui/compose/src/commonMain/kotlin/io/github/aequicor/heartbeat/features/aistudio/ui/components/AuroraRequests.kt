@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Request
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.motion.ControlMotion
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraRequestPanel(
    request: Request,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    inlineStop: Boolean = true,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val questions = request as? Request.Questions
    val listening = questions?.timed == true && !questions.frozen
    val currentAction by rememberUpdatedState(onAction)
    val interaction = remember(request.id, listening) {
        var sent = false
        {
            if (listening && !sent) {
                sent = true
                currentAction(AiStudioAction.InteractWithRequest(request.id))
            }
        }
    }
    val stop = { currentAction(AiStudioAction.CancelTurn) }
    val shape = workspaceShapes.rounded(AuroraLayout.ContentInset)
    Column(
        modifier.fillMaxWidth().clip(shape).background(workspaceInk.Request)
            .border(AuroraLayout.Stroke, workspaceInk.RequestTrack, shape)
            .auroraRequestInteraction(request.id, interaction, stop),
    ) {
        AuroraRequestTimer(questions)
        when (request) {
            is Request.Permission -> AuroraPermission(request, touch, onAction, inlineStop)
            is Request.Questions -> AuroraQuestions(request, touch, onAction)
        }
    }
}

private fun Modifier.auroraRequestInteraction(
    id: String,
    interact: () -> Unit,
    stop: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    interact()
    if (event.key == Key.Escape) {
        stop()
        true
    } else false
}.onFocusChanged { if (it.hasFocus) interact() }.focusGroup()
    .pointerInput(id, interact) {
        awaitPointerEventScope {
            while (true) {
                when (awaitPointerEvent(PointerEventPass.Initial).type) {
                    PointerEventType.Enter, PointerEventType.Press, PointerEventType.Scroll -> interact()
                    else -> Unit
                }
            }
        }
    }

@Composable
private fun AuroraRequestTimer(questions: Request.Questions?) {
    val workspaceInk = AuroraColors.current
    val remaining = questions?.remaining ?: 1f
    // Interpolate between 250 ms ticks so the bar glides instead of ratcheting 4x/second.
    val gliding by ControlMotion.timer(remaining)
    val fraction = if (HbTheme.motion == HbMotionPreference.Reduced) remaining else gliding
    val name = when {
        questions?.timed != true -> "Без ограничения времени"
        questions.frozen -> "Таймер остановлен"
        else -> "Оставшееся время"
    }
    Box(
        Modifier.fillMaxWidth().height(AuroraLayout.TimerThickness).background(workspaceInk.RequestTrack)
            .semantics {
                contentDescription = name
                if (questions?.timed == true) progressBarRangeInfo = ProgressBarRangeInfo(remaining, 0f..1f)
            },
    ) {
        Box(Modifier.fillMaxWidth(fraction).height(AuroraLayout.TimerThickness).background(workspaceInk.Amber))
    }
}

@Composable
private fun AuroraPermission(
    request: Request.Permission,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    inlineStop: Boolean,
) {
    val scroll = rememberScrollState()
    var titleHeight by remember(request.id) { mutableIntStateOf(0) }
    val pinned = rememberRequestPinned(scroll, 0, titleHeight, request.id)
    Column(
        Modifier.fillMaxWidth().padding(AuroraLayout.RequestPadding),
        verticalArrangement = Arrangement.spacedBy(AuroraLayout.ContentInset),
    ) {
        if (pinned) AuroraRequestTitle(request.action, Modifier.fillMaxWidth(), maxLines = 1)
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(AuroraLayout.ContentInset),
        ) {
            Row(
                Modifier.onSizeChanged { titleHeight = it.height }.hideScrolledRequestBody(pinned),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuroraRequestTitle(request.action, Modifier.weight(1f))
                if (inlineStop) AuroraRequestStop({ onAction(AiStudioAction.CancelTurn) }, touch)
            }
            AuroraPermissionDetails(request)
        }
        AuroraPermissionActions(request, touch, onAction)
    }
}

@Composable
private fun AuroraPermissionDetails(request: Request.Permission) {
    val workspaceInk = AuroraColors.current
    Column {
        listOf(request.target, request.arguments, request.scope)
            .filter(String::isNotBlank)
            .forEach { detail ->
                Box(Modifier.heightIn(min = AuroraLayout.RequestDetailLine), contentAlignment = Alignment.CenterStart) {
                    AuroraText(detail, color = workspaceInk.RequestSecondary)
                }
            }
    }
}

@Composable
private fun AuroraQuestions(
    panel: Request.Questions,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    val workspaceInk = AuroraColors.current
    val gap = if (touch) AuroraLayout.ContentInset else AuroraLayout.Space
    val scroll = rememberScrollState()
    var aboveTitleHeight by remember(panel.id) { mutableIntStateOf(0) }
    var titleHeight by remember(panel.id) { mutableIntStateOf(0) }
    var collapsed by rememberSaveable(panel.id) { mutableStateOf(false) }
    val pinned = rememberRequestPinned(scroll, aboveTitleHeight, titleHeight, panel.id)
    LaunchedEffect(panel.id, panel.index) { scroll.scrollTo(0) }
    LaunchedEffect(collapsed) { if (collapsed) scroll.scrollTo(0) }
    Column(
        Modifier.fillMaxWidth().padding(if (touch) AuroraLayout.RequestPadding else AuroraLayout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (collapsed) {
            AuroraQuestionHeader(
                panel, touch, onAction, collapsed = true, onToggle = { collapsed = false }, maxLines = 1,
            )
        } else {
            if (pinned) {
                AuroraQuestionHeader(
                    panel, touch, onAction, collapsed = false, onToggle = { collapsed = true }, maxLines = 1,
                )
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                panel.message?.let { message ->
                    AuroraRequestMarkdown(
                        message, touch, Modifier.onSizeChanged { aboveTitleHeight = it.height },
                        color = workspaceInk.RequestSecondary,
                    )
                }
                AuroraQuestionHeader(
                    panel, touch, onAction, collapsed = false, onToggle = { collapsed = true },
                    modifier = Modifier.onSizeChanged { titleHeight = it.height }.hideScrolledRequestBody(pinned),
                )
                panel.question.description?.let { description ->
                    AuroraRequestMarkdown(description, touch, color = workspaceInk.RequestSecondary)
                }
                panel.error?.let { error ->
                    AuroraRequestLabel(
                        error, color = workspaceInk.RequestError,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (panel.question.options.isNotEmpty()) AuroraQuestionOptions(panel, touch, onAction)
                AuroraQuestionActions(panel, touch, onAction)
            }
        }
    }
}

private val Request.Questions.hasPager: Boolean get() = questions.size > 1 || !question.required

@Composable
private fun AuroraQuestionHeader(
    panel: Request.Questions,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val workspaceInk = AuroraColors.current
    val chevron by ControlMotion.chevron(if (collapsed) 180f else 0f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val paged = !collapsed && panel.hasPager
        val inlinePager = paged && maxWidth >= AuroraLayout.RequestHorizontalHeader && HbTheme.textScale <= 1.35f
        Column(verticalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap)) {
            Row(verticalAlignment = Alignment.Top) {
                AuroraRequestTitle(
                    panel.question.title, Modifier.weight(1f), required = panel.question.required,
                    compact = !touch, maxLines = maxLines,
                )
                if (inlinePager) AuroraQuestionPager(panel, touch, onAction)
                Box(Modifier.heightIn(min = AuroraLayout.WorkTitleLine), contentAlignment = Alignment.Center) {
                    AuroraControl(
                        onToggle,
                        label = if (collapsed) "Развернуть опросник" else "Свернуть опросник",
                        touch = touch,
                        background = Color.Transparent,
                        focus = workspaceInk.Amber,
                    ) {
                        HbIcon(
                            HbIconGlyph.ChevronDown, Modifier.rotate(chevron),
                            tint = workspaceInk.RequestSecondary, size = AuroraLayout.Glyph,
                        )
                    }
                }
            }
            if (paged && !inlinePager) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    AuroraRequestNavigation(panel, touch, onAction)
                }
            }
        }
    }
}

@Composable
private fun AuroraQuestionPager(
    panel: Request.Questions,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
) {
    Box(Modifier.heightIn(min = AuroraLayout.WorkTitleLine), contentAlignment = Alignment.Center) {
        AuroraRequestNavigation(panel, touch, onAction)
    }
}

@Composable
private fun AuroraRequestTitle(
    title: String, modifier: Modifier = Modifier, required: Boolean = false, compact: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
) {
    val workspaceInk = AuroraColors.current
    Row(
        modifier.heightIn(min = AuroraLayout.WorkTitleLine).semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
            if (required) stateDescription = "Обязательный вопрос"
        },
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.ControlGap),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.height(AuroraLayout.WorkTitleLine), contentAlignment = Alignment.Center) {
            HbIcon(
                HbIconGlyph.Message, tint = workspaceInk.Amber,
                size = if (compact) AuroraLayout.Glyph else AuroraLayout.RequestGlyph,
            )
        }
        val style = HbTypography.PaneTitle
        KitText(
            title, style = style.copy(color = workspaceInk.RequestText),
            maxLines = maxLines, overflow = if (maxLines == 1) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}

@Composable
internal fun AuroraRequestStop(
    onStop: () -> Unit,
    touch: Boolean,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
) {
    val workspaceInk = AuroraColors.current
    AuroraControl(
        onStop,
        modifier,
        label = "Остановить работу",
        touch = touch,
        background = if (floating) workspaceInk.Request else Color.Transparent,
        focus = workspaceInk.Amber,
    ) {
        HbIcon(HbIconGlyph.Close, tint = workspaceInk.RequestSecondary, size = AuroraLayout.Glyph)
    }
}
