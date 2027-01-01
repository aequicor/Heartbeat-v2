package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbOrientation
import io.github.aequicor.heartbeat.designsystem.components.HbSplitter
import io.github.aequicor.heartbeat.designsystem.components.HbSplitterLabels
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.awt.Cursor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val LogWidth = 0.60f
private const val CaptionSize = 13

internal fun SkillState.repeatLabel(environment: String, number: Int): String {
    val snapshot = run ?: return "Повтор $number"
    val column = snapshot.versions.firstOrNull { version ->
        version.environment == environment && version.results.any { it.number == number }
    }
    val active = activeVariant?.takeIf {
        activeEnvironment == environment && activeRepeat == number && it.throughRepeatLimit != null
    }
    val version = column?.number ?: active?.version
    return if (version == null) "Повтор $number" else "Версия $version · Исполнение $number"
}

@Composable
internal fun AgentWorkDialog(
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onClose: () -> Unit,
    fullscreen: Boolean = false,
) {
    val target = remember { state.activeEnvironment?.let { it to state.activeRepeat } }
    // While a new series starts no repeat exists yet: the window shows the live feed, which is the research
    // agent's during shared preparation, and never a log of the previous series.
    if (target != null && state.run != null && !state.seriesStarting) {
        val (environment, number) = target
        val variant = state.run?.results?.firstOrNull { it.environment == environment && it.number == number }?.variant
            ?: state.activeVariant?.takeIf { state.activeRepeat == number && it.id == environment }
            ?: state.run?.inputs?.hypotheses?.firstOrNull { it.id == environment }
        val name = variant?.name ?: "Исходное окружение"
        QueueLog(
            "$name · ${state.repeatLabel(environment, number)}", environment, number, state,
            onAction, onRequests, onClose, fullscreen,
        )
    } else {
        AgentWorkWindow(
            "Работа агента",
            state.agentWorkLayout,
            { onAction(SkillAction.SaveAgentWorkLayout(it.expandedWidthDp, it.chatFraction)) },
            onClose,
            listOf(),
            WorkStage.Execution, fullscreen,
        ) { expanded, layout, stage ->
            if (fullscreen) QueueLogBody(state.currentFeed(), onRequests, expanded, layout, stage)
            else CurrentProgress(state, onRequests)
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull") // Null means this surface has no stop action.
internal fun CurrentProgress(state: SkillState, onRequests: () -> Unit, onStop: (() -> Unit)? = null) {
    key(state.run?.id, state.activeEnvironment, state.activeRepeat) {
        HostedProgressTimeline(state.currentFeed(), onRequests, null, onStop, Modifier.fillMaxSize())
    }
}

@Composable
internal fun QueueLog(
    title: String,
    environment: String,
    number: Int,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onClose: () -> Unit,
    fullscreen: Boolean = false,
) {
    val snapshot = state.run ?: return
    val feed = state.repeatFeed(environment, number)
    key(snapshot.id, environment, number) {
        AgentWorkWindow(
            title,
            state.agentWorkLayout,
            { onAction(SkillAction.SaveAgentWorkLayout(it.expandedWidthDp, it.chatFraction)) },
            onClose,
            if (feed.stageTabs) WorkStage.entries else listOf(),
            feed.initialWorkStage(), fullscreen,
        ) { expanded, layout, stage ->
            QueueLogBody(feed, onRequests, expanded, layout, stage)
        }
    }
}

@Composable
private fun QueueLogBody(
    feed: ProgressFeed,
    onRequests: () -> Unit,
    expanded: Boolean,
    layout: AgentWorkLayoutState,
    stage: WorkStage?,
) {
    val authoringInk = Tokens.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= Tokens.QueueInfoBreakpoint) {
            if (expanded) {
                ResizableQueuePanes(feed, onRequests, layout.chatFraction, layout::resizeChat, maxWidth, stage)
            } else Row(Modifier.fillMaxSize()) {
                HostedProgressTimeline(feed, onRequests, stage, Modifier.fillMaxWidth(LogWidth).fillMaxHeight())
                Spacer(Modifier.width(Layout.Stroke).fillMaxHeight().background(authoringInk.Outline))
                RepeatChanges(feed, Modifier.weight(1f))
            }
        } else if (expanded) {
            Column(Modifier.fillMaxSize()) {
                HostedProgressTimeline(feed, onRequests, stage, Modifier.weight(1f).fillMaxWidth())
                RepeatChanges(feed, Modifier.weight(1f))
            }
        } else {
            CompactProgress(feed, onRequests, stage)
        }
    }
}

@Composable
private fun ResizableQueuePanes(
    feed: ProgressFeed,
    onRequests: () -> Unit,
    chatFraction: Float,
    onChatFraction: (Float) -> Unit,
    totalWidth: Dp,
    stage: WorkStage?,
) {
    val minFraction = (Tokens.AgentWorkChatMinWidth.value / totalWidth.value).coerceAtMost(0.5f)
    val maxFraction = (1f - Tokens.AgentWorkChangesMinWidth.value / totalWidth.value).coerceAtLeast(0.5f)
    val current = chatFraction.coerceIn(minFraction, maxFraction)
    val resizeCursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)) }
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(current).fillMaxHeight()) {
            HostedProgressTimeline(feed, onRequests, stage, Modifier.fillMaxSize())
        }
        HbSplitter(
            orientation = HbOrientation.Vertical,
            onResize = { delta ->
                onChatFraction((current + delta / totalWidth.value).coerceIn(minFraction, maxFraction))
            },
            onReset = { onChatFraction(LogWidth) },
            labels = HbSplitterLabels(
                narrower = "Сузить чат",
                wider = "Расширить чат",
                reset = "Сбросить ширину чата",
            ),
            modifier = Modifier.pointerHoverIcon(resizeCursor)
                .semantics { contentDescription = "Изменить ширину чата" },
            onDragStart = {
                val start = current
                { displacement ->
                    onChatFraction((start + displacement / totalWidth.value).coerceIn(minFraction, maxFraction))
                }
            },
        )
        Box(Modifier.weight(1f - current).fillMaxHeight()) {
            RepeatChanges(feed, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CompactProgress(feed: ProgressFeed, onRequests: () -> Unit, stage: WorkStage?) {
    var changes by remember { mutableStateOf(false) }
    val pages = rememberSaveableStateHolder()
    val count = feed.changes?.changedFiles?.size ?: 0
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(Layout.Space),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillButton("Ход работы", { changes = false }, primary = !changes)
            SkillButton("Изменения · $count", { changes = true }, primary = changes)
        }
        pages.SaveableStateProvider(changes) {
            if (changes) RepeatChanges(feed, Modifier.fillMaxSize())
            else HostedProgressTimeline(feed, onRequests, stage, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun RepeatChanges(feed: ProgressFeed, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    val artifacts = feed.changes
    val changes = rememberImplementationDiff(artifacts)
    DiffList(modifier.fillMaxSize()) {
        diffMetadata {
            Column(
                Modifier.fillMaxWidth().padding(Layout.ContentInset),
                verticalArrangement = Arrangement.spacedBy(Layout.Space),
            ) {
                val files = artifacts?.changedFiles.orEmpty()
                SkillText(if (files.isEmpty()) "Изменения" else "Изменённые файлы · ${files.size}", bold = true)
                if (files.isEmpty() && changes.empty) {
                    SkillText(changesHint(feed), color = authoringInk.QueueStatusInk, size = CaptionSize)
                }
                changes.unlisted.forEach { SkillText(it, size = CaptionSize) }
                if (artifacts?.omittedFiles == true) SkillText("Список файлов неполный.", size = CaptionSize)
                artifacts?.missing.orEmpty().forEach { SkillText(it, size = CaptionSize) }
            }
        }
        changes.appendTo(this)
        artifacts?.sha256?.let { hash ->
            diffMetadata { SkillText("SHA-256: $hash", Modifier.padding(Layout.ContentInset), size = CaptionSize) }
        }
    }
}

private fun changesHint(feed: ProgressFeed): String = when {
    feed.live -> "Пока нет правок. Здесь появятся изменённые файлы и строки кода."
    feed.changes == null -> "Для этого повтора изменения не сохранены."
    else -> "Изменений в файлах нет."
}
