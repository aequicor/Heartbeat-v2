package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardRun
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.sameCriteria
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionEditsFrom
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A reversible, typed projection. Never interpret the human-readable explanation as an instruction. */
internal object AssistantDiff {

    private val json = Json {
        encodeDefaults = true
        prettyPrint = true
    }
    private val labels = mapOf(
        "name" to "Название", "rules" to "Правила", "prompt" to "Исходный промпт",
        "expected" to "Ожидаемый результат", "repeats" to "Повторы",
        "instructions" to "Дополнительные инструкции", "breakpoints" to "Точки остановки",
        "limit" to "Гипотез за раз", "criteriaLimit" to "Лимит критериев",
        "throughHypothesesEnabled" to "Сквозные гипотезы", "throughRepeatLimit" to "Лимит доработок",
        "sharedPreparation" to "Общая подготовка серии", "skipBaseline" to "Пропустить исходное окружение",
        "conflictPolicy" to "Конфликты в проекте",
        "engine" to "Движок", "model" to "Модель", "effort" to "Усилие",
        "executionMode" to "Доступ исполнителя", "executionOptions" to "Параметры исполнителя",
        "writeInProject" to "Запись в проект", "generation" to "Агент гипотез",
        "assistant" to "Агент эксперимента",
        "assessment" to "Оценщик", "criteriaAgent" to "Агент критериев", "preparation" to "Подготовка",
        "evaluatorRules" to "Правила оценщика", "executorRules" to "Правила исполнителя",
        "templates" to "Инструкции агентов", "transferId" to "Проверка на другой задаче",
        "promptDetails" to "Вложения задачи", "expectedDetails" to "Вложения результата",
        "criteriaDetails" to "Вложения критериев", "hypothesisDetails" to "Вложения гипотез",
        "preparationDetails" to "Вложения подготовки", "evaluatorDetails" to "Вложения оценки",
        "executorDetails" to "Вложения исполнения", "taskChecks" to "Проверки задачи",
        "verificationPlan" to "План проверки", "platform" to "Платформа",
    )
    private val variantFields = setOf("name", "prompt", "description", "files", "selected", "throughRepeatLimit")
    private val criterionFields = setOf("title", "description", "levels", "weight", "gate")
    private val systemFields = setOf(
        "drafts", "proposals", "resumeSnapshotId", "generationInputs", "transferRevision",
        "versionHistory", "quickHypothesisId", "revision", "id", "project", "hypotheses", "rubric", "restoreSelection",
    )

    private fun fields(input: Experiment): Map<String, JsonElement> = buildMap {
        putAll(json.encodeToJsonElement(input).jsonObject.filterKeys { it !in systemFields })
        input.hypotheses.forEach { item ->
            put("hypotheses/" + item.id, JsonObject(json.encodeToJsonElement(item).jsonObject.filterKeys {
                it in variantFields
            }))
        }
        input.rubric.criteria.forEach { item ->
            put("criteria/" + item.id, JsonObject(json.encodeToJsonElement(item).jsonObject.filterKeys {
                it in criterionFields
            }))
        }
    }

    private val captions = mapOf(
        "name" to "Название", "title" to "Название", "description" to "Описание", "prompt" to "Промпт",
        "selected" to "Включена", "weight" to "Вес", "gate" to "Порог", "levels" to "Уровни",
        "throughRepeatLimit" to "Лимит доработок", "files" to "Файлы", "engine" to "Движок",
        "attachments" to "Текстовые вложения", "deferred" to "Отложенное чтение",
        "model" to "Модель", "mode" to "Доступ", "options" to "Параметры", "effort" to "Усилие",
        "subagentEffort" to "Усилие субагентов", "baseline" to "Исходное окружение",
        "execution" to "Исполнение", "evaluation" to "Оценка", "criteria" to "Критерии",
        "preparation" to "Подготовка", "refinement" to "Доработка", "hypotheses" to "Гипотезы",
        "hypothesesSystem" to "Инструкции для гипотез",
    )

    private fun describe(item: JsonElement?): String = when (item) {
        null -> ""
        JsonNull -> "Не задано"
        is JsonPrimitive -> if (item.isString) item.content else when (item.content) {
            "true" -> "Да"
            "false" -> "Нет"
            else -> item.content
        }
        is JsonArray -> item.mapIndexed { index, entry ->
            val label = if (entry is JsonObject && "managedPath" in entry) {
                entry["name"]?.jsonPrimitive?.content.orEmpty()
            } else describe(entry)
            "${index + 1}. $label"
        }.joinToString("\n")
        is JsonObject -> describeFields(item)
    }

    private fun describeFields(item: JsonObject): String =
        item.entries.joinToString("\n") { (name, field) ->
            val value = if (name == "files" && field is JsonObject) {
                field.entries.joinToString("\n") { (path, content) ->
                    val text = if (content == JsonNull) "Удалить файл" else describe(content)
                    path + (if ('\n' in text) "\n" else " · ") + text
                }
            } else describe(field)
            (captions[name] ?: name) + (if ('\n' in value) "\n" else " · ") + value.ifBlank { "—" }
        }

