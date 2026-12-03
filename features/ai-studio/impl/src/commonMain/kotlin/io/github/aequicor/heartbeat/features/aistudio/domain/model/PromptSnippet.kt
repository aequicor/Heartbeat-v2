package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal enum class PromptSnippet(
    val number: Int,
    val title: String,
    val description: String,
    val instruction: String,
) {

    HtmlWidgets(
        0,
        "HTML-виджеты",
        "Создать или обновить интерактивный HTML-виджет для чата.",
        "Создай самодостаточный HTML-файл со встроенными CSS и JavaScript. " +
            "В ответе вынеси ссылку на файл на отдельную строку. " +
            "Если пользователь просит доработать виджет, внеси изменения в существующий HTML-файл " +
            "и снова дай ссылку на него.\n\n" +
            "Оформи виджет в стиле Heartbeat Aurora с готовыми CSS-переменными из этого сообщения. " +
            "Адаптируй вёрстку к ширине контейнера, включая 390 CSS px для Phone и 768 CSS px для Tablet. " +
            "Контент должен помещаться без горизонтальной прокрутки и обрезки.\n\n" +
            "Проверь в исходнике обработчики действий и адаптивную вёрстку. " +
            "Для этой проверки не открывай браузеры или другие приложения и не ищи инструменты тестирования. " +
            "Как только файл готов, сразу верни ссылку. Heartbeat покажет интерактивный виджет в чате.",
    ),
    ShortAnswer(
        1,
        "Краткий ответ",
        "Получить суть в нескольких предложениях.",
        "Начни с ответа. Уложись в 3–5 предложений и сохрани оговорки, которые могут повлиять на решение.",
    ),
    Plan(
        2,
        "План работы",
        "Разбить задачу на шаги с понятным результатом.",
        "Разбей задачу на последовательные шаги. Для каждого укажи результат и способ его проверить. " +
            "Отметь зависимости между шагами.",
    ),
    Review(
        3,
        "Ревью",
        "Найти проблемы и расставить их по важности.",
        "Проверь материал на ошибки и пропуски. Начни с самых серьёзных замечаний. " +
            "Для каждого укажи, где проблема, к чему она ведёт и как её исправить.",
    ),
    Summary(
        4,
        "Сводка",
        "Выделить решения и открытые вопросы.",
        "Собери из материала основные выводы, принятые решения и открытые вопросы. " +
            "Указывай ответственных и сроки только там, где они названы в исходнике.",
    ),
    Comparison(
        5,
        "Сравнение",
        "Сопоставить варианты по одним критериям.",
        "Сравни варианты по общим критериям. Покажи, при каких условиях каждый вариант подходит, " +
            "и укажи, каких данных не хватает для выбора.",
    ),
    Examples(
        6,
        "Примеры",
        "Показать, как идея работает на практике.",
        "Приведи два коротких примера: типичный и пограничный. " +
            "Для каждого покажи исходную ситуацию, действие и ожидаемый результат.",
    ),
    Editing(
        7,
        "Редактура",
        "Сделать текст яснее и короче.",
        "Отредактируй текст, сохранив смысл, факты и тон автора. " +
            "Убери повторы и упрости фразы. Верни готовый текст.",
    ),
    TestScenarios(
        8,
        "Сценарии тестирования",
        "Подготовить проверки для обычных и сложных случаев.",
        "Опиши проверки для основного сценария, граничных условий и ошибок. " +
            "Для каждой укажи исходное состояние, действие и ожидаемый результат.",
    ),
    AcceptanceChecklist(
        9,
        "Чек-лист приёмки",
        "Быстро сверить результат с требованиями.",
        "Преврати требования в короткий список проверяемых пунктов. Сформулируй каждый так, " +
            "чтобы его можно было отметить как выполненный после проверки результата.",
    );

    val label: String get() = "#$number · $title"

    val uri: String get() = "heartbeat-snippet:$number"

    val token: String get() = "[$label](<$uri>)"

    companion object {

        private val marker = Regex("""(?<!\\)\[[^\]\r\n]+]\(<heartbeat-snippet:([0-9])>\)""")

        fun findIn(text: String): Sequence<Pair<IntRange, PromptSnippet>> =
            marker.findAll(text).mapNotNull { match ->
                val number = match.groupValues[1].toInt()
                val snippet = entries.firstOrNull { it.number == number } ?: return@mapNotNull null
                if (match.value != snippet.token) return@mapNotNull null
                match.range to snippet
            }

        fun expand(text: String, widgetTheme: HtmlWidgetTheme? = null): String {
            val selected = findIn(text).toList()
            if (selected.isEmpty()) return text
            val message = StringBuilder(text)
            for ((range, _) in selected.asReversed()) {
                val end = range.last + 1
                val followingSpace = text.getOrNull(end) == ' '
                message.deleteRange(range.first, end + if (followingSpace) 1 else 0)
            }
            val instructions = selected.map { it.second }.distinct().map { snippet ->
                if (snippet == HtmlWidgets) snippet.instruction + "\n\n" + (widgetTheme ?: HtmlWidgetTheme.Light).prompt()
                else snippet.instruction
            }
            return (listOf(message.toString().trimEnd()) + instructions)
                .filter(String::isNotBlank).joinToString("\n\n")
        }
    }
}
