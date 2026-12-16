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

        internal const val MaxAgentLines = 6
        internal const val MaxAgentCharacters = 600

        public fun defaults(input: Experiment): PromptTemplates = PromptTemplates(
            hypotheses = input.initial(
                PromptStage.Hypotheses,
                "Предложи изменения промпта или правил агента. НЕ выполняй задачу, не создавай файлы, " +
                    "не запускай команды и не вызывай инструменты. Ответ — JSON по контракту в конце.\n\n" +
                    "Определи класс задач и причину повторяющейся ошибки. Предложи разные способы предупредить её. " +
                    "Вариантов в этом ответе — до \${params.remaining}, общий лимит — \${params.hypothesis_limit}.\n" +
                    "Каждая гипотеза проверяет одно изменение поведения. В description кратко опиши причину, " +
                    "ожидаемый эффект, другой пример для проверки и случай, когда правило применять нельзя.\n\n" +
                    "В prompt верни полный текст для исполнителя. Можно уточнить исходный промпт, изменить " +
                    "инструкции в files или совместить оба изменения. Сохрани цель и ограничения задачи. " +
                    "Если меняешь только файлы, оставь промпт без изменений. " +
                    "Ожидаемый результат и вложения нужны для анализа. Выведи из них общий принцип выбора " +
                    "и способ проверки. Не переноси в файлы решение примера, названия экранов, цитаты, " +
                    "пути из задания, ссылки на референсы, детали прогона и оценки.\n" +
                    "В AGENTS.md оставь только короткое общее правило или условие подключения навыка. " +
                    "Повторяемую процедуру вынеси в SKILL.md, не дублируй её в AGENTS.md. " +
                    "Формулируй наблюдаемые условия и действия. Если данных мало, укажи, как это обнаружить " +
                    "и что проверить по доступным данным. Не утверждай, что видел файлы или выполнил проверки.\n\n" +
                    "# Задача\n\${params.prompt}\n\n" +
                    "# Ожидаемый результат\n\${params.expected}\n\n" +
                    "При доработке используй prompt и files выбранной версии. Верни вариант целиком. " +
                    "Не добавляй историю и результаты проверки в промпт и инструкции. " +
                    "Перед ответом проверь, сработает ли правило для другого проекта без материалов примера.\n" +
                    "\${refinement}",
            ),
            criteria = input.initial(
                PromptStage.Criteria,
                "Составь единые критерии для всех вариантов ниже, до \${params.remaining_criteria}. " +
                    "Для каждого укажи название, описание и 3–6 уровней выполнения: от «не выполнен» до " +
                    "«выполнен», с наблюдаемым описанием каждого уровня. Задай вес от 0,25 до 4 с шагом 0,25 " +
                    "(1 — обычная важность). Обязательным помечай только критерий, без которого результат " +
                    "нельзя принять, и укажи минимальный уровень допуска со второго. " +
                    "Отдельно составь независимые проверки по исходному проекту и примерам пользователя. " +
                    "Проверь основной дефект, соседнее состояние и случай, в котором поведение должно сохраниться. " +
                    "Для интерфейса изучи доступные тесты, выбери воспроизводимые состояния с setContent и " +
                    "проверь число видимых сообщений после нужного действия. Не редактируй файлы. " +
                    "Проверь переносимость правила. Включи наблюдаемый результат на другом примере и " +
                    "контрпример, в котором правило не должно сработать. Оставь выбор решения исполнителю.\n\n" +
                    "Задача\n\${params.prompt}\n\nОжидаемый результат\n\${params.expected}\n\n" +
                    "# Гипотезы\n\${params.hypotheses}",
            ),
            // Retained solely for decoding previously saved instruction sets.
            execution = "",
            evaluation = input.initial(
                PromptStage.Evaluation,
                "Независимо оцени выполнение задачи по заданным критериям. Для каждого выбери один уровень " +
                    "и обоснуй его конкретными наблюдениями. Отдели проверенные факты от предположений. " +
                    "Учитывай результаты проверок проекта и предоставленные кадры. Не заявляй, что видел " +
                    "изображение, если его нет. Опиши проверенный сценарий, контрпример и " +
                    "оставшиеся риски. Не делай вывод о переносе без доказательств на другом примере.\n\n" +
                    "Задача\n\${params.prompt}\n\nОжидаемый результат\n\${params.expected}\n\n" +
                    "Критерии\n\${evaluation.criteria}\n\nИзменения реализации\n\${execution.diff}",
            ),
        )

        // Materialize legacy context in the editable template. Rendering never adds it implicitly.
        private fun Experiment.initial(stage: PromptStage, text: String): String = buildList {
            add(text)
            if (rules.isNotEmpty()) add("\${rules}")
            val legacy = when (stage) {
                PromptStage.Hypotheses -> ""
                PromptStage.Execution -> ""
                PromptStage.Criteria, PromptStage.Evaluation -> evaluatorRules
            }
            if (legacy.isNotEmpty()) add(legacy.replace("\${", "\$\${"))
            if (attachments.isNotEmpty() || detailsFor(stage).attachments.isNotEmpty()) add("\${attachments}")
        }.joinToString("\n\n")
    }
}
