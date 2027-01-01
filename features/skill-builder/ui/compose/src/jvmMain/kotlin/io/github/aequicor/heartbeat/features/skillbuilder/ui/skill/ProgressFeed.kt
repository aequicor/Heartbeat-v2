package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

internal data class ProgressFeed(
    val task: String,
    val taskLabel: String,
    val events: List<Activity>,
    val status: String,
    val live: Boolean,
    val awaitingReply: Boolean,
    val result: ExecutionResult? = null,
    val criteria: List<String> = listOf(),
    val rubric: Rubric? = null,
    val changes: ExecutionResult.Artifacts? = null,
    val failure: ExecutionResult.Failure? = null,
    val subagents: List<Subagent> = listOf(),
    val stageTabs: Boolean = false,
    val evaluating: Boolean = false,
    // The saved result is attached later. Its arrival must not create a new chat.
    val conversation: String = result?.id.orEmpty(),
)

private val SkillState.executingPrompt: String?
    get() = activeVariant?.prompt?.takeIf {
        run?.usesVariantPrompt == true && runningStage == SkillState.Stage.Execution
    }

internal fun SkillState.currentFeed(): ProgressFeed {
    val stage = when (runningStage) {
        SkillState.Stage.Generation -> PromptStage.Hypotheses
        SkillState.Stage.Criteria -> PromptStage.Criteria
        SkillState.Stage.Preparation -> PromptStage.Preparation
        else -> null
    }
    val prompt = seriesPreparation?.prompt
        ?: refinementPrompt
        ?: stage?.let { current?.render(it)?.text }
        ?: executingPrompt
    return ProgressFeed(
        conversation = run?.id ?: current?.id.orEmpty(),
        task = prompt ?: current?.prompt.orEmpty(),
        taskLabel = if (seriesPreparation != null) "Промпт · Исследование проекта" else promptLabel(stage),
        events = activity.ifEmpty { legacyActivity(log.filterNot { it == busy }) },
        status = busy ?: if (failure == null) "Работа завершена" else "Работа прервана",
        live = busy != null,
        awaitingReply = requests.isNotEmpty(),
        changes = liveArtifacts,
        failure = failure,
        subagents = subagents,
    )
}

/** Once this repeat has ended, never fall back to the mutable activity of a subsequent repeat. */
internal fun SkillState.repeatFeed(environment: String, number: Int): ProgressFeed {
    val snapshot = checkNotNull(run)
    val input = snapshot.inputs
    val conversation = "${snapshot.id}/$environment/$number"
    val matching = activeEnvironment == environment && activeRepeat == number
    val saved = snapshot.results.firstOrNull { it.environment == environment && it.number == number }
    val variant = if (matching) activeVariant else input.selected.firstOrNull { it.id == environment }
    val prompt = saved?.let { snapshot.executionPrompt(it).text }
        ?: variant?.prompt?.takeIf { snapshot.usesVariantPrompt }
        ?: input.prompt
    val taskLabel = if (snapshot.usesOriginalPrompt) "Исходный промпт" else "Промпт · Исполнение"
    val live = matching && busy != null && saved?.restored != true
    if (live) {
        return ProgressFeed(
            conversation = conversation,
            task = prompt,
            taskLabel = taskLabel,
            events = activity.ifEmpty { legacyActivity(log.filterNot { it == busy }) },
            status = phase?.label ?: "Подготовка",
            live = true,
            awaitingReply = requests.isNotEmpty(),
            changes = liveArtifacts ?: saved?.artifacts,
            failure = failure,
            subagents = subagents,
            stageTabs = true,
            evaluating = phase == SkillState.Phase.Evaluate || runningStage == SkillState.Stage.Assessment,
        )
    }
    val events = saved?.activity.orEmpty().filterNot { it.isLegacyThinkingMarker() }
        .ifEmpty { legacyActivity(saved?.log.orEmpty()) }
    return ProgressFeed(
        conversation = conversation,
        task = prompt,
        taskLabel = taskLabel,
        events = events,
        status = saved.summary(),
        live = false,
        awaitingReply = false,
        result = saved,
        criteria = snapshot.criteria,
        rubric = snapshot.rubric,
        changes = saved?.artifacts,
        failure = saved?.failure,
        stageTabs = true,
    )
}

/** Older reports persisted the formatted tool caption without the ACP kind. Keep all diagnostics. */
private fun Activity.isLegacyThinkingMarker(): Boolean =
    kind == "tool" && status == "failed" && files.isEmpty() && detail.isBlank() &&
        title.trim().equals("Ошибка · thinking", ignoreCase = true)

private fun ExecutionResult?.summary(): String = when {
    this == null -> "Повтор прерван"
    !restored -> ""
    verification == ExecutionResult.Verification.CompileFailed -> "Ошибка сборки · 0%"
    quality == null -> assessmentGap() ?: "Нет оценки"
    else -> "Завершено · ${quality?.skillNumber()}%"
}

private val toolLabels = mapOf(
    "READ" to "Чтение файла",
    "EDIT" to "Правка файла",
    "DELETE" to "Удаление файла",
    "MOVE" to "Перемещение файла",
    "SEARCH" to "Поиск",
    "EXECUTE" to "Запуск команды",
    "THINK" to "Обработка задачи",
    "FETCH" to "Получение данных",
    "SWITCH_MODE" to "Смена режима",
    "OTHER" to "Вызов инструмента",
)

/** Older runs record only the operation type. Count consecutive calls without inventing commands or outcomes. */
private fun legacyActivity(log: List<String>): List<Activity> = buildList {
    var index = 0
    while (index < log.size) {
        val first = index
        val line = log[index++].trim()
        if (line.isBlank()) continue
        val operation = line.substringAfter(" · ")
        val tool = toolLabels[operation]
        if (tool != null) {
            while (index < log.size && log[index].trim() == line) index++
        }
        val phase = line.substringBefore(" · ", "").takeIf {
            it == "Исполнение" || it == "Оценка" || it == "Гипотезы"
        }.orEmpty()
        val count = index - first
        val name = tool ?: if (phase.isBlank()) line else operation
        add(Activity(
            id = "legacy-$first",
            phase = phase,
            kind = if (tool != null) "tool" else "stage",
            title = if (count > 1) "$name × $count" else name,
        ))
    }
}

private fun SkillState.promptLabel(stage: PromptStage?): String = when (stage) {
    PromptStage.Hypotheses -> "Промпт · Гипотезы"
    PromptStage.Criteria -> "Промпт · Критерии"
    PromptStage.Preparation -> "Промпт · Подготовка"
    else -> if (executingPrompt == null) "Исходная задача" else "Промпт · Исполнение"
}
