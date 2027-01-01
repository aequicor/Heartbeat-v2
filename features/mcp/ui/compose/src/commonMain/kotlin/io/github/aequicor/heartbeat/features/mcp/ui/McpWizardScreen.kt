package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionCheck
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.component.McpWizardComponent
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction as Action
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState.Step
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.ConnectionForm as Form
import ru.aequicor.uikit.workspace.ConnectionLayout
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout

@Composable
internal fun McpWizardScreen(component: McpWizardComponent) {
    val state by component.state.collectAsState()
    val scope = rememberCoroutineScope()
    McpWizardContent(state) { action -> scope.launch { component.dispatch(action) } }
}

@Composable
private fun McpWizardContent(state: McpWizardState, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface.canvas)) {
        val compact = maxWidth < WorkspaceLayout.TwoPaneBreakpoint
        Row(Modifier.fillMaxSize()) {
            if (!compact || state.editor == null) {
                val list = if (compact) Modifier.fillMaxWidth() else Modifier.width(WorkspaceLayout.SidebarWithGap)
                McpConnectionList(state, dispatch, list.fillMaxHeight())
            }
            if (!compact) {
                Spacer(Modifier.fillMaxHeight().width(WorkspaceLayout.Stroke).background(colors.border.subtle))
            }
            state.editor?.let { editor ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    McpEditor(editor, state.projects, compact, dispatch)
                }
            }
        }
    }
}

