package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

public enum class PromptStage(val label: String) {
    Hypotheses("Гипотезы"),
    Criteria("Критерии"),
    Preparation("Подготовка"),
    Execution("Исполнение"),
    Evaluation("Оценка"),
    Refinement("Доработка");

    /** Only canonical keys appear in the insertion menu. Existing shorthand remains editable. */
    public val variables: Map<String, String> by lazy {
        buildMap {
            put("params.prompt", "Исходный промпт")
            put("params.expected", "Ожидаемый результат")
            if (this@PromptStage != Execution) put("params.instructions", "Дополнительные инструкции")
            put(PromptAttachments.Prompt, "Вложения промпта")
            put(PromptAttachments.Expected, "Вложения ожидаемого результата")
            put("params.hypothesis_limit", "Гипотез за раз")
            put("params.repeats", "Повторов")
            if (this@PromptStage == Execution || this@PromptStage == Evaluation) {
                put("run.prompt", "Промпт варианта")
                put("run.repeat", "Номер повтора")
                put("evaluation.criteria", "Критерии")
            }
            if (this@PromptStage == Criteria) {
                put("params.criteria_limit", "Лимит критериев")
                put("params.remaining_criteria", "Осталось критериев")
                put("criteria.existing", "Текущие критерии")
            }
            if (this@PromptStage == Preparation) {
                put("exclusions.existing", "Текущие исключения")
            }
            if (this@PromptStage == Evaluation) {
                put("execution.diff", "Изменения реализации")
                put("execution.response", "Ответ исполнителя")
                put("diagnostic", "Диагностика компилятора")
            }
            put(PromptAttachments.Stage, "Вложения этапа")
            put("params.remaining", "Максимум гипотез в ответе")
            if (this@PromptStage == Refinement) {
                put("hypothesis", "Гипотеза")
                put("feedback", "Замечания")
            }
            if (this@PromptStage == Execution || this@PromptStage == Evaluation) put("hypothesis", "Гипотеза")
        }
    }

    public fun variableLabel(key: String): String? = canonicalKey(key)?.let { variables[it] ?: legacyLabel(it) }

    internal fun canonicalKey(key: String): String? {
        val name = when (key) {
            "prompt" -> if ("run.prompt" in variables) "run.prompt" else "params.prompt"
            "original_prompt" -> "params.prompt"
            "params.examples" -> "params.instructions"
            "expected" -> "params.expected"
            "params.gypothis_limit" -> "params.hypothesis_limit"
            "repeat" -> "run.repeat"
            "criteria" -> "evaluation.criteria"
            "diff" -> "execution.diff"
            "response" -> "execution.response"
            else -> key
        }
        return name.takeIf { it in variables || acceptsLegacyKey(it) }
        }

        private fun acceptsLegacyKey(key: String): Boolean =
            (key == "refinement" && this == Hypotheses) || (key == "params.hypotheses" && this == Criteria)

    private fun legacyLabel(key: String): String? = when (key) {
        "refinement" -> "Данные для доработки"
        "params.hypotheses" -> "Гипотезы"
        else -> null
    }
}
