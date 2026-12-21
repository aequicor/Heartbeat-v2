package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

private const val OldEvaluationDefault =
    "Независимо оцени выполнение задачи по заданным критериям. Для каждого выбери один уровень " +
        "и обоснуй его конкретными наблюдениями. Отдели проверенные факты от предположений. " +
        "Учитывай результаты проверок проекта и предоставленные кадры. Не заявляй, что видел " +
        "изображение, если его нет. Опиши проверенный сценарий, контрпример и " +
        "оставшиеся риски. Не делай вывод о переносе без доказательств на другом примере.\n\n" +
        "Задача\n\${params.prompt}\n\nОжидаемый результат\n\${params.expected}\n\n" +
        "Критерии\n\${evaluation.criteria}\n\nИзменения реализации\n\${execution.diff}"

private const val PreviousEvaluationDefault =
    "Независимо оцени выполнение задачи по заданным критериям прямо в проекте после исполнения. " +
        "Для каждого критерия выбери один уровень и обоснуй его конкретными наблюдениями. " +
        "Обоснование делай лаконичным: 1–2 предложения, только ключевые проверенные факты " +
        "и важные наблюдения, без пересказа кода и второстепенных деталей. " +
        "Проверяй критерии и работоспособность доступными инструментами и командами, собирай " +
        "подтверждающие изображения для пользователя. Не редактируй файлы проекта. " +
        "Отдели проверенные факты от предположений. Не заявляй, что видел изображение, если его " +
        "нет. Опиши проверенный сценарий, контрпример и оставшиеся риски. Не делай вывод о " +
        "переносе без доказательств на другом примере.\n\n" +
        "Задача\n\${params.prompt}\n\nОжидаемый результат\n\${params.expected}\n\n" +
        "Критерии\n\${evaluation.criteria}\n\nИзменения реализации\n\${execution.diff}"

internal object LegacyEvaluationDefaults {

    val all: List<String> = listOf(OldEvaluationDefault, PreviousEvaluationDefault)
}

private const val RulesSuffix = "\n\n\${rules}"
private const val AttachmentsSuffix = "\n\n\${attachments}"

internal fun String.isLegacyEvaluationDefault(): Boolean {
    val prefix = LegacyEvaluationDefaults.all.firstOrNull(::startsWith) ?: return false
    val suffix = substring(prefix.length)
    return suffix == "" || suffix == RulesSuffix || suffix == AttachmentsSuffix ||
        suffix == RulesSuffix + AttachmentsSuffix
}