    private fun label(key: String, item: JsonElement?): String = when {
        key.startsWith("hypotheses/") -> "Гипотеза · " + item?.jsonObject?.get("name")?.jsonPrimitive?.content
        key.startsWith("criteria/") -> "Критерий · " + item?.jsonObject?.get("title")?.jsonPrimitive?.content
        else -> labels[key] ?: key
    }

    /** Compare with the saved experiment, including edits accumulated before the final command. */
    fun canReview(base: Experiment, reply: WizardReply): Boolean {
        if (reply.run != WizardRun.None || reply.applyResult != null) return true
        val draft = reply.draft.versionEditsFrom(base)
        return fieldChanges(base, reply.copy(draft = draft)).isNotEmpty()
    }

    fun review(
        base: Experiment,
        reply: WizardReply,
        skipped: Set<String>,
        source: ExecutionSnapshot?,
    ): AssistantProposal {
        val changes = fieldChanges(base, reply)
        if (reply.skipPromptOnly) {
            val names = reply.draft.hypotheses.filter { it.id in skipped }.joinToString { it.name }
            changes.add(AssistantChange(
                "filter", "Только для этой серии", "", "Пропустить: " + names.ifEmpty { "нет подходящих гипотез" },
                reason = "Меняется только промпт. Сохранённый выбор останется прежним.", action = true,
            ))
        }
        if (reply.run != WizardRun.None) changes.add(runChange(reply, skipped))
        if (reply.applyResult != null) changes.add(applicationChange(reply, checkNotNull(source)))
        require(changes.isNotEmpty()) { "В предложении нет изменений." }
        val evidence = if (reply.run == WizardRun.Publish) source?.let(::trialEvidence) else null
        return AssistantProposal(
            Uuid.random().toString(), changes, reply.message, evidence,
            clearsHistory = !base.rubric.sameCriteria(reply.draft.rubric),
        )
    }

    private fun fieldChanges(base: Experiment, reply: WizardReply): MutableList<AssistantChange> {
        val old = fields(base)
        val next = fields(reply.draft)
        return (old.keys + next.keys).mapNotNull { key ->
            val value = next[key]
            val kind = key.substringBefore('/')
            val id = key.substringAfter('/')
            val previous = base.hypotheses.firstOrNull { it.id == id }?.version
            val nextVersion = reply.draft.hypotheses.firstOrNull { it.id == id }?.version
            val version = if (kind == "hypotheses" && previous != nextVersion && nextVersion != null) {
                " · v$nextVersion"
            } else ""
            if (old[key] == value && version.isEmpty()) return@mapNotNull null
            AssistantChange(
                key, label(key, value ?: old[key]) + version, describe(displayFields(old[key], key)),
                describe(displayFields(value, key)),
                reason = reply.reasons[key] ?: reply.reasons[kind].orEmpty(),
                editor = json.editor(value),
                editable = value != null && value != JsonNull && !key.endsWith("Details") &&
                    key !in setOf("transferId", "taskChecks", "verificationPlan", "writeInProject"),
            )
        }.toMutableList()
    }

    private fun runChange(reply: WizardReply, skipped: Set<String>): AssistantChange {
        val text = when (reply.run) {
            WizardRun.Start -> "Запустить эксперимент и добавить отчёт в историю"
            WizardRun.Publish -> "Сделать готовый отчёт основным · без повторного запуска"
            WizardRun.Resume -> "Продолжить серию"
            WizardRun.ResumeEvaluation -> "Продолжить оценку"
            WizardRun.Stop -> "Остановить текущий запуск"
            WizardRun.None -> error("Нет действия")
        }
        val scope = if (reply.run == WizardRun.Start || reply.run == WizardRun.Publish) {
            reply.draft.executionVariants.filterNot { it?.id in skipped }
                .joinToString { card -> card?.let { "${it.name} · v${it.version}" } ?: "Исходное окружение" }
        } else ""
        val reason = listOfNotNull(reply.reasons["run"], scope.takeIf { it.isNotEmpty() }).joinToString(" · ")
        return AssistantChange("run", "Действие", "", text, reason, action = true)
    }

    private fun applicationChange(reply: WizardReply, snapshot: ExecutionSnapshot): AssistantChange {
        val result = snapshot.results.single { it.id == reply.applyResult }
        val variant = checkNotNull(snapshot.applicableVariant(result)) { "Нет проверенных файлов для применения." }
        val before = checkNotNull(result.artifacts).configurationBefore
        val explanation = listOfNotNull(
            reply.reasons["applyResult"] ?: reply.message,
            "Версия ${variant.version} · Повтор ${result.number}",
            result.regressions.takeIf { it.isNotEmpty() }?.joinToString(),
        ).joinToString("\n")
        return AssistantChange(
            "apply", "Применить в проект · " + variant.name,
            variant.files.keys.joinToString("\n\n") { it + "\n" + (before[it] ?: "Нет файла") },
            variant.files.entries.joinToString("\n\n") { (path, text) -> path + "\n" + (text ?: "Удалить файл") },
            reason = explanation, action = true,
        )
    }

