package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step

private const val InactiveOpacity = 0.62f
private const val ProfileFraction = 0.54f
private const val EngineFraction = 0.39f
private const val EffortFraction = 0.25f
private const val RightAngle = -90f
private const val TitleLimit = 75
private const val IconViewport = 24f
private val IconStroke = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val Bulb = PathParser().parsePathString("M9 17c0-3-4-4-4-8a7 7 0 1 1 14 0c0 4-4 5-4 8z M10 21h4").toPath()
private val Criteria = PathParser().parsePathString("M4 6l2 2l3 -4 M11 7h9 M4 13l2 2l3 -4 M11 14h9").toPath()
private val Play = PathParser().parsePathString("M6 4v16l14-8z").toPath()
private val Check = PathParser().parsePathString("M5 12.5l4.5 4.5L19 6.5").toPath()

@Composable
internal fun SkillHeader(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    narrow: Boolean,
    onOpenFolder: () -> Unit,
    onMenu: () -> Unit,
    onRequests: () -> Unit,
    onLog: () -> Unit,
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
        val stacked = maxWidth <= Tokens.HeaderWrapAt * scale
        val compact = maxWidth <= Tokens.HeaderNarrowAt * scale
        val inset = if (compact) Tokens.HeaderRowGap else Tokens.HeaderInset
        val profileLimit = minOf(maxWidth * ProfileFraction, Tokens.HeaderProfileMaxWidth * scale)
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(Tokens.Outline))
        Column(
            Modifier.fillMaxWidth().padding(start = inset, end = inset, top = Tokens.HeaderRowGap),
            verticalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Layout.Glyph),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIdentity(state, input, onAction, narrow, compact, onOpenFolder, onMenu, Modifier.weight(1f))
                if (!stacked) {
                    HeaderProfile(
                        state, input, { onAction(SkillAction.OpenSettings) }, Modifier.widthIn(max = profileLimit),
                    )
                }
            }
            if (stacked) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
                ) {
                    Box(Modifier.weight(1f)) {
                        HeaderProfile(state, input, { onAction(SkillAction.OpenSettings) })
                    }
                    AgentControls(state, compact, onRequests, onAction)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val tabs = if (stacked) Modifier else Modifier.widthIn(max = Tokens.HeaderTabsWidth * scale)
                Box(Modifier.weight(1f)) { HeaderSteps(state, input, onAction, tabs) }
                if (!stacked) AgentControls(state, compact, onRequests, onAction)
            }
            val busy = state.busy
            if (busy != null && state.failure == null && state.step != Step.Criteria && state.step != Step.Queue) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    SkillText(busy, Modifier.weight(1f), bold = true, size = 13)
                    SkillButton("Журнал", onLog)
                    SkillButton("Остановить", { onAction(SkillAction.Stop) })
                }
            }
        }
    }
}

@Composable
private fun AgentControls(
    state: SkillState,
    compact: Boolean,
    onRequests: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
    ) {
        HbTooltip("Запросы агентов", enabled = compact) {
            RequestsTrigger(state.requests.size, compact, onRequests)
        }
        AssistantTrigger(state) { onAction(SkillAction.Assistant.Toggle) }
    }
}

@Composable
private fun HeaderIdentity(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    narrow: Boolean,
    compact: Boolean,
    onOpenFolder: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val project = state.projects.firstOrNull { it.id == input.project }
    FlowRow(
        modifier, maxItemsInEachRow = if (compact) 1 else 2,
        horizontalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
        ) {
            if (narrow) SkillIcon(HbIconGlyph.More, "Проекты", onMenu)
            HbTooltip(project?.name ?: "Выбрать проект") {
                ProjectSelector(state, input, onOpenFolder, onAction)
            }
            if (!compact) {
                HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(RightAngle), Tokens.HeaderInk, Tokens.HeaderIcon)
            }
        }
        // Keep the same field instance while crossing layout breakpoints, including an unfinished draft.
        val title = if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f, fill = false)
        ExperimentTitle(input, state.busy == null, onAction, title)
    }
}

