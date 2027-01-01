package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFieldSelect
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbSelect
import io.github.aequicor.heartbeat.designsystem.components.HbSwitch
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Stage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val EngineWeight = 1.15f
private const val EffortWeight = 0.8f
private const val LabelSize = 12
private const val DisclosureSize = 13
private const val CollapsedRotation = -90f

@Composable
internal fun EngineSelectors(
    state: SkillState,
    input: Experiment,
    stage: Stage,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val choices = state.choices[stage]
    val profile = choices?.profile ?: stage.profile(input)
    val loading = stage in state.loadingProfiles
    val readOnly = state.settingsReadOnly || state.busy != null || state.assistant.running
    val enabled = !loading && !state.savingProfiles && !readOnly
    val role = stage.label
    fun change(next: EngineProfile) {
        if (next != profile) onAction(SkillAction.Configure(stage, next))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            AgentStageIcon(stage)
            SkillText(role, Modifier.semantics { heading() }, bold = true, color = authoringInk.MatrixMarker)
            if (loading) SkillText("Загрузка…", size = LabelSize, color = authoringInk.FieldMuted)
        }
        ProfileFields(state, stage, profile, role, enabled, ::change)
        SubagentEffort(stage, choices, enabled, ::change)
        val modes = modeChoices(choices?.modes.orEmpty(), profile.mode)
        if (choices?.supportsMode != false) {
            ProfileField(role, "Режим безопасности", modes, profile.mode, enabled, {
                change(profile.copy(mode = it))
            })
        }
        choices?.warning?.let { SkillText(it, size = DisclosureSize, color = workspaceInk.Warning) }
        val options = choices?.options.orEmpty()
        if (options.isNotEmpty()) {
            ProfileOptions(role, options, profile, enabled, ::change)
        }
        state.profileErrors[stage]?.let { error ->
            AgentError(error)
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillButton("Повторить", { onAction(SkillAction.Configure(stage, profile)) }, enabled = enabled)
                if (profile.engine.isNotBlank()) {
                    SkillButton("Сбросить", {
                        onAction(SkillAction.Configure(stage, EngineProfile(profile.engine)))
                    }, enabled = enabled)
                }
            }
        }
    }
}

@Composable
private fun ProfileFields(
    state: SkillState,
    stage: Stage,
    profile: EngineProfile,
    role: String,
    enabled: Boolean,
    onChange: (EngineProfile) -> Unit,
) {
    val engines = state.engines.mapValues { (_, name) -> name.removePrefix("ChatGPT / ") }
        .ifEmpty { profile.engine.takeIf(String::isNotBlank)?.let { mapOf(it to it) }.orEmpty() }
    val models = state.choices[stage]?.models.orEmpty().ifEmpty {
        profile.model.takeIf(String::isNotBlank)?.let { mapOf(it to it.modelLabel()) }.orEmpty()
    }
    val efforts = state.choices[stage]?.efforts.orEmpty().ifEmpty {
        profile.effort.takeIf(String::isNotBlank)?.let { mapOf(it to it.effortLabel()) }.orEmpty()
    }
    val active = stageForStep(state.step)
    val focus = remember { FocusRequester() }
    var pendingFocus by remember { mutableStateOf(stage == active) }
    val canFocus = enabled && models.isNotEmpty()
    val engine: @Composable (Modifier) -> Unit = { modifier ->
        ProfileField(role, "Движок", engines, profile.engine, enabled, {
            if (it != profile.engine) onChange(EngineProfile(it))
        }, modifier)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        SideEffect(canFocus) {
            if (pendingFocus && canFocus) {
                pendingFocus = false
                focus.requestFocus()
            }
        }
        val compact = maxWidth < Tokens.QueueFooterBreakpoint
        Column(verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
            if (compact) engine(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
                if (!compact) engine(Modifier.weight(EngineWeight))
                ProfileField(role, "Модель", models, profile.model, enabled, {
                    if (it != profile.model) onChange(profile.copy(model = it, effort = "", subagentEffort = ""))
                }, Modifier.weight(1f), focus, state.choices[stage]?.modelProviders.orEmpty())
                ProfileField(role, "Усилие", efforts, profile.effort, enabled, {
                    onChange(profile.copy(effort = it))
                }, Modifier.weight(EffortWeight))
            }
        }
    }
}

@Composable
private fun SubagentEffort(
    stage: Stage,
    choices: SkillState.Choices?,
    enabled: Boolean,
    onChange: (EngineProfile) -> Unit,
) {
    val workspaceInk = Colors.current
    if (stage != Stage.Assistant || choices == null) return
    val profile = choices.profile
    val levels = choices.efforts
    val inherit = levels[profile.effort]?.let { "Как у основного агента · $it" } ?: "Как у основного агента"
    val values = mapOf("" to inherit) + levels
    ProfileField(
        Stage.Assistant.label, "Усилие субагентов", values, profile.subagentEffort,
        enabled && (levels.isNotEmpty() || !choices.validSubagentEffort),
        { onChange(profile.copy(subagentEffort = it)) },
    )
    if (!choices.validSubagentEffort) {
        SkillText("Выберите доступное усилие субагентов.", size = DisclosureSize, color = workspaceInk.Warning)
    }
}

