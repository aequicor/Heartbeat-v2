package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

@Serializable
public data class PromptTemplates(
    val hypotheses: String,
    val criteria: String,
    val execution: String,
    val evaluation: String,
    val hypothesesSystem: String? = null,
    val refinement: String? = null,
    val preparation: String = "",
) {

    public operator fun get(stage: PromptStage): String = when (stage) {
        PromptStage.Hypotheses -> compose(hypothesesSystem, hypotheses)
        PromptStage.Criteria -> criteria
        PromptStage.Preparation -> preparation
        PromptStage.Execution -> execution
        PromptStage.Evaluation -> evaluation
        PromptStage.Refinement -> compose(hypothesesSystem, refinement)
    }

    public fun with(stage: PromptStage, text: String): PromptTemplates = when (stage) {
        PromptStage.Hypotheses -> copy(hypotheses = text)
        PromptStage.Criteria -> copy(criteria = text)
        PromptStage.Preparation -> copy(preparation = text)
        PromptStage.Execution -> copy(execution = text)
        PromptStage.Evaluation -> copy(evaluation = text)
        PromptStage.Refinement -> copy(refinement = text)
    }

    public companion object {

        internal const val MaxAgentLines = 6
        internal const val MaxAgentCharacters = 600

        public fun defaults(input: Experiment): PromptTemplates = PromptTemplates(
            hypotheses = generationDefault(),
            criteria = input.initial(PromptStage.Criteria, criteriaDefault()),
            preparation = input.initial(PromptStage.Preparation, preparationDefault()),
            // Retained solely for decoding previously saved instruction sets.
            execution = "",
            evaluation = input.initial(
                PromptStage.Evaluation,
                "Независимо оцени выполнение задачи по заданным критериям прямо в проекте после исполнения. " +
                    "Для каждого критерия выбери один уровень и обоснуй его конкретными наблюдениями. " +
                    "Обоснование делай лаконичным: 1–2 предложения, только ключевые проверенные факты " +
                    "и важные наблюдения, без пересказа кода и второстепенных деталей. " +
                    "Проверяй критерии и работоспособность доступными инструментами и командами, собирай " +
                    "подтверждающие изображения для пользователя. Не редактируй файлы проекта. " +
                    "Отдели проверенные факты от предположений. Не заявляй, что видел изображение, если его " +
                    "нет. Опиши проверенный сценарий, контрпример и оставшиеся риски. Не делай вывод о " +
                    "переносе без доказательств на другом примере.\n\n" +
                    "<задача>\n\${params.prompt}\n</задача>\n\n" +
                    "<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>\n\n" +
                    "<критерии>\n\${evaluation.criteria}\n</критерии>\n\n" +
                    "<изменения_реализации>\n\${execution.diff}\n</изменения_реализации>",
            ),
            hypothesesSystem = input.initial(PromptStage.Hypotheses, systemDefault()),
            refinement = refinementDefault(),
        )

        // Materialize legacy context in the editable template. Rendering never adds it implicitly.
        private fun Experiment.initial(stage: PromptStage, text: String): String = buildList {
            add(text)
            if (rules.isNotEmpty()) add("\${rules}")
            val legacy = when (stage) {
                PromptStage.Hypotheses -> ""
                PromptStage.Preparation -> ""
                PromptStage.Execution -> ""
                PromptStage.Refinement -> ""
                PromptStage.Criteria, PromptStage.Evaluation -> evaluatorRules
            }
            if (legacy.isNotEmpty()) add(legacy.replace("\${", "\$\${"))
            if (attachments.isNotEmpty() || detailsFor(stage).attachments.isNotEmpty()) add("\${attachments}")
        }.joinToString("\n\n")
    }
}

public fun PromptTemplates.hypothesis(part: HypothesisPromptPart): String = when (part) {
    HypothesisPromptPart.System -> hypothesesSystem.orEmpty()
    HypothesisPromptPart.Generation -> hypotheses
    HypothesisPromptPart.Refinement -> refinement.orEmpty()
}

public fun PromptTemplates.withHypothesis(part: HypothesisPromptPart, text: String): PromptTemplates = when (part) {
    HypothesisPromptPart.System -> copy(hypothesesSystem = text)
    HypothesisPromptPart.Generation -> copy(hypotheses = text)
    HypothesisPromptPart.Refinement -> copy(refinement = text)
}

