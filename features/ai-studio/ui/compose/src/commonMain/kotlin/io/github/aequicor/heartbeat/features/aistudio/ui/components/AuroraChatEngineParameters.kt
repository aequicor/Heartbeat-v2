package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.Layout as ComposeLayout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbProgress
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction.EnginePicker
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Choice
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Failure
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Selection
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ChatEnginePickerState.Step
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraChatEngineParameters(
    picker: ChatEnginePickerState?,
    configuration: Selection?,
    touch: Boolean,
    onAction: (AiStudioAction) -> Unit,
    modifier: Modifier = Modifier,
    agentSettings: AgentSettings? = null,
    settingsBusy: Boolean = false,
    viewportWidth: Dp = Dp.Unspecified,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val current = picker?.confirmed ?: configuration
    val step = picker?.step
    if (picker?.loading == true && current == null && step == null) {
        Spacer(modifier.height(if (touch) Layout.TouchTarget else Layout.DesktopTarget))
        return
    }
    val applicableSettings = agentSettings?.takeIf { current == null || it.engineId == current.engine.id }
    val parameterSettings = remember(applicableSettings?.settings, current) {
        Step.entries.associateWith { parameter ->
            val placement = when (parameter) {
                Step.Engine -> null
                Step.Model -> AgentSettings.Placement.Model
                Step.Reasoning -> AgentSettings.Placement.Reasoning
            }
            applicableSettings?.settings?.firstOrNull { it.placement == placement }
        }.filter { (parameter, setting) ->
            setting?.owner != AgentSettings.Owner.Fixed &&
                (parameter == Step.Engine || applicableSettings == null || setting != null ||
                    current?.choice(parameter) != null)
        }
    }
    // The draft can offer a parameter that the confirmed engine does not expose in the header.
    val anchorStep = step?.let { parameterSettings.keys.lastOrNull { visible -> visible.ordinal <= it.ordinal } }
    var opener by remember { mutableStateOf<FocusRequester?>(null) }
    var panelLeft by remember { mutableIntStateOf(0) }
    var visiblePanel by remember { mutableStateOf(IntRect.Zero) }
    val stepBounds = remember { mutableStateMapOf<Step, IntRect>() }
    LaunchedEffect(step) {
        if (step == null) {
            opener?.requestFocus()
            opener = null
        }
    }
    val controls = if (touch) {
        Modifier.padding(horizontal = Layout.Space)
    } else {
        Modifier.clip(workspaceShapes.rounded(Layout.FloatingHeaderRadius)).horizontalScroll(rememberScrollState())
    }
    val edgeInset = if (touch) Dp.Hairline else Layout.Space
    Box(
        modifier.onGloballyPositioned {
            panelLeft = it.positionInWindow().x.roundToInt()
            visiblePanel = it.boundsInWindow().roundToIntRect()
        },
        propagateMinConstraints = true,
    ) {
        EngineControls(
            viewportWidth, touch,
            Modifier.auroraFloatingHeaderSurface(workspaceInk.FloatingHeaderSurface).then(controls),
        ) {
            for ((parameter, live) in parameterSettings) {
                key(parameter) {
                    val selected = current?.choice(parameter)
                    val value = selected?.let { choice ->
                        val option = live?.choices?.firstOrNull { it.id == choice.id }
                        val name = option?.name ?: choice.name
                        if (parameter == Step.Model) {
                            val provider = option?.groupName?.takeIf { it.isNotBlank() }
                                ?: option?.group?.takeIf { it.isNotBlank() } ?: choice.provider
                            provider?.let { "$it · $name" } ?: name
                        } else name
                    }
                    val label = value ?: parameter.label
                    val glyph = compactGlyph(touch, viewportWidth, parameter, value)
                    if (parameter != Step.Engine && !touch) {
                        Box(Modifier.size(Layout.Stroke, Layout.HeaderRuleHeight)
                            .background(workspaceInk.HeaderMetricTrack))
                    }
                    if (picker == null && configuration == null) {
                        if (value != null) AuroraHeaderText(value, Modifier.padding(Layout.Space))
                    } else {
                        val focus = remember { FocusRequester() }
                        val anchor = remember { BringIntoViewRequester() }
                        val active = anchorStep == parameter
                        var labelBounds by remember { mutableStateOf(IntRect.Zero) }
                        val clipped = visiblePanel.width > 0 && labelBounds.width > 0 &&
                            (labelBounds.left < visiblePanel.left || labelBounds.right > visiblePanel.right)
                        AuroraOverflowTooltip(
                            label,
                            Modifier.bringIntoViewRequester(anchor).onGloballyPositioned {
                                stepBounds[parameter] = it.boundsInWindow(clipBounds = false).roundToIntRect()
                            },
                            enabled = !touch && step == null,
                            clippedByViewport = clipped,
                        ) { onTextLayout ->
                            AuroraHeaderButton(
                                "${parameter.label}, $label", {
                                    opener = focus
                                    onAction(EnginePicker.Open(parameter))
                                }, Modifier.focusRequester(focus),
                                height = if (touch) Layout.TouchTarget else Layout.DesktopTarget,
                                enabled = !settingsBusy && live?.owner != AgentSettings.Owner.Unknown,
                                radius = if (touch) Layout.SmallRadius else Dp.Hairline,
                                contentPadding = PaddingValues(
                                    start = Layout.Space + if (parameter == Step.Engine) edgeInset else Dp.Hairline,
                                    end = Layout.Space + if (parameter == Step.Reasoning) edgeInset else Dp.Hairline,
                                ),
                            ) {
                                if (glyph == null) {
                                    val labelWidth = if (viewportWidth == Dp.Unspecified) Modifier
                                    else Modifier.weight(1f, fill = false)
                                    AuroraHeaderText(
                                        label,
                                        labelWidth.widthIn(max = Layout.ParameterMaxWidth)
                                            .onGloballyPositioned {
                                                labelBounds = it.boundsInWindow(clipBounds = false).roundToIntRect()
                                            },
                                        color = if (active) workspaceInk.Primary else workspaceInk.Ink,
                                        onTextLayout = onTextLayout,
                                    )
                                } else {
                                    HbIcon(glyph, tint = workspaceInk.Ink, size = Layout.Glyph)
                                }
                                if (glyph == null) Spacer(Modifier.width(Layout.ControlGap))
                                HbIcon(HbIconGlyph.ChevronDown, tint = workspaceInk.Muted, size = Layout.SmallGlyph)
                            }
                            if (active) LaunchedEffect(Unit) { anchor.bringIntoView() }
                        }
                    }
                }
            }
        }
        val activeBounds = anchorStep?.let(stepBounds::get)
        if (picker != null && step != null && activeBounds != null && visiblePanel.width > 0) {
            val density = LocalDensity.current
            val gap = with(density) { Layout.SmallGap.roundToPx() }
            val windowSize = LocalWindowInfo.current.containerSize
            val windowHeight = windowSize.height
            val minWidth = with(density) { visiblePanel.width.toDp().coerceAtMost(Layout.EngineMenuWidth) }
            val maxWidth = with(density) { (windowSize.width - gap * 2).coerceAtLeast(0).toDp() }
                .coerceAtMost(Layout.EngineMenuMaxWidth).coerceAtLeast(minWidth)
            val menuWidth = engineMenuWidth(picker, step, minWidth, maxWidth, density, rememberTextMeasurer())
            val maxHeight = if (windowHeight > 0) {
                val room = windowHeight - visiblePanel.bottom - gap
                with(density) { room.coerceAtLeast(0).toDp().coerceAtMost(Layout.EngineMenuMaxHeight) }
            } else Layout.EngineMenuMaxHeight
            val position = remember(panelLeft, visiblePanel, activeBounds, gap) {
                EngineMenuPosition(
                    panel = visiblePanel.translate(-panelLeft, 0),
                    step = activeBounds.translate(-panelLeft, 0),
                    gap = gap,
                )
            }
            if (maxHeight > Dp.Hairline) {
                key(step) { EngineMenu(picker, step, touch, menuWidth, maxHeight, position, onAction) }
            }
        }
    }
}

