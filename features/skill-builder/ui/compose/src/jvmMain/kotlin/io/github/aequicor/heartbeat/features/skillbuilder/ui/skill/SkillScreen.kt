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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface

@Composable
internal fun SkillScreen(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    val folder = state.projects.firstOrNull { it.id == state.current?.project }?.path
    val media = remember(folder, dispatchers) { MarkdownMedia(folder, dispatchers) }
    MarkdownScope(media, state, onAction) {
        SkillWorkspace(state, dispatchers, onAction)
    }
}

@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod") // One workspace composes header, body and overlays.
private fun SkillWorkspace(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    var panel by remember { mutableStateOf("") }
    var sidebar by remember { mutableStateOf(false) }
    var failureDialog by remember { mutableStateOf(false) }
    var unlockDialog by remember { mutableStateOf(false) }
    val openFolder = rememberSkillFolderPicker { action ->
        if (action is SkillAction.Folder.Open) sidebar = false
        onAction(action)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(SkillTokens.Canvas)) {
        val narrow = maxWidth < SkillTokens.SidebarBreakpoint
        val backdrop = if (state.settingsOpen) Modifier.blur(SkillTokens.AgentDialogBlur) else Modifier
        Row(Modifier.fillMaxSize().then(backdrop)) {
            if (!narrow) SkillSidebar(state, openFolder, onAction)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val input = state.current
                if (input != null) {
                    SkillHeader(state, input, onAction, narrow, openFolder,
                        { sidebar = true }) { panel = "Запросы" }
                    SkillStatusBar(
                        state, onAction,
                        onLog = { panel = "Работа агента" },
                        onDetails = { failureDialog = true },
                        onUnlock = { unlockDialog = true },
                    )
                }
                ScreenBody(
                    state, dispatchers, onAction, { panel = it }, { failureDialog = true },
                    { unlockDialog = true },
                )
            }
        }
        if (sidebar && narrow) {
            Box(Modifier.fillMaxSize().background(SkillTokens.SidebarScrim).clickable { sidebar = false })
            SkillSidebar(state, openFolder) { sidebar = false; onAction(it) }
        }
        FolderNameDialog(state.folderName, onAction)
        SkillRequests(state, panel == "Запросы", onAction) { panel = "" }
        if (panel == "Работа агента") {
            AgentWorkDialog(state, { panel = "Запросы" }, { panel = "" })
        }
        if (state.settingsOpen) state.current?.let { input ->
            key(input.id) { AgentSettingsDialog(state, input, onAction) }
        }
        ProjectSettingsDialog(state, onAction)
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
                canResume = state.run?.results?.any {
                    (it.failure?.stage == ExecutionResult.Failure.Stage.Capture ||
                        it.failure?.stage == ExecutionResult.Failure.Stage.Evaluate) &&
                        it.response.isNotBlank()
                } == true,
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
    onPanel: (String) -> Unit,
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
                onUnlock = if (state.blocked) onUnlock else null,
            )
        }
        val input = state.current
        if (input == null) SkillText("Выберите проект для эксперимента", Modifier.padding(SkillTokens.PageInset))
        else {
            if (state.blocked && state.busy == null) {
                SkillButton("Проверить окружение", { onAction(SkillAction.Check) },
                    Modifier.padding(Layout.ChromeInset))
            }
            if (state.busy != null && !state.showsInlineAgent()) {
                RunningBanner(state, { onAction(SkillAction.Stop) }, { onPanel("Работа агента") })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(input.id, state.step) {
                    ScreenStep(state, input, dispatchers, onAction,
                        { onPanel("Запросы") })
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
) {
    when (state.step) {
        Step.Inputs -> if (state.busy == null) {
            SkillInputs(input, dispatchers, onAction, state.promptLibrary)
        } else CurrentProgress(state, onRequests, onStop = { onAction(SkillAction.Stop) })
        Step.Hypotheses -> Hypotheses(
            input, dispatchers, state.before, state.busy != null, state.failure?.message, onAction,
        )
        Step.Criteria -> SkillCriteria(state, input, onAction, onRequests)
        Step.Queue -> ExecutionQueue(state, input, onAction, onRequests)
        Step.Comparison -> SkillComparison(state, dispatchers, onAction)
    }
}

@Composable
private fun RunningBanner(state: SkillState, onStop: () -> Unit, onLog: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(surface).padding(Layout.ChromeInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillText(state.busy.orEmpty(), Modifier.weight(1f), bold = true)
        SkillButton("Работа агента", onLog)
        if (state.step != Step.Queue) SkillButton("Остановить", onStop)
    }
}

/** Steps that already render the agent work chat themselves do not need the global running bar. */
private fun SkillState.showsInlineAgent(): Boolean {
    val criteriaLog = step == Step.Criteria && runningStage == SkillState.Stage.Criteria
    return busy != null && (step == Step.Inputs || criteriaLog)
}
