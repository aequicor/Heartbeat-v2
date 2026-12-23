package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Narrow replacements for known protocol fragments. Keep the surrounding diagnosis, numbers and user text. */
internal class AssistantTerms(private val ru: Boolean) {

    fun render(text: String, pending: Boolean): String {
        val withIds = if (identifier.containsMatchIn(text)) removeIds(text) else text
        val report = metrics(withIds)
        val actions = actions(report)
        val settings = settings(actions)
        return if (pending) beforeApproval(settings) else settings
    }

    private fun removeIds(text: String): String {
        val caption = words("применить проверенные инструкции", "apply the tested instructions")
        val install = installId.replace(text, caption)
        return identifier.replace(install, "").replace(emptyGroup, "").replace(trailingSeparator, "")
    }

    private fun metrics(text: String): String {
        val rated = quality.replace(text) { match ->
            val number = match.groupValues[1].removeSuffix(".0").removeSuffix(",0")
            words("оценка " + number.replace('.', ',') + "%", "score $number%")
        }
        val confirmed = redundantAssessment.replace(rated, "$1")
        val checked = assessment.replace(confirmed) { match ->
            when (match.groupValues[1].lowercase()) {
                "passed" -> words("обязательные условия выполнены", "requirements met")
                "failed" -> words("обязательные условия не выполнены", "requirements not met")
                "undetermined" -> words("для вывода не хватает данных", "insufficient evidence")
                "compilefailed" -> words("проект не собрался", "build failed")
                "unavailable" -> words("результат не удалось оценить", "assessment unavailable")
                "notrequired" -> words("проверка не требовалась", "no check required")
                "verified" -> words("результат проверен", "result verified")
                else -> words("результат оценён", "result assessed")
            }
        }
        return execution.replace(checked) { match ->
            val number = match.groupValues[1]
            words("запуск №$number", "run $number")
        }
    }

    private fun actions(text: String): String {
        val compact = repeatedStart.replace(text, "$1")
        return runAction.replace(compact) { match ->
            when (match.groupValues[1].lowercase()) {
                "start" -> words("запустить эксперимент", "start the experiment")
                "resume" -> words("продолжить серию", "resume the series")
                "resumeevaluation" -> words("продолжить оценку", "resume the assessment")
                "publish" -> words("сделать проверенный отчёт основным", "use the verified report")
                "stop" -> words("остановить запуск", "stop the run")
                else -> words("без запуска", "without starting a run")
            }
        }
    }

    private fun settings(text: String): String {
        val concise = noTrial.replace(text, "без пробного запуска")
        val summarized = baselineOnly.replace(concise) { match ->
            val count = match.groupValues[1]
            if (count == "1") words("один запуск в исходном окружении без гипотез", "one run without hypotheses")
            else words("исходное окружение без гипотез, число повторов — $count", "$count runs without hypotheses")
        }
        val named = baseline.replace(summarized, words("исходное окружение", "original setup"))
        val counts = countSetting.replace(named) { match ->
            val count = match.groupValues[2]
            when (match.groupValues[1].lowercase()) {
                "repeats" -> words("число повторов — $count", "$count repeats")
                "criterialimit" -> words("до $count критериев", "up to $count criteria")
                "throughrepeatlimit" -> words("до $count доработок", "up to $count refinements")
                else -> words("до $count гипотез", "up to $count hypotheses")
            }
        }
        return toggle.replace(counts) { match ->
            val enabled = match.groupValues[2].equals("true", ignoreCase = true)
            when (match.groupValues[1].lowercase()) {
                "skipbaseline" -> if (enabled) words("без исходного окружения", "exclude the original setup")
                else words("с исходным окружением", "include the original setup")
                "skippromptonly" -> if (enabled) words("пропустить варианты только с правкой промпта",
                    "skip prompt-only variants") else words("учесть все варианты", "include all variants")
                "sharedpreparation" -> if (enabled) {
                    words("с общей подготовкой серии", "with shared series preparation")
                } else words("без общей подготовки серии", "without shared series preparation")
                else -> if (enabled) words("с доработкой гипотез", "with refinements")
                else words("без доработки гипотез", "without refinements")
            }
        }
    }

    private fun beforeApproval(text: String): String {
        val proposed = activeClaim.replace(text) { match ->
            val verb = match.groupValues[2].lowercase()
            val action = when {
                verb.startsWith("обнов") -> "обновить"
                verb.startsWith("сохран") -> "сохранить"
                verb.startsWith("примен") -> "применить"
                verb.startsWith("добав") -> "добавить"
                verb.startsWith("запуст") || verb.startsWith("запуск") -> "запустить"
                else -> "изменить"
            }
            match.groupValues[1] + "Предлагаю $action"
        }
        val pending = passiveClaim.replace(proposed, "$1Изменения вступят в силу после подтверждения")
        val english = englishClaim.replace(pending) { match ->
            val verb = match.groupValues[2].lowercase()
            val action = when (verb) {
                "saved" -> "save"
                "applied" -> "apply"
                "started" -> "start"
                else -> "update"
            }
            match.groupValues[1] + "I propose to $action"
        }
        return englishPassive.replace(english, "$1These changes need your approval")
    }