@Composable
private fun EngineControls(
    viewportWidth: Dp,
    touch: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    if (viewportWidth == Dp.Unspecified) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) { content() }
        return
    }

    ComposeLayout(content = content, modifier = modifier) { controls, constraints ->
        val preferred = controls.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val minimumSegment = if (touch) Layout.TouchTarget.roundToPx()
        else (Layout.DesktopTarget * 3 + Layout.Space).roundToPx()
        // Keep short controls intact. Only scroll once even the compact controls no longer fit.
        var available = maxOf(viewportWidth.roundToPx(), preferred.sumOf { minOf(it, minimumSegment) })
        val widths = IntArray(preferred.size)
        for ((order, index) in preferred.indices.sortedBy { preferred[it] }.withIndex()) {
            val width = minOf(preferred[index], available / (preferred.size - order))
            widths[index] = width
            available -= width
        }
        val children = controls.mapIndexed { index, control ->
            control.measure(constraints.copy(minWidth = 0, maxWidth = widths[index], minHeight = 0))
        }
        val width = constraints.constrainWidth(children.sumOf { it.width })
        val height = constraints.constrainHeight(children.maxOfOrNull { it.height } ?: 0)
        layout(width, height) {
            var x = 0
            children.forEach { child ->
                child.placeRelative(x, (height - child.height) / 2)
                x += child.width
            }
        }
    }
}

