package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.LocalAwtWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import io.github.aequicor.heartbeat.designsystem.components.HbAppName
import io.github.aequicor.heartbeat.designsystem.components.HbTabs
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlay
import java.awt.Cursor
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.delay
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private val WidthHandleWidth = Layout.ChromeInset
private const val LayoutSaveDelayMillis = 200L

@Stable
internal class AgentWorkLayoutState(initial: SkillState.AgentWorkLayout) {

    var expandedWidthDp by mutableFloatStateOf(initial.expandedWidthDp)
        private set
    var chatFraction by mutableFloatStateOf(initial.chatFraction)
        private set
    private var lastSaved = initial
    private var requested: SkillState.AgentWorkLayout? = null

    fun adopt(saved: SkillState.AgentWorkLayout) {
        if (saved == lastSaved) return
        lastSaved = saved
        if (saved == requested) return
        expandedWidthDp = saved.expandedWidthDp
        chatFraction = saved.chatFraction
    }

    fun resizeWidth(value: Float) {
        expandedWidthDp = value
    }

    fun resizeChat(value: Float) {
        chatFraction = value
    }

    fun commit(onSave: (SkillState.AgentWorkLayout) -> Unit) {
        val target = SkillState.AgentWorkLayout(expandedWidthDp, chatFraction)
        if (target == lastSaved || target == requested) return
        requested = target
        onSave(target)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AgentWorkWindow(
    title: String,
    layout: SkillState.AgentWorkLayout,
    onSaveLayout: (SkillState.AgentWorkLayout) -> Unit,
    onClose: () -> Unit,
    headerTabs: List<WorkStage>,
    initialStage: WorkStage,
    fullscreen: Boolean = false,
    content: @Composable (Boolean, AgentWorkLayoutState, WorkStage?) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(fullscreen) }
    var modalStageOrdinal by rememberSaveable { mutableIntStateOf(initialStage.ordinal) }
    var fullscreenStageOrdinal by rememberSaveable { mutableIntStateOf(initialStage.ordinal) }
    val modalStage = stageAt(headerTabs, modalStageOrdinal)
    val fullscreenStage = stageAt(headerTabs, fullscreenStageOrdinal)
    val host = LocalAwtWindow.current
    val controller = remember { AgentWorkLayoutState(layout) }
    val saveLayout = rememberUpdatedState(onSaveLayout)
    SideEffect(layout) { controller.adopt(layout) }
    LaunchedEffect(controller.expandedWidthDp, controller.chatFraction) {
        delay(LayoutSaveDelayMillis)
        controller.commit(saveLayout.value)
    }
    DisposableEffect(controller) {
        onDispose { controller.commit(saveLayout.value) }
    }
    val expand = {
        fullscreenStageOrdinal = modalStageOrdinal
        expanded = true
    }
    if (!fullscreen) AgentWorkModalLayer(
        title, expand, onClose, controller, headerTabs, modalStage,
        { stage -> modalStageOrdinal = headerTabs.indexOf(stage) }, content,
    )
    if (expanded) {
        val dismiss = { if (fullscreen) onClose() else expanded = false }
        val selectFullscreen = { stage: WorkStage -> fullscreenStageOrdinal = headerTabs.indexOf(stage) }
        if (host != null && !fullscreen) {
            AgentWorkFullscreenDialog(
                title, controller, dismiss, onClose, headerTabs, fullscreenStage, selectFullscreen, content,
            )
        } else {
            ComposeWindowOverlay {
                AgentWorkFullscreenView(
                    title, controller, dismiss, onClose, headerTabs, fullscreenStage, selectFullscreen, content,
                )
            }
        }
    }
}

private fun stageAt(tabs: List<WorkStage>, ordinal: Int): WorkStage? =
    if (tabs.isEmpty()) null else tabs[ordinal.coerceIn(0, tabs.lastIndex)]

@Composable
private fun AgentWorkModalLayer(
    title: String,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    controller: AgentWorkLayoutState,
    headerTabs: List<WorkStage>,
    selectedStage: WorkStage?,
    onStageSelect: (WorkStage) -> Unit,
    content: @Composable (Boolean, AgentWorkLayoutState, WorkStage?) -> Unit,
) {
    val authoringInk = Tokens.current
    val focus = remember { FocusRequester() }
    ComposeWindowOverlay {
        Column(
            Modifier.fillMaxSize().background(authoringInk.Canvas).blockPointerPassThrough()
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        onClose()
                        true
                    } else false
                }
                .focusRequester(focus).focusable(),
        ) {
            AgentWorkTitleBar()
            AgentWorkHeader(title, false, onExpand, onClose, headerTabs, selectedStage, onStageSelect)
            SkillComparisonDivider()
            Box(Modifier.weight(1f).fillMaxWidth()) { content(false, controller, selectedStage) }
        }
        SideEffect(Unit) { focus.requestFocus() }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AgentWorkFullscreenDialog(
    title: String,
    controller: AgentWorkLayoutState,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    headerTabs: List<WorkStage>,
    selectedStage: WorkStage?,
    onStageSelect: (WorkStage) -> Unit,
    content: @Composable (Boolean, AgentWorkLayoutState, WorkStage?) -> Unit,
) {
    val density = LocalDensity.current
    val screen = remember {
        GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
    }
    val state = rememberDialogState(
        position = with(density) { WindowPosition(screen.x.toDp(), screen.y.toDp()) },
        size = with(density) { DpSize(screen.width.toDp(), screen.height.toDp()) },
    )
    DialogWindow(
        onCloseRequest = onDismiss,
        state = state,
        title = title,
        undecorated = true,
        transparent = true,
        resizable = false,
        onPreviewKeyEvent = { event ->
            if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                onDismiss()
                true
            } else false
        },
    ) {
        AgentWorkFullscreenView(
            title, controller, onDismiss, onClose, headerTabs, selectedStage, onStageSelect, content,
        )
    }
}