@Composable
private fun McpConnectionList(state: McpWizardState, dispatch: (Action) -> Unit, modifier: Modifier) {
    val workspaceInk = WorkspaceColors.current
    val colors = HbTheme.colors
    val uri = LocalUriHandler.current
    var showSearch by remember { mutableStateOf(state.search.isNotEmpty()) }
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(state.connections) {
        now = Clock.System.now().toEpochMilliseconds()
        while (state.connections.any { (it.expiresAtEpochMillis ?: Long.MIN_VALUE) > now }) {
            delay(1000)
            now = Clock.System.now().toEpochMilliseconds()
        }
    }
    Column(
        modifier.padding(WorkspaceLayout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
    ) {
        AuroraText("Model Context Protocol",
            style = HbTypography.Title.copy(
                fontSize = Form.TitleSize * HbTheme.textScale, fontWeight = FontWeight.SemiBold,
            ),
            color = { colors.text.primary })
        AuroraText("Документация", Modifier.clickable { uri.openUri("https://modelcontextprotocol.io/") },
            style = HbTypography.Label.copy(
                fontSize = Form.TextSize * HbTheme.textScale, textDecoration = TextDecoration.Underline,
            ),
            color = { workspaceInk.DesktopPrimaryAction })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = WorkspaceLayout.DesktopTarget)
                .clip(HbShapes.Small)
                .background(workspaceInk.DesktopPrimaryAction)
                .clickable(role = Role.Button) { dispatch(Action.New) }, contentAlignment = Alignment.Center) {
                McpText("+ Подключить MCP", color = workspaceInk.DesktopOnPrimaryAction)
            }
            HbIconButton("Поиск подключений", {
                showSearch = !showSearch
                if (!showSearch) dispatch(Action.Search(""))
            }) { HbIcon(HbIconGlyph.Search) }
        }
        if (showSearch) HbTextField(state.search, { dispatch(Action.Search(it)) }, placeholder = "Поиск", label = "Поиск подключений")
        if (state.loading) McpText("Загрузка подключений")
        state.message?.let { McpText(it, color = colors.status.error.foreground) }
        if (state.message != null) HbButton("Повторить", { dispatch(Action.Load) }, variant = HbButtonVariant.Secondary)
        val visible = state.connections.filter { it.name.contains(state.search.trim(), ignoreCase = true) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (!state.loading && state.message == null && visible.isEmpty()) {
                McpText(if (state.search.isBlank()) "Нет подключений" else "Ничего не найдено")
            }
            for (item in visible) {
                val selected = item.id == state.editor?.id
                Row(Modifier.fillMaxWidth()
                    .background(if (selected) colors.selection.background else colors.surface.canvas)
                    .selectable(selected) { dispatch(Action.Open(item.id)) }.padding(WorkspaceLayout.ChromeInset),
                    horizontalArrangement = Arrangement.spacedBy(ConnectionLayout.ConnectionRowGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HbIcon(HbIconGlyph.McpConnection, size = WorkspaceLayout.WorkspaceIcon)
                    Column {
                        McpText(item.name)
                        val status = when {
                            !item.accessEnabled -> "Не подключён"
                            item.transport == McpConnectionSettings.Transport.Agent ->
                                "Движков: ${item.delegated?.engineIds?.size ?: 0}"
                            item.expiresAtEpochMillis?.let { it <= now } == true -> "Срок подключения истёк"
                            else -> "Подключён · проектов\u00A0${item.projects.size}"
                        }
                        McpText(status, color = colors.text.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun McpEditor(
    editor: McpWizardState.Editor,
    projects: List<McpWizardState.Project>,
    compact: Boolean,
    dispatch: (Action) -> Unit,
) {
    val colors = HbTheme.colors
    val inset = if (compact) WorkspaceLayout.ContentInset else ConnectionLayout.WizardInset
    Column(
        Modifier.widthIn(max = ConnectionLayout.WizardMaxWidth).fillMaxSize().padding(inset),
        verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
    ) {
        if (compact) {
            HbButton(
                "К подключениям",
                { dispatch(Action.Close) },
                enabled = !editor.saving,
                variant = HbButtonVariant.Ghost,
            )
        }
        AuroraText(
            editor.saved?.name ?: "Добавить MCP-сервер",
            style = HbTypography.Title.copy(
                fontSize = Form.TitleSize * HbTheme.textScale, fontWeight = FontWeight.SemiBold,
            ),
            color = { colors.text.primary },
        )
        if (editor.transport != McpConnectionSettings.Transport.Agent || editor.saved != null) {
            McpStepTabs(editor) { dispatch(Action.SelectStep(it)) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.ContentInset),
        ) {
            when (editor.step) {
                Step.Connection -> McpConnectionForm(editor, dispatch)
                Step.Projects -> if (editor.transport == McpConnectionSettings.Transport.Agent) {
                    McpText("Доступ к проектам управляется доверенным движком.")
                } else McpProjectsForm(editor, projects, dispatch)
                Step.Tools -> if (editor.transport == McpConnectionSettings.Transport.Agent) {
                    McpText("Доступ к инструментам управляется доверенным движком.")
                } else McpToolsForm(editor, projects, dispatch)
            }
            if (editor.step != Step.Connection || editor.transport != McpConnectionSettings.Transport.Http) {
                editor.message?.let { McpText(it, color = colors.status.error.foreground) }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(WorkspaceLayout.Stroke).background(colors.border.subtle))
        McpEditorFooter(editor, compact, dispatch)
        editor.agent.approval?.let { McpAgentApprovalDialog(it, editor.agent.engines, dispatch) }
    }
}

@Composable
internal fun minimumChoiceWidth(labels: List<String>, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val longestWord = labels.flatMap { it.split(' ') }.maxOf { measurer.measure(it, style).size.width }
    return with(LocalDensity.current) { longestWord.toDp() } + WorkspaceLayout.SmallGap * 2
}

@Composable
private fun McpStepTabs(editor: McpWizardState.Editor, onSelect: (Step) -> Unit) {
    val colors = HbTheme.colors
    val titles = listOf("Подключение", "Доступ к проектам", "Инструменты")
    val style = HbTypography.Label.copy(
        fontSize = Form.TextSize * HbTheme.textScale,
        lineHeight = Form.TextLine * HbTheme.textScale,
        textAlign = TextAlign.Center,
    )
    val tabWidth = minimumChoiceWidth(titles, style)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padding = WorkspaceLayout.SmallGap
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (maxWidth < tabWidth * titles.size) 1 else titles.size,
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            Step.entries.forEachIndexed { index, step ->
                val active = editor.step == step
                Column(
                    Modifier.weight(1f).selectable(
                        selected = active,
                        enabled = editor.saved != null && !editor.checking && !editor.saving,
                        role = Role.Tab,
                    ) { onSelect(step) },
                ) {
                    AuroraText(
                        titles[index],
                        Modifier.fillMaxWidth().padding(horizontal = padding, vertical = WorkspaceLayout.ChromeInset),
                        style = style,
                        color = { if (active) colors.accent.foreground else colors.text.muted },
                    )
                    Box(
                        Modifier.fillMaxWidth().height(ConnectionLayout.ActiveStepIndicator),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Spacer(Modifier.fillMaxWidth()
                            .height(if (active) ConnectionLayout.ActiveStepIndicator else WorkspaceLayout.Stroke)
                            .background(if (active) colors.selection.indicator else colors.border.subtle))
                    }
                }
            }
        }
    }
}

@Composable
private fun McpEditorFooter(editor: McpWizardState.Editor, compact: Boolean, dispatch: (Action) -> Unit) {
    val workspaceInk = WorkspaceColors.current
    val colors = HbTheme.colors
    val status = accessStatus(editor)
    val verification = editor.verification
    val saved = editor.saved
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(WorkspaceLayout.Space),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (status != null) McpText(status, if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f))
        if (editor.checking) HbButton("Отменить", { dispatch(Action.CancelCheck) }, variant = HbButtonVariant.Secondary)
        if (saved != null && editor.dirty) HbButton("Сохранить", { dispatch(Action.Save) }, busy = editor.saving)
        if (saved == null && editor.step != Step.Connection) HbButton("Назад", { dispatch(Action.Back) }, enabled = !editor.saving, variant = HbButtonVariant.Secondary)
        when (editor.step) {
            Step.Connection -> when {
                editor.transport == McpConnectionSettings.Transport.Agent && saved != null -> Unit
                editor.transport == McpConnectionSettings.Transport.Agent ->
                    Box(
                        Modifier.width(ConnectionLayout.PrimaryActionWidth)
                            .height(ConnectionLayout.TransportChoiceHeight)
                            .clip(HbShapes.Small).background(workspaceInk.DesktopPrimaryAction)
                            .clickable(enabled = !editor.saving, role = Role.Button) { dispatch(Action.PrepareAgent) },
                        contentAlignment = Alignment.Center,
                    ) { McpText("Продолжить", color = workspaceInk.DesktopOnPrimaryAction) }
                editor.checking -> McpText("Проверка подключения", color = colors.text.muted)
                verification is McpConnectionCheck.Outcome.AuthorizationRequired -> HbButton("Авторизоваться", { dispatch(Action.Authorize) })
                saved != null -> Unit
                verification is McpConnectionCheck.Outcome.Verified -> HbButton("Далее", { dispatch(Action.Next) }, enabled = editor.name.isNotBlank())
                else -> HbButton("Проверить подключение", { dispatch(Action.Verify) },
                    enabled = editor.transport == McpConnectionSettings.Transport.Http && !editor.saving)
            }
            Step.Projects -> if (saved == null) HbButton("Далее", { dispatch(Action.Next) }, enabled = !editor.projectsUnavailable)
            Step.Tools -> if (saved == null) HbButton("Сохранить", { dispatch(Action.Save) }, busy = editor.saving)
        }
    }
}

@Composable
private fun accessStatus(editor: McpWizardState.Editor): String? {
    val saved = editor.saved
    val expires = editor.expiresAtEpochMillis
    val now = remember(expires) { Clock.System.now().toEpochMilliseconds() }
    val mark = remember(expires) { TimeSource.Monotonic.markNow() }
    var seconds by remember(expires) { mutableLongStateOf(((expires ?: now) - now + 999).coerceAtLeast(0) / 1000) }
    LaunchedEffect(expires) {
        while (expires != null && seconds > 0) {
            delay(1000)
            seconds = (expires - now - mark.elapsedNow().inWholeMilliseconds + 999).coerceAtLeast(0) / 1000
        }
    }
    return when {
        editor.verification is McpConnectionCheck.Outcome.Verified -> "Подключение установлено"
        saved == null -> null
        !saved.accessEnabled -> "Подключение отключено"
        expires != null && seconds == 0L -> "Срок подключения истёк"
        editor.transport == McpConnectionSettings.Transport.Http -> "Подключение установлено"
        editor.transport == McpConnectionSettings.Transport.Agent -> null
        expires == null -> "Без ограничения времени"
        else -> "Осталось ${seconds / 3600}:${(seconds % 3600 / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
    }
}

@Composable
internal fun McpText(text: String, modifier: Modifier = Modifier, color: Color = HbTheme.colors.text.primary) {
    AuroraText(text, modifier,
        style = HbTypography.Body.copy(
            fontSize = Form.TextSize * HbTheme.textScale,
            lineHeight = Form.TextLine * HbTheme.textScale,
        ),
        color = { color },
    )
}