/** Preserve a direct target for each wizard step when a full label would leave the phone viewport.
 * The button retains its complete accessible label and the menu displays its selected value. */
private fun compactGlyph(touch: Boolean, width: Dp, parameter: Step, selected: String?): HbIconGlyph? {
    if (!touch || width == Dp.Unspecified) return null
    val compact = width < Layout.TouchTarget * 5
    return when {
        parameter == Step.Reasoning && (compact || selected == null) -> HbIconGlyph.Thinking
        compact && parameter == Step.Model -> HbIconGlyph.Settings
        else -> null
    }
}

private val Step.label: String get() = when (this) {
    Step.Engine -> "Движок"
    Step.Model -> "Модель"
    Step.Reasoning -> "Уровень рассуждения"
}

private fun Selection.choice(step: Step): Choice? = when (step) {
    Step.Engine -> engine
    Step.Model -> model
    Step.Reasoning -> level
}

private fun ChatEnginePickerState.menuSubtitle(step: Step): String? = when (step) {
    Step.Engine -> confirmed?.engine?.name?.let { "Сейчас · $it" }
    Step.Model -> engine?.name
    Step.Reasoning -> listOfNotNull(engine?.name, model?.label).joinToString(" · ")
}

@Composable
private fun engineMenuWidth(
    state: ChatEnginePickerState,
    step: Step,
    minWidth: Dp,
    maxWidth: Dp,
    density: Density,
    measurer: TextMeasurer,
): Dp {
    val names = when {
        state.failure != null ->
            if (state.failure == Failure.ApplyConfiguration) state.levels.orEmpty().map(Choice::name) else emptyList()
        step == Step.Engine -> state.engines.map(Choice::name)
        step == Step.Model -> state.models.orEmpty().flatMap { listOfNotNull(it.provider, it.name) }
        else -> state.levels.orEmpty().map(Choice::name)
    }
    val rowWidth = names.maxOfOrNull { measurer.measure(it, style = HbTypography.Label, maxLines = 1).size.width }
        ?.let { with(density) { it.toDp() } + (Layout.ContentInset + Layout.SmallGap) * 2 + Layout.SmallGlyph }
    val headerWidth = state.menuSubtitle(step)
        ?.let { measurer.measure(it, style = HbTypography.Caption, maxLines = 1).size.width }
        ?.let { with(density) { it.toDp() } + Layout.TouchTarget * 2 }
    return listOfNotNull(rowWidth, headerWidth).maxOrNull()?.coerceIn(minWidth, maxWidth) ?: minWidth
}

private class EngineMenuPosition(
    private val panel: IntRect,
    private val step: IntRect,
    private val gap: Int,
) : PopupPositionProvider {

    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        // Relative offsets use the same panel origin even if Popup adjusts it for window insets.
        val origin = anchorBounds.left
        val start = if (layoutDirection == LayoutDirection.Ltr) origin + step.left
        else origin + step.right - popupContentSize.width
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val minLeft = (origin + panel.left).coerceIn(0, maxX)
        val maxLeft = (origin + panel.right - popupContentSize.width).coerceIn(minLeft, maxX)
        val y = anchorBounds.bottom + gap
        return IntOffset(start.coerceIn(minLeft, maxLeft), y.coerceIn(0, maxY))
    }
}