@Composable
private fun ProfileField(
    role: String,
    title: String,
    values: Map<String, String>,
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
    groups: Map<String, String> = mapOf(),
) {
    val authoringInk = Tokens.current
    val label = "$role · $title"
    val placeholder = selected.ifBlank { if (values.isEmpty()) "Недоступно" else "Выберите…" }
    val trigger = if (focus == null) Modifier else Modifier.focusRequester(focus)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        SkillText(title, size = LabelSize, color = authoringInk.FieldMuted)
        Box(Modifier.fillMaxWidth().heightIn(min = Tokens.AgentFieldHeight), contentAlignment = Alignment.Center) {
            if (enabled && values.isNotEmpty()) {
                HbAuroraFieldSelect(
                    values.keys.toList(), selected.takeIf { it in values }, onSelect, label, trigger.fillMaxWidth(),
                    placeholder = placeholder, optionGroup = groups::get, optionLabel = values::getValue,
                )
            } else {
                HbSelect(
                    values.keys.toList(), selected.takeIf { it in values }, onSelect, Modifier.fillMaxWidth(),
                    label, placeholder, optionLabel = { id ->
                        groups[id]?.let { "$it · ${values.getValue(id)}" } ?: values.getValue(id)
                    }, enabled = false,
                )
            }
        }
    }
}

@Composable
private fun ProfileOptions(
    role: String,
    options: List<SkillState.Option>,
    profile: EngineProfile,
    enabled: Boolean,
    onChange: (EngineProfile) -> Unit,
) {
    val authoringInk = Tokens.current
    var expanded by remember(profile.engine) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        Row(
            Modifier.clip(SkillUi.shape).semantics {
                contentDescription = "$role · Настройки агента"
                stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто"
            }.clickable(role = Role.Button) { expanded = !expanded }.padding(vertical = Tokens.CompactGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else CollapsedRotation),
                tint = authoringInk.MatrixMarker, size = Layout.MessageMenuChevron)
            SkillText("Настройки агента", size = DisclosureSize, color = authoringInk.MatrixMarker)
        }
        if (expanded) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < Tokens.QueueFooterBreakpoint) 1 else 2
            Column(verticalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                options.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                        row.forEach { option ->
                            key(option.id) {
                                Box(Modifier.weight(1f)) {
                                    ProfileOption(role, option, profile.options[option.id].orEmpty(), enabled) {
                                        val next = profile.options + (option.id to it)
                                        onChange(profile.copy(options = next))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileOption(
    role: String,
    option: SkillState.Option,
    current: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val title = when (option.id) {
        "fast-mode", "fast_mode" -> "Быстрый режим"
        "collaboration_mode" -> "Режим работы"
        "web-search", "web_search" -> "Веб-поиск"
        else -> option.name
    }
    val field: @Composable () -> Unit = {
        if (option.toggle) {
            HbSwitch(title, current.toBoolean(), { onSelect(it.toString()) },
                Modifier.fillMaxWidth(), enabled = enabled)
        } else {
            ProfileField(role, title, option.choices, current, enabled, onSelect = onSelect)
        }
    }
    val description = option.description
    if (description.isNullOrBlank()) field() else HbTooltip(description) { field() }
}

private val ModelId = Regex("""gpt-([0-9.]+)-([a-z]+)""")
private val ModelRoute = Regex("""\["([^"]*)","([^"]*)"\]""")

internal fun String.modelLabel(): String {
    // ACP selects a model by an opaque route id, for example ["deepseek-account","deepseek-flash"].
    val model = ModelRoute.matchEntire(this)?.groupValues?.get(2) ?: this
    return ModelId.matchEntire(model)?.let {
        "${it.groupValues[1]} ${it.groupValues[2].replaceFirstChar(Char::uppercaseChar)}"
    } ?: model
}

internal fun String.effortLabel(): String = ifBlank { "Усилие" }.replaceFirstChar(Char::uppercaseChar)

private fun accessName(id: String, name: String): String = when (id) {
    "read-only", "read_only", "readonly" -> "Только чтение"
    "workspace-write" -> "Запись в рабочей области"
    "danger-full-access" -> "Полный доступ"
    else -> name
}

private fun modeChoices(modes: Map<String, String>, mode: String): Map<String, String> =
    modes.mapValues { (id, name) -> accessName(id, name) }
        .ifEmpty { mode.takeIf(String::isNotBlank)?.let { mapOf(it to accessName(it, it)) }.orEmpty() }

private fun stageForStep(step: Step): Stage = when (step) {
    Step.Inputs, Step.Hypotheses -> Stage.Generation
    Step.Criteria -> Stage.Criteria
    Step.Queue -> Stage.Execution
    Step.Comparison -> Stage.Assessment
}