    private fun words(russian: String, english: String): String = if (ru) russian else english

    private companion object {

        const val UuidPattern = """\b[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\b(?:@\d+)?"""
        const val Separator = """(?:\s*[:=]\s*|\s+)"""
        val installId = Regex("""(?iuU)\bapplyResult$Separator$UuidPattern""")
        val identifier = Regex(
            """(?iuU)[ \t]*(?:(?:(?:snapshot|result|trial|hypothesis|experiment)?[_-]?id|uuid|target)""" +
                """\s*[:=#]?\s*)?$UuidPattern""",
        )
        val emptyGroup = Regex("""[ \t]*\(\s*\)""")
        val trailingSeparator = Regex("""[ \t]*[·:—][ \t]*$""")
        val quality = Regex("""(?iuU)\bquality$Separator(\d+(?:[.,]\d+)?)(?:[ \t]*%)?""")
        val redundantAssessment = Regex(
            """(?iuU)(\bgate$Separator(?:Passed|Failed|Undetermined))[,; ·]+verification${Separator}Assessed\b""",
        )
        val assessment = Regex(
            """(?iuU)\b(?:gate|verification)$Separator""" +
                """(Passed|Failed|Undetermined|CompileFailed|Unavailable|NotRequired|Verified|Assessed)\b""",
        )
        val execution = Regex("""(?iuU)\b(?:execution|исполнение)$Separator(?:№|#)?(\d+)\b""")
        val repeatedStart = Regex(
            """(?iuU)(\b(?:перезапуск|запуск|запустить|перезапустить|restart|start|rerun)""" +
                """(?:\s+(?:эксперимент|после подтверждения|after confirmation))?)""" +
                """\s+(?:\(\s*run\s*[:=]\s*Start\s*\)|run\s*[:=]\s*Start\b)""",
        )
        val runAction = Regex("""(?iuU)\brun\s*[:=]\s*(ResumeEvaluation|Resume|Start|Publish|Stop|None)\b""")
        val noTrial = Regex("""(?U)\bбез предварительных проб\b""")
        val baselineOnly = Regex(
            """(?iuU)\bbaseline[,; ·]+(?:limit$Separator\d+[,; ·]+)?repeats$Separator(\d+)[,; ·]+""" +
                """(?:без гипотез|no hypotheses|without hypotheses)\b""",
        )
        val baseline = Regex("""(?iuU)\b(?:(?:гипотеза|hypothesis)\s*[:=]?\s*)?baseline\b""")
        val countSetting = Regex("""(?iuU)\b(repeats|criteriaLimit|throughRepeatLimit|limit)$Separator(\d+)\b""")
        val toggle = Regex(
            """(?iuU)\b(skipBaseline|skipPromptOnly|throughHypothesesEnabled|sharedPreparation)""" +
                """$Separator(true|false)\b""",
        )
        const val Sentence = """(?imuU)(^|[.!?]\s+)"""
        val activeClaim = Regex(
            Sentence + """(?:я\s+)?(?:уже\s+|успешно\s+)?""" +
                """(сохранил[а]?|сохраняю|применил[а]?|применяю|обновил[а]?|обновляю|""" +
                """изменил[а]?|изменяю|добавил[а]?|запустил[а]?|запускаю)""" +
                """(?=\s+(?:только\s+)?(?:нов(?:ый|ые|ую)\s+)?(?:поле|настройк|изменени|критери|ожидаем|""" +
                """промпт|отч[ёе]т|эксперимент|серию|скил|гипотез))""",
        )
        val passiveClaim = Regex(
            Sentence + """(?:изменения|настройки|правки|ожидаемый результат|промпт|поле|скил|отч[ёе]т)\s+""" +
                """(?:уже\s+|успешно\s+)?(?:сохран|примен|обновл|внес|измен)(?:ены|[её]н|ено)(?=[.!?]|$)""",
        )
        val englishClaim = Regex(
            Sentence + """I(?:'ve| have)?\s+(?:already\s+)?(saved|applied|updated|started)""" +
                """(?=\s+(?:the|your|these)\s+(?:settings|changes|experiment|report|criterion|criteria|prompt|""" +
                """expected result))""",
        )
        val englishPassive = Regex(
            Sentence + """(?:the\s+)?(?:settings|changes)\s+(?:are |were |have been )?""" +
                """(?:saved|applied|updated)(?=[.!?]|$)""",
        )
    }
}