@Composable
private fun EngineMenu(
    state: ChatEnginePickerState,
    step: Step,
    touch: Boolean,
    width: Dp,
    maxHeight: Dp,
    position: PopupPositionProvider,
    onAction: (EnginePicker) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    Popup(
        popupPositionProvider = position,
        onDismissRequest = { onAction(EnginePicker.Dismiss) },
        properties = PopupProperties(focusable = true, dismissOnBackPress = false),
    ) {
        EnginePickerBackHandler { onAction(EnginePicker.Back) }
        val focus = LocalFocusManager.current
        val input = LocalInputModeManager.current
        val back = remember { FocusRequester() }
        LaunchedEffect(step, state.loading, state.failure) { back.requestFocus() }
        val target = if (touch) Layout.TouchTarget else Layout.EngineMenuRow
        val fill =
            if (LocalAuroraFloatingBackdrop.current == null) workspaceInk.Pearl else workspaceInk.FloatingHeaderSurface
        Column(
            Modifier.width(width).heightIn(max = maxHeight)
                .auroraFloatingHeaderSurface(fill)
                .clip(workspaceShapes.rounded(Layout.FloatingHeaderRadius))
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) false
                    else when (it.key) {
                        Key.DirectionDown, Key.DirectionUp -> {
                            input.requestInputMode(InputMode.Keyboard)
                            val next = if (it.key == Key.DirectionDown) FocusDirection.Next else FocusDirection.Previous
                            focus.moveFocus(next)
                        }
                        Key.Escape -> { onAction(EnginePicker.Dismiss); true }
                        Key.Back -> { onAction(EnginePicker.Back); true }
                        else -> false
                    }
                },
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = Layout.EngineMenuHeader)) {
                // Keep a key target even in touch mode, including an empty list of engines.
                AuroraHeaderButton("Назад", { onAction(EnginePicker.Back) },
                    Modifier.align(Alignment.CenterStart).focusRequester(back)
                        .focusProperties { canFocus = true }, height = target) {
                    AuroraHeaderText("←", Modifier.padding(horizontal = Layout.Space))
                }
                Column(Modifier.align(Alignment.Center).padding(horizontal = Layout.TouchTarget), horizontalAlignment = Alignment.CenterHorizontally) {
                    AuroraHeaderText(step.label)
                    val subtitle = state.menuSubtitle(step)
                    if (!subtitle.isNullOrEmpty()) {
                        AuroraHeaderText(subtitle, style = HbTypography.Caption, maxLines = Int.MAX_VALUE)
                    }
                }
                AuroraHeaderText(
                    "${step.ordinal + 1} из 3",
                    Modifier.align(Alignment.CenterEnd).padding(end = Layout.EngineMenuStepInset),
                    style = HbTypography.Caption,
                )
            }
            EngineMenuDivider(Layout.ContentInset)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                val failure = state.failure
                when {
                    failure != null -> {
                        if (failure == Failure.ApplyConfiguration) {
                            MenuChoices(state.levels.orEmpty(), state.level, target) { onAction(EnginePicker.Reasoning(it)) }
                        }
                        val message = state.failureMessage ?: when (failure) {
                            Failure.ApplyConfiguration -> "Не удалось применить настройки"
                            Failure.LoadOptions -> when (step) {
                                Step.Engine -> "Не удалось загрузить движки"
                                Step.Model -> "Не удалось загрузить модели"
                                Step.Reasoning -> "Не удалось загрузить уровни рассуждения"
                            }
                        }
                        MenuHint(message, workspaceInk.Error)
                        MenuAction("Повторить", target) { onAction(EnginePicker.Retry) }
                    }
                    step == Step.Engine -> {
                        if (state.engines.isEmpty()) MenuHint("Нет настроенных движков")
                        MenuChoices(state.engines, state.engine ?: state.confirmed?.engine, target) { onAction(EnginePicker.Engine(it)) }
                    }
                    state.loading -> LoadingHint(step)
                    step == Step.Model -> {
                        if (state.models.isNullOrEmpty()) {
                            MenuHint("У этого движка нет доступных моделей")
                            MenuAction("Выбрать другой движок", target) { onAction(EnginePicker.Back) }
                        } else MenuChoices(state.models.orEmpty(), state.model, target) { onAction(EnginePicker.Model(it)) }
                    }
                    else -> {
                        val levels = state.levels
                        if (levels.isNullOrEmpty()) {
                            val hint = if (state.reasoningManaged) "Уровень рассуждения задан в движке"
                            else if (levels == null) "Модель не поддерживает выбор уровня рассуждения"
                            else "Нет доступных уровней рассуждения"
                            MenuHint(hint)
                            EngineMenuDivider(Layout.Space + Layout.SmallGap)
                            ApplyEngineConfiguration(touch, state.canApply) { onAction(EnginePicker.Apply) }
                        } else {
                            MenuChoices(levels, state.level, target) { onAction(EnginePicker.Reasoning(it)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuChoices(choices: List<Choice>, selected: Choice?, height: Dp, onSelect: (String) -> Unit) {
    val workspaceInk = Colors.current
    for ((index, choice) in choices.withIndex()) key(choice.id) {
        val provider = choice.provider
        if (provider != null && choices.getOrNull(index - 1)?.provider != provider) {
            AuroraHeaderText(
                provider,
                Modifier.padding(horizontal = Layout.ContentInset + Layout.SmallGap, vertical = Layout.SmallGap)
                    .semantics { heading() },
                color = workspaceInk.Muted, style = HbTypography.Caption, maxLines = Int.MAX_VALUE,
            )
        }
        val checked = selected?.id == choice.id
        AuroraHeaderButton(choice.label, { onSelect(choice.id) }, Modifier.fillMaxWidth(), height = height,
            radius = Dp.Hairline,
            fill = if (checked) workspaceInk.Current else Color.Transparent,
            hoverFill = if (checked) workspaceInk.Current else workspaceInk.NavigationHover,
            contentPadding = PaddingValues(horizontal = Layout.ContentInset + Layout.SmallGap)) {
            AuroraHeaderText(choice.name, Modifier.weight(1f), maxLines = Int.MAX_VALUE)
            if (checked) HbIcon(HbIconGlyph.Check, tint = workspaceInk.Green, size = Layout.SmallGlyph)
        }
    }
}

@Composable
private fun EngineMenuDivider(inset: Dp) {
    val workspaceInk = Colors.current
    Spacer(Modifier.fillMaxWidth().padding(horizontal = inset).height(Layout.Stroke).background(workspaceInk.Line))
}

@Composable
private fun ApplyEngineConfiguration(touch: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val workspaceInk = Colors.current
    Box(
        Modifier.fillMaxWidth().padding(horizontal = Layout.Space + Layout.SmallGap, vertical = Layout.ChromeInset),
        contentAlignment = Alignment.CenterEnd,
    ) {
        AuroraHeaderButton(
            "Применить", onClick,
            modifier = Modifier.width(Layout.EngineMenuActionWidth),
            height = if (touch) Layout.TouchTarget else Layout.DesktopTarget,
            contentPadding = PaddingValues(horizontal = Layout.ContentInset),
            enabled = enabled,
            fill = if (enabled) workspaceInk.DesktopPrimaryAction else workspaceInk.NavigationHover,
            hoverFill = workspaceInk.Primary,
        ) {
            AuroraHeaderText(
                "Применить",
                Modifier.weight(1f),
                color = if (enabled) workspaceInk.DesktopOnPrimaryAction else workspaceInk.Muted,
                style = HbTypography.Label.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
            )
        }
    }
}

@Composable
private fun MenuAction(label: String, height: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val workspaceInk = Colors.current
    AuroraHeaderButton(
        label, onClick, Modifier.fillMaxWidth().padding(horizontal = Layout.SmallGap), height = height, enabled = enabled,
        contentPadding = PaddingValues(horizontal = Layout.ContentInset)) {
        AuroraHeaderText(label, color = if (enabled) workspaceInk.Primary else workspaceInk.Muted)
    }
}

@Composable
private fun MenuHint(text: String, color: Color = Colors.current.Muted) {
    KitText(
        text,
        Modifier.padding(horizontal = Layout.ContentInset + Layout.SmallGap, vertical = Layout.ContentInset),
        style = HbTypography.Label.copy(color = color),
    )
}

@Composable
private fun LoadingHint(step: Step) {
    var delayed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(400); delayed = true }
    MenuHint(if (step == Step.Model) "Загружаем модели…" else "Обновляем настройки…")
    if (delayed) HbProgress(Modifier.padding(horizontal = Layout.ContentInset + Layout.SmallGap, vertical = Layout.Space))
}

@Composable
internal expect fun EnginePickerBackHandler(onBack: () -> Unit)
