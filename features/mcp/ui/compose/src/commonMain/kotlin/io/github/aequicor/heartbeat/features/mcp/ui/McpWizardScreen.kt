package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbTextField
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbMcpForm as Form
import io.github.aequicor.heartbeat.designsystem.theme.HbMcpLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionCheck
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettings
import io.github.aequicor.heartbeat.features.mcp.component.McpWizardComponent
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction as Action
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState.Step
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.TimeSource

@Composable
internal fun McpWizardScreen(component: McpWizardComponent) {
    val state by component.state.collectAsState()
    val scope = rememberCoroutineScope()
    McpWizardContent(state) { action -> scope.launch { component.dispatch(action) } }
}

@Composable
private fun McpWizardContent(state: McpWizardState, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    Row(Modifier.fillMaxSize().background(colors.surface.canvas)) {
        McpConnectionList(state, dispatch, Modifier.width(HbAuroraLayout.SidebarWithGap).fillMaxHeight())
        Spacer(Modifier.fillMaxHeight().width(HbAuroraLayout.Stroke).background(colors.border.subtle))
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            state.editor?.let { editor -> McpEditor(editor, state.projects, dispatch) }
        }
    }
}

@Composable
private fun McpConnectionList(state: McpWizardState, dispatch: (Action) -> Unit, modifier: Modifier) {
    val colors = HbTheme.colors
    val uri = LocalUriHandler.current
    var showSearch by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(state.connections) {
        now = Clock.System.now().toEpochMilliseconds()
        while (state.connections.any { (it.expiresAtEpochMillis ?: Long.MIN_VALUE) > now }) {
            delay(1000)
            now = Clock.System.now().toEpochMilliseconds()
        }
    }
    Column(
        modifier.padding(HbAuroraLayout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(HbAuroraLayout.Space),
    ) {
        BasicText("Model Context Protocol",
            style = HbTypography.Title.copy(fontSize = Form.TitleSize, fontWeight = FontWeight.SemiBold),
            color = { colors.text.primary })
        BasicText("Документация", Modifier.clickable { uri.openUri("https://modelcontextprotocol.io/") },
            style = HbTypography.Label.copy(fontSize = Form.TextSize, textDecoration = TextDecoration.Underline),
            color = { HbAuroraColors.DesktopPrimaryAction })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(HbAuroraLayout.DesktopTarget).clip(HbShapes.Small)
                .background(HbAuroraColors.DesktopPrimaryAction)
                .clickable(role = Role.Button) { dispatch(Action.New) }, contentAlignment = Alignment.Center) {
                McpText("+ Подключить MCP", color = HbAuroraColors.DesktopOnPrimaryAction)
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
            if (!state.loading && visible.isEmpty() && state.search.isNotBlank()) McpText("Ничего не найдено")
            for (item in visible) {
                val selected = item.id == state.editor?.id
                Row(Modifier.fillMaxWidth().background(if (selected) colors.selection.background else colors.surface.canvas)
                    .clickable { dispatch(Action.Open(item.id)) }.padding(HbAuroraLayout.ChromeInset),
                    horizontalArrangement = Arrangement.spacedBy(HbMcpLayout.ConnectionRowGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HbIcon(HbIconGlyph.McpConnection, size = HbAuroraLayout.WorkspaceIcon)
                    Column {
                        McpText(item.name)
                        val status = when {
                            !item.accessEnabled -> "Не подключён"
                            item.transport == McpConnectionSettings.Transport.Agent ->
                                "Движков: ${item.delegated?.engineIds?.size ?: 0}"
                            item.expiresAtEpochMillis?.let { it <= now } == true -> "Срок подключения истёк"
                            else -> "Подключён · проектов ${item.projects.size}"
                        }
                        McpText(status, color = colors.text.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun McpEditor(editor: McpWizardState.Editor, projects: List<McpWizardState.Project>, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    Column(
        Modifier.widthIn(max = HbMcpLayout.WizardMaxWidth).fillMaxSize().padding(HbMcpLayout.WizardInset),
        verticalArrangement = Arrangement.spacedBy(HbAuroraLayout.Space),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(editor.saved?.name ?: "Добавить MCP-сервер",
                style = HbTypography.Title.copy(fontSize = Form.TitleSize, fontWeight = FontWeight.SemiBold),
                    color = { colors.text.primary })
        }
        if (editor.transport != McpConnectionSettings.Transport.Agent || editor.saved != null) Row(Modifier.fillMaxWidth()) {
            val titles = listOf("Подключение", "Доступ к проектам", "Инструменты")
            Step.entries.forEachIndexed { index, step ->
                val active = editor.step == step
                Column(
                    Modifier.weight(1f).clickable(
                        enabled = editor.saved != null && !editor.checking && !editor.saving,
                        role = Role.Tab,
                    ) { dispatch(Action.SelectStep(step)) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    McpText(
                        titles[index],
                        Modifier.padding(vertical = HbAuroraLayout.ChromeInset),
                        if (active) colors.accent.foreground else colors.text.muted,
                    )
                    Spacer(Modifier.fillMaxWidth()
                        .height(if (active) HbMcpLayout.ActiveStepIndicator else HbAuroraLayout.Stroke)
                        .background(if (active) colors.selection.indicator else colors.border.subtle))
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(HbAuroraLayout.ContentInset),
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
            editor.message?.let { McpText(it, color = colors.status.error.foreground) }
        }
        Spacer(Modifier.fillMaxWidth().height(HbAuroraLayout.Stroke).background(colors.border.subtle))
        McpEditorFooter(editor, dispatch)
        editor.agent.approval?.let { McpAgentApprovalDialog(it, editor.agent.engines, dispatch) }
    }
}

@Composable
private fun McpEditorFooter(editor: McpWizardState.Editor, dispatch: (Action) -> Unit) {
    val colors = HbTheme.colors
    val status = accessStatus(editor)
    val verification = editor.verification
    val saved = editor.saved
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HbAuroraLayout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status != null) McpText(status, Modifier.weight(1f))
        else Spacer(Modifier.weight(1f))
        if (editor.checking) HbButton("Отменить", { dispatch(Action.CancelCheck) }, variant = HbButtonVariant.Secondary)
        if (saved != null && editor.dirty) HbButton("Сохранить", { dispatch(Action.Save) }, busy = editor.saving)
        if (saved == null && editor.step != Step.Connection) HbButton("Назад", { dispatch(Action.Back) }, enabled = !editor.saving, variant = HbButtonVariant.Secondary)
        when (editor.step) {
            Step.Connection -> when {
                editor.transport == McpConnectionSettings.Transport.Agent && saved != null -> Unit
                editor.transport == McpConnectionSettings.Transport.Agent ->
                    Box(
                        Modifier.width(HbMcpLayout.PrimaryActionWidth).height(HbMcpLayout.TransportChoiceHeight)
                            .clip(HbShapes.Small).background(HbAuroraColors.DesktopPrimaryAction)
                            .clickable(enabled = !editor.saving, role = Role.Button) { dispatch(Action.PrepareAgent) },
                        contentAlignment = Alignment.Center,
                    ) { McpText("Продолжить", color = HbAuroraColors.DesktopOnPrimaryAction) }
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
    BasicText(text, modifier,
        style = HbTypography.Body.copy(fontSize = Form.TextSize, lineHeight = Form.TextLine), color = { color })
}
