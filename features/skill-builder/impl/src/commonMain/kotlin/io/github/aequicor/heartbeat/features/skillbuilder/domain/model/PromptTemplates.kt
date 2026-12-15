package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

@Serializable
public data class PromptTemplates(
    val hypotheses: String,
    val criteria: String,
    val execution: String,
    val evaluation: String,
) {

    public operator fun get(stage: PromptStage): String = when (stage) {
        PromptStage.Hypotheses -> hypotheses
        PromptStage.Criteria -> criteria
        PromptStage.Execution -> execution
        PromptStage.Evaluation -> evaluation
    }

    public fun with(stage: PromptStage, text: String): PromptTemplates = when (stage) {
        PromptStage.Hypotheses -> copy(hypotheses = text)
        PromptStage.Criteria -> copy(criteria = text)
        PromptStage.Execution -> copy(execution = text)
        PromptStage.Evaluation -> copy(evaluation = text)
    }

    public companion object {

        public fun defaults(input: Experiment): PromptTemplates = PromptTemplates(
            hypotheses = input.initial(
                PromptStage.Hypotheses,
                "Ты проектируешь гипотезы для проверки настроек агента. НЕ выполняй задачу, не создавай " +
                    "файлы, не запускай команды и не вызывай инструменты. Только предложи варианты изменений " +
                    "инструкций или навыков. Ответ — строго JSON по контракту в конце.\n\n" +
                    "Определи, к какой группе похожих задач относится пример и почему в них повторяется ошибка. " +
                    "Предложи до \${params.remaining} разных улучшений инструкций или навыков агента. " +
                    "Общий лимит гипотез — \${params.hypothesis_limit}.\n\n" +
                    "Для каждого варианта укажи, когда применять правило, как оно меняет решение агента " +
                    "и на каких других примерах проверить его пользу. Избегай привязки к деталям одного " +
                    "примера, кроме требований Ожидаемого результата: их harness несёт безусловно. " +
                    "Сохрани исходный промпт исполнителя дословно.\n\n" +
                    "Каждая гипотеза — это harness для исполнителя: её файлы AGENTS.md/skills должны " +
                    "превращать выполнение Задачи в Ожидаемый результат. Поле prompt сохраняет исходную " +
                    "задачу дословно, поле files содержит harness, а description объясняет, почему этот " +
                    "harness приводит к ожидаемому результату.\n\n" +
                    "Исполнитель получает только дословный текст Задачи. Ожидаемый результат, ссылка на " +
                    "референс и вложения мастера ему не передаются, поэтому harness обязан нести их сам: " +
                    "впиши конкретные требования Ожидаемого результата и ссылку на референс прямо в файлы " +
                    "вместе с выписанными из неё поведениями. Правило, которое включается только «если " +
                    "пользователь пришлёт ссылку, скриншот или описание референса», не сработает ни разу: " +
                    "в запросе исполнителя их не будет.\n\n" +
                    "# Задача\n\${params.prompt}\n\n" +
                    "# Ожидаемый результат\n\${params.expected}\n\n" +
                    "Если передан вариант на доработку, уточни общее правило по замечаниям.\n\${refinement}",
            ),
            criteria = input.initial(
                PromptStage.Criteria,
                "Составь единые критерии для всех вариантов ниже, до \${params.remaining_criteria}. " +
                    "Для каждого укажи название, описание и 3–6 уровней выполнения: от «не выполнен» до " +
                    "«выполнен», с наблюдаемым описанием каждого уровня. Задай вес от 0,25 до 4 с шагом 0,25 " +
                    "(1 — обычная важность). Обязательным помечай только критерий, без которого результат " +
                    "нельзя принять, и укажи минимальный уровень допуска со второго. " +
                    "Оставь выбор решения исполнителю.\n\n" +
                    "Задача\n\${params.prompt}\n\nОжидаемый результат\n\${params.expected}\n\n" +
                    "# Гипотезы\n\${params.hypotheses}",
            ),
            execution = input.initial(
                PromptStage.Execution,
                "\${run.prompt}",
            ),
            evaluation = input.initial(
                PromptStage.Evaluation,
                "Оцени, как выполнена задача «\${params.prompt}». Основа оценки — \${evaluation.criteria}.\n\n" +
                    "Изучи \${execution.diff} и \${execution.response}.\n\n" +
                "Проверь, решена ли группа похожих проблем. Сопоставь исходный случай с другими условиями " +
                    "по тем же критериям. Отметь, где результат устойчив, где ошибка повторяется и где данных " +
                    "для вывода о переносе недостаточно.\n\n" +
                    "Для каждого критерия выбери один уровень по его шкале и обоснуй выбор наблюдениями. " +
                    "В обзоре опиши недостатки и предложи улучшения. " +
                    "Отделяй качество одного исполнения от вывода об эффективности навыка.",
            ),
        )

        // Materialize legacy context in the editable template. Rendering never adds it implicitly.
        private fun Experiment.initial(stage: PromptStage, text: String): String = buildList {
            add(text)
            if (rules.isNotEmpty()) add("\${rules}")
            val legacy = when (stage) {
                PromptStage.Hypotheses -> ""
                PromptStage.Execution -> executorRules
                PromptStage.Criteria, PromptStage.Evaluation -> evaluatorRules
            }
            if (legacy.isNotEmpty()) add(legacy.replace("\${", "\$\${"))
            if (attachments.isNotEmpty() || detailsFor(stage).attachments.isNotEmpty()) add("\${attachments}")
        }.joinToString("\n\n")
    }
}
