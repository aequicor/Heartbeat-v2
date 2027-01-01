package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import io.github.aequicor.heartbeat.designsystem.theme.HbPalette
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.canResumeGuardedEvaluation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import ru.aequicor.uikit.theme.AuroraPalette
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun SkillScreen(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) = HbPalette(AuroraPalette.Monochrome) {
    ReviewNotification(state)
    val folder = state.projects.firstOrNull { it.id == state.current?.project }?.path
    val media = remember(folder, dispatchers) { MarkdownMedia(folder, dispatchers) }
    MarkdownScope(media, state, onAction) {
        // Keep the editor open while the underlying wizard advances between automatic rounds.
        val visible = if (state.reviewingDrafts) state.copy(step = Step.Hypotheses, automaticEdit = null) else state
        SkillWorkspace(visible, dispatchers, onAction)
        state.versionPreview?.let { preview ->
            SkillApplyPreview(
                preview.variant, null, state.busy == null && !state.blocked,
                { onAction(SkillAction.ApplyVersion(false)) }, { onAction(SkillAction.ApplyVersion(true)) },
                preview.before,
            )
        }
        if (state.pendingCriteria != null) {
            val cancel = { onAction(SkillAction.ConfirmCriteria(false)) }
            SkillDialog("Изменить критерии и очистить отчёт?", cancel) {
                SkillText("Будет удалено исполнений: ${state.executionCount}. Версии гипотез сохранятся.")
                SkillButton("Отмена", cancel)
                SkillButton("Изменить и очистить", { onAction(SkillAction.ConfirmCriteria(true)) }, primary = true)
            }
        }
    }
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod") // One workspace composes header, body and overlays.
private fun SkillWorkspace(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    val authoringInk = SkillTokens.current
    var panel by remember { mutableStateOf("") }
    var sidebar by remember { mutableStateOf(false) }
    var collapsed by remember { mutableStateOf(false) }
    var failureDialog by remember { mutableStateOf(false) }
    var unlockDialog by remember { mutableStateOf(false) }
    val openFolder = rememberSkillFolderPicker { action ->
        if (action is SkillAction.Folder.Open) sidebar = false
        onAction(action)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(authoringInk.Canvas)) {
        val draftRequests = state.chats.values.filter { it.experiment == state.current?.id }
            .flatMap { it.requests } + state.assistant.requests
        val requests = if (draftRequests.isEmpty()) state else state.copy(requests = state.requests + draftRequests)
        val narrow = maxWidth < SkillTokens.SidebarBreakpoint || state.assistantOpen &&
            maxWidth < Layout.SidebarWithGap + SkillTokens.RequestPanelWidth + SkillTokens.QueueFooterBreakpoint
        val backdrop = if (state.settingsOpen) Modifier.blur(SkillTokens.AgentDialogBlur) else Modifier
        Row(Modifier.fillMaxSize().then(backdrop)) {
            if (!narrow && (!collapsed || state.current == null)) SkillSidebar(state, openFolder, onAction)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val input = state.current
                if (input != null) {
                    SkillHeader(
                        requests, input, onAction, narrow || collapsed, openFolder,
                        { if (narrow) sidebar = true else collapsed = !collapsed }, { panel = "Запросы" },
                        onLog = { panel = "fullscreen" },
                    )
                }
                AssistantLayout(state, dispatchers, onAction, { panel = "Запросы" }) {
                    ScreenBody(
                        state, dispatchers, onAction, { panel = "Запросы" }, { panel = "Работа агента" },
                        { failureDialog = true }, { unlockDialog = true },
                    )
                }
            }
        }
        if (sidebar && narrow) {
            Box(Modifier.fillMaxSize().background(authoringInk.SidebarScrim).clickable { sidebar = false })
            SkillSidebar(state, openFolder) { sidebar = false; onAction(it) }
        }
        FolderNameDialog(state.folderName, onAction)
        SkillRequests(requests, panel == "Запросы", onAction) { panel = "" }
        if (panel == "Работа агента" || panel == "fullscreen") {
            AgentWorkDialog(state, onAction, { panel = "Запросы" }, { panel = "" }, panel == "fullscreen")
        }
        if (state.settingsOpen) state.current?.let { input ->
            key(input.id) { AgentSettingsDialog(state, input, onAction) }
        }
        ProjectSettingsDialog(state, onAction)
        if (state.busy == null) PreparationDialog(state, onAction)
        if (failureDialog) {
            val failure = state.failureForDetails()
            if (failure != null) {
                SkillFailureDialog(failure, state.failureLog(), state.retry, onAction) { failureDialog = false }
            } else {
                failureDialog = false
            }
        }
        if (unlockDialog && state.blocked) {
            SkillUnlockDialog(
                failure = state.failure,
                busy = state.busy != null,
                canResume = state.canResumeGuardedEvaluation,
                onResume = {
                    unlockDialog = false
                    onAction(SkillAction.ResumeEvaluation)
                },
                onRestore = {
                    unlockDialog = false
                    onAction(SkillAction.RestoreProject)
                },
                onRelease = {
                    unlockDialog = false
                    onAction(SkillAction.ReleaseProjectLock)
                },
                onClose = { unlockDialog = false },
            )
        }
    }
}

@Composable
private fun ScreenBody(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onLog: () -> Unit,
    onFailureDetails: () -> Unit,
    onUnlock: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        state.failure?.let { failure ->
            SkillFailurePanel(
                failure,
                Modifier.padding(horizontal = Layout.ChromeInset, vertical = Layout.Space),
                onRetry = state.retry?.let { action -> { onAction(action) } },
                onDetails = onFailureDetails,
                onUnlock = if (state.blocked && state.waiting == null) onUnlock else null,
            )
        }
        val input = state.current
        if (input == null) SkillText("Выберите проект для эксперимента", Modifier.padding(SkillTokens.PageInset))
        else {
            if (state.blocked && state.busy == null && state.waiting == null) {
                Row(
                    Modifier.padding(Layout.ChromeInset),
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    SkillButton("Проверить окружение", { onAction(SkillAction.Check) })
                    SkillButton("Разблокировать", onUnlock)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(input.id, state.step) {
                    ScreenStep(state, input, dispatchers, onAction, onRequests, onLog)
                }
            }
        }
    }
}

@Composable
private fun ScreenStep(
    state: SkillState,
    input: Experiment,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onLog: () -> Unit,
) {
    when (state.step) {
        Step.Inputs -> SkillInputs(
            input, dispatchers, onAction, busy = state.busy != null || state.assistant.running || state.waiting != null,
            promptLibrary = state.promptLibrary, continuation = state.continuation, experiments = state.experiments,
        )
        Step.Hypotheses -> if (state.generatingHypotheses) {
            CurrentProgress(state, onRequests) { onAction(SkillAction.Stop) }
        } else Hypotheses(state, input, dispatchers, onAction)
        Step.Criteria -> SkillCriteria(state, input, onAction, onRequests)
        Step.Queue -> ExecutionQueue(state, input, onAction, onRequests, onLog)
        Step.Comparison -> SkillComparison(state, dispatchers, onAction)
    }
}

internal val SkillState.generatingHypotheses: Boolean
    get() = when {
        seriesRunning || automaticEdit != null -> false
        else -> runningStage == SkillState.Stage.Generation && busy != null
    }