@Composable
private fun AgentWorkFullscreenView(
    title: String,
    controller: AgentWorkLayoutState,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    headerTabs: List<WorkStage>,
    selectedStage: WorkStage?,
    onStageSelect: (WorkStage) -> Unit,
    content: @Composable (Boolean, AgentWorkLayoutState, WorkStage?) -> Unit,
) {
    val authoringInk = Tokens.current
    val focus = remember { FocusRequester() }
    val dismiss = rememberUpdatedState(onDismiss)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(authoringInk.AgentDialogScrim).blockPointerPassThrough()
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                    dismiss.value()
                    true
                } else false
            }
            .focusRequester(focus).focusable(),
    ) {
        val availableWidth = maxWidth.value
        val minWidth = minOf(Tokens.AgentWorkExpandedMinWidth.value, availableWidth)
        val range = minWidth..availableWidth
        val panelWidth = controller.expandedWidthDp.coerceIn(range)
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss.value() } },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.padding(vertical = Tokens.AgentWorkExpandedInset)
                    .width(panelWidth.dp).fillMaxHeight()
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                AgentWorkExpandedPanel(
                    title, controller, onDismiss, onClose, headerTabs, selectedStage, onStageSelect, content,
                )
                AgentWorkWidthHandle(
                    label = "Левая граница окна «Работа агента»",
                    width = panelWidth,
                    range = range,
                    direction = -1f,
                    onWidth = { controller.resizeWidth(it.coerceIn(range)) },
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(WidthHandleWidth),
                )
                AgentWorkWidthHandle(
                    label = "Правая граница окна «Работа агента»",
                    width = panelWidth,
                    range = range,
                    direction = 1f,
                    onWidth = { controller.resizeWidth(it.coerceIn(range)) },
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(WidthHandleWidth),
                )
            }
        }
        SideEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
private fun AgentWorkWidthHandle(
    label: String,
    width: Float,
    range: ClosedFloatingPointRange<Float>,
    direction: Float,
    onWidth: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }
    val currentWidth by rememberUpdatedState(width)
    val currentRange by rememberUpdatedState(range)
    val resize by rememberUpdatedState(onWidth)
    Box(
        modifier.pointerHoverIcon(cursor)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(width.coerceIn(range), range)
                setProgress { next ->
                    resize(next.coerceIn(range))
                    true
                }
            }
            .pointerInput(Unit) {
                var target = currentWidth
                detectDragGestures(
                    onDragStart = { target = currentWidth },
                ) { change, drag ->
                    change.consume()
                    val delta = drag.x.toDp().value * direction * 2f
                    val bounds = currentRange
                    target = (target + delta).coerceIn(bounds.start, bounds.endInclusive)
                    resize(target)
                }
            },
    )
}

@Composable
private fun AgentWorkExpandedPanel(
    title: String,
    controller: AgentWorkLayoutState,
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    headerTabs: List<WorkStage>,
    selectedStage: WorkStage?,
    onStageSelect: (WorkStage) -> Unit,
    content: @Composable (Boolean, AgentWorkLayoutState, WorkStage?) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val shape = workspaceShapes.rounded(Tokens.DialogRadius)
    Column(
        Modifier.fillMaxSize().clip(shape).background(authoringInk.Canvas).border(Layout.Stroke,
            authoringInk.Outline, shape),
    ) {
        AgentWorkHeader(title, true, onCollapse, onClose, headerTabs, selectedStage, onStageSelect)
        SkillComparisonDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) { content(true, controller, selectedStage) }
    }
}

@Composable
private fun AgentWorkTitleBar() {
    val workspaceInk = Colors.current
    val caption = HbWindowCaption.current
    if (caption.height <= Dp.Hairline) return
    Box(
        Modifier.fillMaxWidth().height(caption.height).background(workspaceInk.ViewerToolbar),
        contentAlignment = Alignment.Center,
    ) {
        AuroraText(HbAppName, style = HbTypography.Metadata.copy(color = workspaceInk.DesktopWorkMuted))
    }
}

@Composable
private fun AgentWorkHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    headerTabs: List<WorkStage>,
    selectedStage: WorkStage?,
    onStageSelect: (WorkStage) -> Unit,
) {
    val authoringInk = Tokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.FloatingActionHeight)
            .padding(horizontal = Layout.ContentInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText(title, Modifier.weight(1f, fill = false), bold = true)
            if (headerTabs.isNotEmpty() && selectedStage != null) {
                HbTabs(
                    tabs = headerTabs,
                    selected = selectedStage,
                    onSelect = onStageSelect,
                    tabLabel = { it.label },
                    selectedContentColor = authoringInk.Ink,
                    unselectedContentColor = authoringInk.QueueStatusInk,
                    indicatorColor = authoringInk.MatrixMarker,
                )
            }
        }
        AgentWorkExpandButton(expanded, onToggle)
        SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
    }
}

private fun Modifier.blockPointerPassThrough(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent()
        }
    }
}
