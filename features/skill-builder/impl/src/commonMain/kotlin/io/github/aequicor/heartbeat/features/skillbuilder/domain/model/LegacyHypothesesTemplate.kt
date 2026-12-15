package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

// Exact source used by ae15a2f3, for comparison only. Even a one-character edit belongs to the user.
private const val ArchivedHypotheses =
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
        "Если передан вариант на доработку, уточни общее правило по замечаниям.\n\${refinement}"

private const val RulesSuffix = "\n\n\${rules}"
private const val AttachmentsSuffix = "\n\n\${attachments}"

// Keep the old binding choices even if the experiment's current rules or attachments have since changed.
private val defaultHypotheses by lazy {
    PromptTemplates.defaults(Experiment(project = "", id = "")).hypotheses
}

internal fun PromptTemplates.withCurrentHypothesesDefault(): PromptTemplates {
    if (!hypotheses.startsWith(ArchivedHypotheses)) return this
    return when (val suffix = hypotheses.substring(ArchivedHypotheses.length)) {
        "", RulesSuffix, AttachmentsSuffix, RulesSuffix + AttachmentsSuffix ->
            copy(hypotheses = defaultHypotheses + suffix)
        else -> this
    }
}
