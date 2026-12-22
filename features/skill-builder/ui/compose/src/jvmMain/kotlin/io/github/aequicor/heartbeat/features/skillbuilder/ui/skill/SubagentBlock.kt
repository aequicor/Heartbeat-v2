package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent.Activity

private val ListHeight = 200.dp
private const val CaptionSize = 13

@Composable
internal fun SubagentBlock(agents: List<Subagent>, modifier: Modifier = Modifier) {
    if (agents.isEmpty()) return
    val viewer = rememberSubagentViewer { agents.asSequence() }
    SubagentList(agents, viewer, modifier)
}

@Composable
internal fun SubagentList(agents: List<Subagent>, viewer: SubagentViewer, modifier: Modifier = Modifier) {
    if (agents.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        RuleDisclosure("Субагенты", expanded) { expanded = !expanded }
        FlowRow(
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            agents.groupingBy { it.activity }.eachCount().forEach { (state, count) ->
                Status(state, "${state.label()}: $count")
            }
        }
        if (expanded) {
            Column(
                Modifier.heightIn(max = ListHeight).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                agents.forEach { agent ->
                    key(agent.id) {
                        HbTooltip(agent.settingsLabel(), Modifier.fillMaxWidth(), enabled = !viewer.showingDetails) {
                            SkillButton(
                                "${agent.title} · ${agent.activity.label()}",
                                { viewer.open(agent.id) },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

// Keep the selection outside lazy items so the dialog follows a live turn into saved history.
@Composable
internal fun rememberSubagentViewer(agents: () -> Sequence<Subagent>): SubagentViewer {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val agent = selected?.let { id -> agents().firstOrNull { it.id == id } }
    if (agent != null) {
        SkillDialog("Субагент · ${agent.title}", { selected = null }) {
            Status(agent.activity, agent.activity.label())
            if (agent.profile != null) SkillText(agent.settingsLabel(), size = CaptionSize, color = Tokens.FieldMuted)
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                    val task = agent.description
                    if (!task.isNullOrBlank()) SkillText(task)
                    if (agent.events.isEmpty()) {
                        SkillText("События субагента ещё не получены.", color = Tokens.FieldMuted)
                    }
                    agent.events.forEach { event ->
                        SkillText(event.title, bold = true, size = CaptionSize)
                        if (event.detail.isNotBlank() && event.detail != event.title) SkillCode(event.detail)
                    }
                }
            }
        }
    }
    return SubagentViewer(agent != null) { selected = it }
}

@Composable
private fun Status(state: Activity, text: String) {
    val glyph = when (state) {
        Activity.Idle -> HbIconGlyph.Check
        Activity.Running -> HbIconGlyph.Thinking
        Activity.RequiresAction -> HbIconGlyph.Message
        Activity.Failed -> HbIconGlyph.ShieldAlert
        Activity.Cancelled -> HbIconGlyph.Stop
        Activity.Unknown -> HbIconGlyph.Branch
    }
    val color = when (state) {
        Activity.Idle -> Colors.DiffAddedInk
        Activity.Failed -> Colors.Error
        else -> Tokens.FieldMuted
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        HbIcon(glyph, tint = color, size = Layout.Glyph)
        SkillText(text, size = CaptionSize, color = Tokens.FieldMuted)
    }
}

private fun Subagent.settingsLabel(): String {
    val settings = profile ?: return if (activity == Activity.Running) {
        "Ожидаем параметры сессии"
    } else "Параметры запуска недоступны"
    val source = if (effortOverridden) "для этого задания" else "по умолчанию"
    val model = settings.model.modelLabel().ifBlank { "По умолчанию" }
    val thinking = settings.effort.takeIf { it.isNotBlank() }?.effortLabel() ?: "Недоступно"
    return "Движок · ${settings.engine}\nМодель · $model\nУсилие · $thinking ($source)\nДоступ · Только чтение"
}

private fun Activity.label(): String = when (this) {
    Activity.Running -> "В работе"
    Activity.RequiresAction -> "Нужен ответ"
    Activity.Idle -> "Готово"
    Activity.Failed -> "Ошибка"
    Activity.Cancelled -> "Отменено"
    Activity.Unknown -> "Статус неизвестен"
}
