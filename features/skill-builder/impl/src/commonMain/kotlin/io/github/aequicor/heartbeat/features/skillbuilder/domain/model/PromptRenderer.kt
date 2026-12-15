package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

private val Placeholder = Regex("""\$\$?\{([A-Za-z_][A-Za-z0-9_.]*)\}""")

internal fun Experiment.includes(stage: PromptStage, key: String): Boolean =
    Placeholder.findAll(prompts[stage]).any { token ->
        !token.value.startsWith("\$\$") && stage.canonicalKey(token.groupValues[1]) == key
    }

/** Preview labels are UI-only. A later step can depend entirely on values supplied by the current run. */
internal fun Experiment.hasRunPrompt(stage: PromptStage): Boolean {
    val message = render(stage)
    return message.body.isNotBlank() || message.substitutions.any { it.kind == PromptMessage.Kind.Pending }
}

/** Single pass: text supplied by a user, a file or another agent never becomes part of the template. */
internal fun Experiment.renderPrompt(
    stage: PromptStage,
    context: PromptContext,
    preview: Boolean,
): PromptMessage {
    val values = PromptValues(this, stage, context, preview)
    val source = prompts[stage]
    val substitutions = mutableListOf<PromptMessage.Substitution>()
    val body = buildString {
        var cursor = 0
        for (token in Placeholder.findAll(source)) {
            append(source, cursor, token.range.first)
            cursor = token.range.last + 1
            if (token.value.startsWith("\$\$")) {
                append(token.value.drop(1))
            } else {
                val key = token.groupValues[1]
                val start = length
                val kind = values.append(this, key, token.value)
                substitutions += PromptMessage.Substitution(key, start, length, kind)
            }
        }
        append(source, cursor, source.length)
    }
    val limit = if (stage == PromptStage.Criteria) values.capacity else values.remaining
    val contract = stage.outputContract(limit, context.rubric?.criteria?.size ?: context.criteria?.size)
    return PromptMessage(body, contract, values.files.toMap(), substitutions)
}

private class PromptValues(
    private val input: Experiment,
    private val stage: PromptStage,
    private val context: PromptContext,
    private val preview: Boolean,
) {

    val files = mutableMapOf<String, String>()
    val remaining = if (stage == PromptStage.Hypotheses && context.refinement != null) 1 else input.remainingGeneration
    val capacity = if (stage == PromptStage.Criteria) {
        if (context.existingCriteria != null) input.remainingCriteria else input.criteriaLimit
    } else {
        0
    }
    private val sources by lazy { input.stageAttachments(stage) }
    private val rendered = mutableMapOf<String, String>()
    private val variant = context.variant.takeIf { stage == PromptStage.Execution || stage == PromptStage.Evaluation }

    fun append(body: StringBuilder, key: String, token: String): PromptMessage.Kind {
        val name = stage.canonicalKey(key)
        val value = name?.let(::resolve)
        val kind = when {
            name == null -> PromptMessage.Kind.Unknown
            value == null -> PromptMessage.Kind.Pending
            value.isBlank() -> PromptMessage.Kind.Empty
            else -> PromptMessage.Kind.Value
        }
        val text = if (name == null) token else value.orEmpty()
        if (preview) body.append(previewText(kind, key, text)) else body.append(text)
        return kind
    }

    private fun previewText(kind: PromptMessage.Kind, key: String, value: String): String {
        val label = stage.variableLabel(key)
        return when (kind) {
            PromptMessage.Kind.Unknown -> "Неизвестно · $value"
            PromptMessage.Kind.Empty -> "Пустое поле · $label"
            PromptMessage.Kind.Pending -> when (key) {
                "refinement" -> "[Данные появятся при доработке]"
                "hypothesis" -> "[Исходное окружение, без гипотезы]"
                else -> "При запуске · $label"
            }
            PromptMessage.Kind.Value -> value
        }
    }

    private fun resolve(name: String): String? = when (name) {
        "rules" -> input.rules
        "params.prompt" -> input.prompt
        "params.expected" -> input.expected
        "params.criteria_limit" -> input.criteriaLimit.toString()
        "params.remaining_criteria" -> capacity.toString()
        "params.hypothesis_limit" -> input.limit.toString()
        "params.remaining" -> remaining.toString()
        "params.repeats" -> input.repeats.toString()
        "params.hypotheses" -> input.hypotheses.takeIf { it.isNotEmpty() }?.criteriaText()
        "criteria.existing" -> context.existingCriteria
            ?.mapIndexed { index, text -> "${index + 1}. $text" }
            ?.joinToString("\n")
        PromptAttachments.Prompt, PromptAttachments.Expected, PromptAttachments.Stage ->
            rendered.getOrPut(name) { attachmentData(name) }
        else -> runData(name)
    }

    private fun runData(name: String): String? = when (name) {
        "run.prompt" -> variant?.prompt ?: input.prompt.takeUnless { preview && context.repeatNumber == null }
        "refinement" -> context.refinement?.details(refining = true)
        "hypothesis" -> variant?.details(refining = false) ?: if (preview) null else "null"
        "run.repeat" -> context.repeatNumber?.toString()
        "evaluation.criteria" -> rubricText()
        "execution.diff" -> context.diff
        "execution.response" -> context.response
        "diagnostic" -> context.diagnostic
        else -> error("Неизвестный параметр $name")
    }

    private fun rubricText(): String? = context.rubric?.criteria?.mapIndexed { index, criterion ->
        buildString {
            append("${index + 1}. ${criterion.title}")
            if (criterion.description.isNotBlank()) append(" — ${criterion.description}")
            append("\n   Вес ${criterion.weight.weightText()}")
            criterion.gate?.let { append(", допуск не ниже $it/${criterion.levels.size}") }
            criterion.levels.forEachIndexed { levelIndex, description ->
                val level = levelIndex + 1
                append("\n   $level/${criterion.levels.size} · ")
                append(CriterionLevels.value(criterion.levels.size, level).valueText())
                append(" — ${CriterionLevels.label(criterion.levels.size, level)}")
                if (description.isNotBlank()) append(": $description")
            }
        }
    }?.joinToString("\n")
        ?: context.criteria?.mapIndexed { index, item -> "${index + 1}. $item" }?.joinToString("\n")

    private fun attachmentData(field: String): String {
        val scoped = sources.getValue(field)
        if (scoped.attachments.isEmpty()) return ""
        val text = scoped.attachments.filterKeys { it !in scoped.deferred }
        val paths = scoped.deferred.associateWith { name ->
            require(name in scoped.attachments) { "Вложение для передачи файлом отсутствует." }
            if (preview) "[Имя файла при отправке]" else {
                ".attachment-${Uuid.random()}.txt".also { files[attachmentKey(field, name)] = it }
            }
        }
        return buildJsonObject {
            if (text.isNotEmpty()) put("text", Json.encodeToJsonElement(text))
            if (paths.isNotEmpty()) put("files", Json.encodeToJsonElement(paths))
        }.toString()
    }
}