@Composable
internal fun Modifier.headerButton(enabled: Boolean, profile: Boolean = false, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(if (profile) Tokens.HeaderProfileRadius else Tokens.ComposerRadius)
    val fill = when {
        hovered && enabled -> Tokens.ControlSurface
        profile -> Tokens.SidebarCanvas
        else -> Tokens.Canvas
    }
    val edge = when {
        focused -> Tokens.HeaderInk
        profile && hovered -> Tokens.FieldOutline
        profile -> Tokens.Outline
        else -> fill
    }
    return alpha(if (enabled) 1f else InactiveOpacity).clip(shape).background(fill)
        .border(if (focused) Layout.FrameStroke else Layout.Stroke, edge, shape)
        .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
private fun ExperimentTitle(
    input: Experiment,
    enabled: Boolean,
    onAction: (SkillAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember(input.id) { mutableStateOf(false) }
    var restore by remember(input.id) { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val style = HbTypography.Label.copy(
        color = Tokens.HeaderInk, fontSize = Tokens.HeaderTitleText, fontWeight = FontWeight.SemiBold,
        lineHeight = Tokens.BodyLineHeight, letterSpacing = Tokens.HeaderTitleTracking,
    )
    if (editing) {
        ExperimentNameInput(input.name, style, { name, refocus ->
            editing = false
            restore = refocus
            if (!name.isNullOrBlank() && name != input.name) {
                onAction(SkillAction.Edit(input.copy(name = name)))
            }
        }, modifier)
    } else {
        SideEffect {
            if (restore) {
                titleFocus.requestFocus()
                restore = false
            }
        }
        HbTooltip(input.name, modifier) {
            Row(
                Modifier.heightIn(min = Tokens.HeaderControlHeight).focusRequester(titleFocus)
                    .semantics { contentDescription = "Переименовать эксперимент: ${input.name}" }
                    .headerButton(enabled) { editing = true }.padding(horizontal = Tokens.ActionHorizontalInset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            ) {
                BasicText(input.name, Modifier.weight(1f, fill = false), style = style,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                HbIcon(HbIconGlyph.Pencil, tint = Tokens.HeaderDisabled, size = Layout.MenuGlyph)
            }
        }
    }
}

@Composable
private fun ExperimentNameInput(
    original: String,
    style: TextStyle,
    onFinish: (String?, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    var active by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(TextFieldValue(original, TextRange(0, original.length))) }
    val end = { save: Boolean, refocus: Boolean ->
        if (!ended) {
            ended = true
            onFinish(if (save) draft.text.trim() else null, refocus)
        }
    }
    SideEffect { focus.requestFocus() }
    BasicTextField(
        draft, { if (it.text.length <= TitleLimit || it.text.length <= draft.text.length) draft = it },
        modifier.width(Tokens.HeaderTitleLimit).border(Layout.Stroke, Tokens.FieldOutline, SkillUi.shape)
            .padding(Layout.Space).focusRequester(focus).semantics { contentDescription = "Название эксперимента" }
            .onFocusChanged { if (it.isFocused) active = true else if (active) end(true, false) }
            .onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                    Key.Enter, Key.NumPadEnter -> { end(true, true); true }
                    Key.Escape -> { end(false, true); true }
                    else -> false
                }
            },
        singleLine = true, textStyle = style,
    )
}

private val SkillState.headerStage: Stage
    get() = when {
        assistant.running -> Stage.Assistant
        preparation != null -> Stage.Preparation
        phase == SkillState.Phase.Evaluate -> Stage.Assessment
        runningStage == Stage.Assessment && busy != null -> Stage.Assessment
        else -> when (step) {
            Step.Inputs, Step.Hypotheses -> Stage.Generation
            Step.Criteria -> Stage.Criteria
            Step.Queue -> Stage.Execution
            Step.Comparison -> Stage.Assessment
        }
    }

@Composable
private fun HeaderProfile(
    state: SkillState,
    input: Experiment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stage = state.headerStage
    val role = stage.label
    val profile = stage.profile(input)
    val choices = state.choices[stage]?.takeIf { it.profile.engine == profile.engine }
    val engine = state.engines[profile.engine]?.removePrefix("ChatGPT / ") ?: "Выбрать движок"
    val model = choices?.models?.get(profile.model) ?: profile.model.modelLabel().ifBlank { "Авто" }
    val effort = choices?.efforts?.get(profile.effort) ?: profile.effort.ifBlank { "Авто" }.effortLabel()
    val label = "Параметры агентов · $role · $engine · $model · $effort"
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    HbTooltip(label, modifier) {
        BoxWithConstraints {
            val wrapAt = if (stage == Stage.Assistant) Tokens.HeaderProfileWrapAt + Tokens.HeaderEffortCompact
            else Tokens.HeaderProfileWrapAt
            val compact = maxWidth <= wrapAt * scale
            val button = Modifier.semantics { contentDescription = label }
                .headerButton(!state.savingProfiles && !state.assistant.running, profile = true, onClick = onClick)
                .heightIn(min = Tokens.HeaderProfileHeight)
                .padding(start = Layout.ControlGap, end = Layout.ContentInset,
                    top = Layout.SmallGap, bottom = Layout.SmallGap)
            val settings: @Composable () -> Unit = {
                HbIcon(HbIconGlyph.SettingsWorkspace, Modifier.padding(start = Tokens.CompactGap),
                    Tokens.FieldMuted, Tokens.HeaderIcon)
            }
            if (compact) {
                Column(button.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoleBadge(stage, role, Modifier.weight(1f, fill = false))
                        settings()
                    }
                    ProfileValues(engine, model, effort, compact = true)
                }
            } else {
                Row(button, verticalAlignment = Alignment.CenterVertically) {
                    RoleBadge(stage, role)
                    ProfileValues(engine, model, effort, compact = false, modifier = Modifier.weight(1f, fill = false))
                    settings()
                }
            }
        }
    }
}

@Composable
private fun RoleBadge(stage: Stage, role: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Tokens.ControlRadius)
    Row(
        modifier.heightIn(min = Tokens.HeaderStageHeight).background(Tokens.Canvas, shape)
            .border(Layout.Stroke, Tokens.Outline, shape)
            .padding(start = Layout.Space, end = Layout.ChromeInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentStageIcon(stage)
        BasicText(role, style = HbTypography.Label.copy(
            color = Tokens.HeaderInk, fontSize = Tokens.HeaderTitleSize, fontWeight = FontWeight.SemiBold,
        ))
    }
}

@Composable
private fun ProfileValues(
    engine: String,
    model: String,
    effort: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val gap = if (compact) Layout.ControlGap else Layout.ChromeInset
    BoxWithConstraints(modifier) {
        val engineWidth = minOf(maxWidth * EngineFraction, Tokens.HeaderEngineWidth)
        val effortWidth = minOf(maxWidth * EffortFraction, Tokens.HeaderEffortWidth)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileLabel(engine, Modifier.widthIn(max = engineWidth).padding(horizontal = gap))
            Spacer(Modifier.width(Layout.Stroke).height(Layout.Glyph).background(Tokens.HeaderEdge))
            ProfileLabel(model, Modifier.weight(1f, fill = false).padding(horizontal = gap))
            Spacer(Modifier.width(Layout.Stroke).height(Layout.Glyph).background(Tokens.HeaderEdge))
            ProfileLabel(effort, Modifier.widthIn(max = effortWidth).padding(horizontal = gap))
        }
    }
}

@Composable
private fun ProfileLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = HbTypography.Label.copy(
            color = Tokens.HeaderInk, fontSize = Tokens.HeaderTitleSize, fontWeight = FontWeight.Medium,
        ))
}

@Composable
internal fun AgentStageIcon(stage: Stage) {
    when (stage) {
        Stage.Assistant -> WorkingRobot(active = false, ink = Tokens.Ink)
        Stage.Generation -> StageGlyph(Bulb, Tokens.HeaderGeneration)
        Stage.Criteria, Stage.Preparation -> StageGlyph(Criteria, Tokens.HeaderCriteria)
        Stage.Execution -> StageGlyph(Play, Tokens.HeaderExecution)
        Stage.Assessment -> StageGlyph(Check, Tokens.HeaderAssessment)
    }
}

@Composable
private fun StageGlyph(path: Path, tint: Color) {
    Canvas(Modifier.size(Tokens.HeaderIcon)) {
        scale(size.width / IconViewport, pivot = Offset.Zero) {
            drawPath(path, tint, style = IconStroke)
        }
    }
}
