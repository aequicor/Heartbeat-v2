package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Display text only. Never call this on a user message, a field value or an executable action. */
internal object AssistantLanguage {

    private val literal = Regex(
        """(?s)\x60\x60\x60.*?(?:\x60\x60\x60|$)|~~~.*?(?:~~~|$)|\x60[^\x60\n]*(?:\x60|$)|""" +
            """«[^»\n]*(?:»|$)|“[^”\n]*(?:”|$)|"[^"\n]*(?:"|$)|(?<!\w)'[^'\n]*(?:'|$)|""" +
            """(?:https?://|file:/{1,3})[^\s<>]+|""" +
            """(?<![\w.-])(?:(?:[\w.-]+[/\\])+[\w.-]+|[\w.-]+\.[a-zA-Z]\w*)""",
    )
    private val russian = Regex("[А-Яа-яЁё]")
    private val argument = Regex(
        """(?i)(?:baseline|[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}|""" +
            """(?:run|gate|verification)(?:\s*[:=]\s*|\s+)""" +
            """(?:Start|Stop|Publish|Resume|ResumeEvaluation|None|Passed|Failed|Undetermined|Assessed|Verified|""" +
            """CompileFailed|Unavailable|NotRequired)|(?:limit|criteriaLimit|repeats|quality|execution)""" +
            """(?:\s*[:=]\s*|\s+)\d+(?:\.\d+)?%?)""",
    )
    private val english = Regex(
        """(?i)\b(?:I|we|the|you|your|and|or|for|in|from|with|after|without|this|is|has|please|will|changes)\b""",
    )
    private val readStatus = Regex(
        """(?iu)^(?:Read|Изучаю данные|Читаю данные)\s*(?:[·:—-]\s*|\(\s*)?(?:target\s*=\s*)?""" +
            """(fields|profiles|templates|hypotheses|criteria|report|trial|[a-f0-9-]{32,36})?(?:@\d+)?\)?[. …]*$""",
    )
    private val toolPrefix = Regex(
        """(?i)^(?:Read|GenerateHypotheses|GenerateCriteria|Trial|Proposal|Question|Answer)\s*[:·—]\s*""",
    )
    private val partial = Regex(
        """(?i)(?:\b[0-9a-f]{8}-[0-9a-f-]{0,27}|\b(?:run|gate|verification|applyResult|target)\s*[:=]\s*[\w-]*)$""",
    )

    /** Tool metadata stays available for diagnostics; user-facing progress uses the same words as the chat. */
    fun activity(title: String): String = when (title.trim().lowercase()) {
        "вызывает read" -> "Читаю файл"
        "вызвал read" -> "Файл прочитан"
        "ошибка · read" -> "Не удалось прочитать файл"
        "отменено · read" -> "Чтение файла отменено"
        else -> if (title.startsWith("Изучаю данные · ")) reading(title.substringAfter(" · ")) else title
    }

    fun reading(target: String?): String = when (target?.substringBefore('@')?.lowercase()) {
        "fields" -> "Изучаю параметры эксперимента"
        "profiles" -> "Проверяю параметры агентов"
        "templates" -> "Изучаю инструкции агентов"
        "hypotheses" -> "Изучаю гипотезы"
        "criteria" -> "Проверяю критерии"
        "report" -> "Изучаю отчёт"
        "trial" -> "Изучаю пробный отчёт"
        else -> "Изучаю данные эксперимента"
    }

    fun display(text: String, pending: Boolean = false, streaming: Boolean = false): String {
        val unwrapped = unwrapArguments(text)
        val status = readStatus.matchEntire(unwrapped.trim())
        if (status != null) return reading(status.groupValues[1])
        val prose = toolPrefix.replaceFirst(unwrapped, "")
        val language = AssistantTerms(russian.containsMatchIn(prose) || !english.containsMatchIn(prose))
        val visible = buildString {
            var position = 0
            for (span in literal.findAll(prose)) {
                val plain = prose.substring(position, span.range.first)
                append(language.render(plain, pending))
                append(span.value)
                position = span.range.last + 1
            }
            val rest = prose.substring(position)
            append(language.render(if (streaming) partial.replace(rest, "") else rest, pending))
        }
        return if (visible.isBlank() && !streaming && text.isNotBlank()) reading(null) else visible
    }

    /** The model sometimes formats a single argument as inline code. Never unwrap arbitrary source code. */
    private fun unwrapArguments(text: String): String = literal.replace(text) { match ->
        val span = match.value
        val inside = span.removeSurrounding("`")
        if (span != inside && inside.split(", ").all { argument.matches(it) }) inside else span
    }
}