private fun Hypothesis.details(refining: Boolean): String = buildJsonObject {
    put("name", this@details.name)
    put("prompt", prompt)
    put("description", description)
    put("files", Json.encodeToJsonElement(files))
    if (refining) {
        put("conversation", Json.encodeToJsonElement(conversation))
        put("draft", draft.orEmpty())
        put("attachments", Json.encodeToJsonElement(attachments))
    }
}.toString()

private fun List<Hypothesis>.criteriaText(): String = mapIndexed { index, hypothesis ->
    buildString {
        append("${index + 1}. ${hypothesis.name}")
        if (hypothesis.description.isNotBlank()) append("\n   ${hypothesis.description}")
        if (hypothesis.files.isNotEmpty()) {
            append("\n   Файлы harness: ${hypothesis.files.keys.sorted().joinToString()}")
        }
    }
}.joinToString("\n")

private fun Double.valueText(): String {
    val rounded = (this * 100).roundToInt() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}

private fun Double.weightText(): String =
    if (this % 1.0 == 0.0) toInt().toString() else toString()

/** Parsing constraints only. Task instructions live in the editable stage templates. */
private fun PromptStage.outputContract(limit: Int, count: Int?): String = when (this) {
    PromptStage.Execution ->
        "Не используй JSON-файлы прошлых запусков как источник контекста. " +
            "Работай с текущим состоянием проекта и этой задачей."
    PromptStage.Hypotheses ->
        "КРИТИЧЕСКИ ВАЖНО: ответ — только JSON-массив, без Markdown, заголовков, списков и пояснений. " +
            "Первый символ ответа — [, последний — ]. Не используй ``` и не повторяй # Задача или " +
            "# Ожидаемый результат. Не создавай файлы для ответа и не читай JSON-файлы прошлых запусков. " +
            "Каждая гипотеза — harness: её files должны превращать выполнение Задачи в Ожидаемый результат. " +
            "Исполнитель получает только дословный текст Задачи: Ожидаемый результат и вложения мастера " +
            "ему не передаются. Поэтому files обязаны сами содержать конкретные требования Ожидаемого " +
            "результата и ссылку на референс; правило «если пользователь пришлёт ссылку или скриншот» " +
            "не сработает ни разу. " +
            "Формат ответа — JSON-массив до $limit объектов. Поля name, prompt и description — строки. " +
            "Необязательное поле files — объект с ключами AGENTS.md или skills/<имя>/SKILL.md " +
            "и строковыми значениями либо null для удаления."
    PromptStage.Criteria ->
        "Верни JSON в ответе, не создавай файлы и не читай JSON-файлы прошлых запусков. " +
            "Формат ответа — JSON-объект с полем criteria: массив до $limit объектов. " +
            "Поля объекта — title и description (строки), levels (массив из 3–6 непустых строк " +
            "от «не выполнен» к «выполнен»), weight (число от 0.25 до 4 с шагом 0.25), " +
            "gate (необязательное целое от 2 до числа уровней)."
    PromptStage.Evaluation -> {
        val length = count?.let { "ровно $it" } ?: "по числу критериев"
        "Формат ответа — JSON-объект. Поле rows — массив объектов ($length), по одному на каждый критерий. " +
            "Поля строки — id (номер критерия с 1), level (целое от 1 до числа уровней этого критерия " +
            "или null), evidence (непустая строка). " +
            "Поле reportMarkdown — строка в Markdown. Поля checks и regressions — массивы строк. " +
            "Поле compilation — строка passed, failed или unknown. Поле compilerError — строка при failed. " +
            "Оценивай только переданные diff и response; не используй JSON-файлы прошлых запусков."
    }
}