private fun compose(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString("\n\n")

private fun systemDefault(): String =
    "Ты — агент гипотез: проектируешь настройки харнесса агента исполнения.\n\n" +
        "# Глоссарий\n" +
        "- Исходный промпт — текст задачи, который получает агент исполнения.\n" +
        "- Агент исполнения — ИИ-агент, который выполняет исходный промпт.\n" +
        "- Ожидаемый результат — требуемый результат выполнения исходного промпта.\n" +
        "- Харнесс ИИ-агента — всё, что управляет поведением агента исполнения вокруг исходного " +
        "промпта: сам исходный промпт, AGENTS.md, скилы, хуки, скрипты и другие возможности и " +
        "настройки агента исполнения.\n" +
        "- Изменяемая часть харнесса — исходный промпт и файлы инструкций: AGENTS.md и " +
        "skills/<имя>/SKILL.md.\n" +
        "- Настройка харнесса — изменение его элементов, которое ожидаемо приводит исходный " +
        "промпт к ожидаемому результату, как интерполяция между исходным промптом и " +
        "ожидаемым результатом.\n" +
        "- Гипотеза — вариант настройки харнесса, проверяющий одно изменение поведения.\n" +
        "- Класс задач — область, к которой относится исходный промпт. Гипотеза настраивает харнесс " +
        "для класса задач, а исходный промпт — проверочный пример.\n" +
        "- Замечания — проблемы гипотезы или запрос на её доработку.\n\n" +
        "# Ограничения\n" +
        "НЕ выполняй задачу за исполнителя, не создавай и не изменяй файлы проекта. " +
        "Перед ответом изучи проект доступными инструментами чтения и поиска, чтобы опираться " +
        "на его реальное состояние, существующие правила и код. Не запускай команды, изменяющие проект. " +
        "Настройка харнесса должна быть переносимой: работать для класса задач, а не только для конкретного " +
        "исходного промпта, и предусматривать самопроверку результата агентом исполнения доступными ему " +
        "средствами, включая визуальную проверку для визуальных результатов. " +
        "Ответ — JSON по контракту в конце."

private fun criteriaDefault(): String =
    "Ты — агент критериев: составляешь критерии оценки результата.\n\n" +
        "# Глоссарий\n" +
        "- Исходный промпт — текст задачи, который получает агент исполнения.\n" +
        "- Ожидаемый результат — требуемый результат выполнения исходного промпта.\n" +
        "- Критерий — наблюдаемое свойство результата с уровнями выполнения и весом.\n\n" +
        "Составь критерии оценки результата по исходному промпту и ожидаемому результату. " +
        "Критерии описывают наблюдаемое свойство результата, а не способ решения.\n\n" +
        "<исходный_промпт>\n\${params.prompt}\n</исходный_промпт>\n\n" +
        "<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>\n\n" +
        "# Ограничения\n" +
        "НЕ выполняй задачу и не редактируй файлы. Ответ — JSON по контракту в конце."

private fun preparationDefault(): String =
    "Ты — агент подготовки эксперимента: определяешь, какие папки и файлы проекта не относятся " +
        "к логике задачи и должны быть исключены из снимка восстановления и отчёта об изменениях.\n\n" +
        "# Глоссарий\n" +
        "- Исходный промпт — текст задачи, который получит агент исполнения.\n" +
        "- Исключение — относительный путь проекта, который не попадает в снимок и отчёт мастера.\n\n" +
        "Изучи проект доступными инструментами чтения и поиска. Предложи только существующие папки " +
        "или файлы, которые создаются сборкой, кэшами, инструментами или временными процессами " +
        "либо являются крупными бинарными артефактами и не влияют на логику задачи. Не предлагай " +
        "исходный код, AGENTS.md, skills, служебную папку .heartbeat, пути вне проекта и уже " +
        "исключённые пути. Список должен быть коротким: только действительно необходимые исключения.\n\n" +
        "<исходный_промпт>\n\${params.prompt}\n</исходный_промпт>\n\n" +
        "<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>\n\n" +
        "<уже_исключено>\n\${exclusions.existing}\n</уже_исключено>\n\n" +
        "# Ограничения\n" +
        "НЕ выполняй задачу, не создавай и не изменяй файлы проекта. Не запускай команды, изменяющие проект. " +
        "Ответ — JSON по контракту в конце."

private fun generationDefault(): String =
    "Предложи разные настройки харнесса, закрывающие разрыв между исходным промптом и " +
        "ожидаемым результатом. Вариантов — до \${params.remaining}, общий лимит — " +
        "\${params.hypothesis_limit}. В description опиши, на что опирается гипотеза, " +
        "ожидаемый эффект, другой пример для проверки и случай, когда правило не применять. " +
        "Исходный промпт — проверочный пример класса задач: формулируй AGENTS.md и навыки как " +
        "переносимые правила для этого класса задач, а не только под конкретный пример или " +
        "формулировку исходного промпта. Небольшая правка исходного промпта и другой пример той же " +
        "области должны применять те же правила; конкретные требования ожидаемого результата и " +
        "референс переноси в общие правила класса. Предусмотри в правилах самопроверку результата " +
        "агентом исполнения до завершения работы доступными ему средствами, включая визуальную " +
        "проверку для визуальных результатов, если это применимо.\n\n" +
        "<исходный_промпт>\n\${params.prompt}\n</исходный_промпт>\n\n" +
        "<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>"

private fun refinementDefault(): String =
    "Доработай гипотезу целиком: сохрани исходные prompt, description и files, меняй только нужное " +
        "по замечаниям и верни один вариант. В AGENTS.md верни полную итоговую добавку гипотезы, " +
        "сохраняя её прежние правила, если замечания не просят их убрать. Сохраняй переносимость " +
        "правил для класса задач: не привязывай их к конкретному примеру из исходного промпта, " +
        "если замечания не требуют обратного, и сохраняй самопроверку результата агентом исполнения. " +
        "Описание гипотезы обнови по сути, не заменяй его пересказом последнего замечания.\n\n" +
        "<гипотеза>\n\${hypothesis}\n</гипотеза>\n\n" +
        "<замечания>\n\${feedback}\n</замечания>\n\n" +
        "<исходный_промпт>\n\${params.prompt}\n</исходный_промпт>\n\n" +
        "<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>"