    fun edit(plan: AssistantPlan, action: SkillAction.Assistant.Edit): WizardReply {
        val permitted = plan.view.changes.associateBy { it.id }
        require(plan.view.id == action.id && action.excluded.all { it in permitted })
        require(action.values.keys.all { permitted[it]?.editable == true })
        val result = editedInput(plan, action)
        val draft = plan.reply.draft
        val run = if ("run" in action.excluded) WizardRun.None else plan.reply.run
        val skip = run != WizardRun.None && "filter" !in action.excluded && plan.reply.skipPromptOnly
        val stale = !result.sameInputs(draft) || skip != plan.reply.skipPromptOnly
        return plan.reply.copy(
            draft = result, skipPromptOnly = skip,
            run = if (stale && run == WizardRun.Publish) WizardRun.Start else run,
            applyResult = plan.reply.applyResult.takeIf {
                (run == WizardRun.Publish || plan.reply.run == WizardRun.None) && !stale && "apply" !in action.excluded
            },
        )
    }

    private fun editedInput(plan: AssistantPlan, action: SkillAction.Assistant.Edit): Experiment {
        val draft = plan.reply.draft
        val previous = json.encodeToJsonElement(plan.base).jsonObject
        val next = json.encodeToJsonElement(draft).jsonObject.toMutableMap()
        val type = fields(draft)
        val edit = action.values.filterKeys { it !in action.excluded }.mapValues { (key, text) ->
            val field = type.getValue(key)
            field.parseEdit(text)
        }
        for (key in type.keys.filterNot { '/' in it }) {
            if (key in action.excluded) next[key] = previous.getValue(key)
            else if (key in edit) next[key] = edit.getValue(key)
        }
        if ("transferId" in action.excluded) next["transferRevision"] = previous.getValue("transferRevision")
        fun rows(kind: String, old: JsonArray, proposed: JsonArray, allowed: Set<String>): JsonArray {
            fun id(e: JsonElement) = kind + "/" + e.jsonObject.getValue("id").jsonPrimitive.content
            val originals = old.associateBy(::id)
            val retained = proposed.mapNotNull { row ->
                val key = id(row)
                if (key in action.excluded) return@mapNotNull originals[key]
                val patch = edit[key]?.jsonObject ?: return@mapNotNull row
                require(patch.keys.all { it in allowed }) { "Недопустимое поле карточки." }
                JsonObject(row.jsonObject + patch)
            }.toMutableList()
            old.forEachIndexed { index, row ->
                if (id(row) in action.excluded && proposed.none { id(it) == id(row) }) {
                    retained.add(index.coerceAtMost(retained.size), row)
                }
            }
            return JsonArray(retained)
        }
        next["hypotheses"] = rows("hypotheses", previous.getValue("hypotheses").jsonArray,
            next.getValue("hypotheses").jsonArray, variantFields)
        val rubric = next.getValue("rubric").jsonObject
        val criteria = rows("criteria", previous.getValue("rubric").jsonObject.getValue("criteria").jsonArray,
            rubric.getValue("criteria").jsonArray, criterionFields)
        next["rubric"] = JsonObject(rubric + ("criteria" to criteria))
        val changed = json.decodeFromJsonElement<Experiment>(JsonObject(next))
        return changed.copy(rubric = if (changed.rubric.criteria == plan.base.rubric.criteria) plan.base.rubric
        else changed.rubric.copy(version = plan.base.rubric.version + 1))
    }
}

private const val EvidencePreview = 500

/** Keep the full attachment payload for approval. Empty legacy fields add nothing to an image diff. */
private fun displayFields(value: JsonElement?, key: String): JsonElement? {
    if (!key.endsWith("Details") || value !is JsonObject) return value
    return JsonObject(value.filterValues { item ->
        when (item) {
            is JsonArray -> item.isNotEmpty()
            is JsonObject -> item.isNotEmpty()
            else -> true
        }
    })
}

private fun Json.editor(item: JsonElement?): String = when (item) {
    null, JsonNull -> ""
    is JsonPrimitive -> item.content
    else -> encodeToString(JsonElement.serializer(), item)
}

private fun JsonElement.parseEdit(text: String): JsonElement =
    if (this is JsonPrimitive && isString) JsonPrimitive(text) else Json.parseToJsonElement(text)

private fun trialEvidence(source: ExecutionSnapshot): String =
    source.results.joinToString("\n\n") { result ->
        val variant = source.variantFor(result)
        buildString {
            append(variant?.name ?: "Исходное окружение")
            if (variant != null) append(" · версия ${variant.version}")
            append(" · повтор ${result.number} · ")
            append(result.quality?.let { "${it.toInt()}%" } ?: "без оценки")
            result.evidence.forEachIndexed { index, reason ->
                append("\n")
                append(source.criteria.getOrNull(index) ?: "Критерий")
                append(" — ")
                append(reason.take(EvidencePreview))
            }
            if (result.regressions.isNotEmpty()) append("\nРегрессии: " + result.regressions.joinToString())
        }
    }
