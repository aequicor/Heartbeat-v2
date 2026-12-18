package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

private const val OldCriteriaDefault =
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
        "# Гипотезы\n\${params.hypotheses}"

private const val RulesSuffix = "\n\n\${rules}"
private const val AttachmentsSuffix = "\n\n\${attachments}"

internal fun String.isLegacyCriteriaDefault(): Boolean {
    if (!startsWith(OldCriteriaDefault)) return false
    val suffix = substring(OldCriteriaDefault.length)
    return suffix == "" || suffix == RulesSuffix || suffix == AttachmentsSuffix ||
        suffix == RulesSuffix + AttachmentsSuffix
}
