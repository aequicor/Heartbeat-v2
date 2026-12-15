package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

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
internal fun AgentWorkDialog(state: SkillState, onRequests: () -> Unit, onClose: () -> Unit) {
    val target = remember { state.activeEnvironment?.let { it to state.activeRepeat } }
    if (target != null && state.run != null) {
        val (environment, number) = target
        val variant = state.run?.results?.firstOrNull { it.environment == environment && it.number == number }?.variant
            ?: state.activeVariant?.takeIf { state.activeRepeat == number && it.id == environment }
            ?: state.run?.inputs?.hypotheses?.firstOrNull { it.id == environment }
        val name = variant?.name ?: "Исходное окружение"
        QueueLog("$name · ${state.repeatLabel(environment, number)}", environment, number, state, onRequests, onClose)
    } else {
        ProgressDialog("Работа агента", onClose) {
            CurrentProgress(state, onRequests)
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull") // Null means this surface has no stop action.
internal fun CurrentProgress(state: SkillState, onRequests: () -> Unit, onStop: (() -> Unit)? = null) {
    key(state.run?.id, state.activeEnvironment, state.activeRepeat) {
        ProgressTimeline(state.currentFeed(), onRequests, Modifier.fillMaxSize(), onStop)
    }
}

@Composable
internal fun QueueLog(
    title: String,
    environment: String,
    number: Int,
    state: SkillState,
    onRequests: () -> Unit,
    onClose: () -> Unit,
) {
    val snapshot = state.run ?: return
    val feed = state.repeatFeed(environment, number)
    key(snapshot.id, environment, number) {
        ProgressDialog(title, onClose) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth >= Tokens.QueueInfoBreakpoint) {
                    Row(Modifier.fillMaxSize()) {
                        ProgressTimeline(feed, onRequests, Modifier.fillMaxWidth(LogWidth).fillMaxHeight())
                        Spacer(Modifier.width(Layout.Stroke).fillMaxHeight().background(Tokens.Outline))
                        RepeatChanges(feed, Modifier.weight(1f))
                    }
                } else {
                    CompactProgress(feed, onRequests)
                }
            }
        }
    }
}

@Composable
private fun ProgressDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(Tokens.DialogRadius)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = Tokens.ComparisonDialogWidth).heightIn(max = Tokens.ComparisonDialogHeight)
                .fillMaxSize().clip(shape).background(Tokens.Canvas).border(Layout.Stroke, Tokens.Outline, shape),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Tokens.FloatingActionHeight)
                    .padding(horizontal = Layout.ContentInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkillText(title, Modifier.weight(1f), bold = true)
                SkillIcon(HbIconGlyph.Close, "Закрыть", onClose)
            }
            SkillComparisonDivider()
            content()
        }
    }
}

@Composable
private fun CompactProgress(feed: ProgressFeed, onRequests: () -> Unit) {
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
            else ProgressTimeline(feed, onRequests, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun RepeatChanges(feed: ProgressFeed, modifier: Modifier = Modifier) {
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
                    SkillText(changesHint(feed), color = Tokens.QueueStatusInk, size = CaptionSize)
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
