package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AssistantLanguage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantLanguageTest {

    private val id = "01234567-89ab-cdef-0123-456789abcdef"

    @Test
    fun explainsTheNetRevenueExampleWithoutMachineLabels() {
        val raw = "По текущему отчёту (гипотеза baseline, исполнение 1, quality 100, gate Passed, " +
            "verification Assessed): продажи 7500 + 5000 = 12500, возвраты 400 + 200 = 600, " +
            "чистая выручка 12500 − 600 = 11900. Значение в net.txt (11900) совпадает с расчётным. " +
            "Обновляю только поле «Ожидаемый результат». Состав запуска " +
            "(baseline, limit 2, repeats 1, без гипотез) оставляю без изменений. " +
            "Предлагаю перезапуск run=Start после подтверждения."
        val text = AssistantLanguage.display(raw, pending = true)
        assertTrue("12500 − 600 = 11900" in text)
        assertTrue("net.txt (11900)" in text)
        assertTrue("оценка 100%" in text)
        assertTrue("обязательные условия выполнены" in text)
        assertTrue("Предлагаю обновить только поле «Ожидаемый результат»" in text)
        assertTrue("один запуск в исходном окружении без гипотез" in text)
        assertTrue("Предлагаю перезапуск после подтверждения." in text)
        val jargon = Regex("baseline|quality|gate|Passed|verification|Assessed|limit|repeats|run=")
        assertFalse(jargon.containsMatchIn(text))
        assertEquals(text, AssistantLanguage.display(text, pending = true))
    }

    @Test
    fun onlyPresentationChangesAndNoPendingEffectsAreReportedAsComplete() {
        val body = """
            {"kind":"Proposal","message":"Изменения сохранены. Предлагаю перезапуск (run=Start).",
             "run":"Start","changes":{"expected":"quality 100, gate Passed","repeats":2},
             "reasons":{"run":"Повторный запуск после подтверждения (run=Start), с теми же параметрами.",
                        "expected":"Уточняю условие, gate Failed."}}
        """
        val reply = WizardAgentProtocol.parse(body, Experiment("p")).getOrThrow()
        assertEquals(WizardRun.Start, reply.run)
        assertEquals(2, reply.draft.repeats)
        assertEquals("quality 100, gate Passed", reply.draft.expected)
        assertTrue("после подтверждения" in reply.message)
        assertFalse("сохранены" in reply.message)
        assertFalse("run=Start" in reply.message)
        assertEquals("Повторный запуск после подтверждения, с теми же параметрами.", reply.reasons["run"])
        assertTrue("условия не выполнены" in reply.reasons.getValue("expected"))
    }

    @Test
    fun completedEvidenceAndQuestionsAreNotRewrittenAsProposals() {
        val message = "Изменения сохранены. Сверил отчёт, сумма совпадает."
        val answer = """{"kind":"Answer","message":"$message"}"""
        val question = """{"kind":"Question","message":"$message","options":["run=Start","run=Resume"]}"""
        assertEquals(message, WizardAgentProtocol.parse(answer, Experiment("p")).getOrThrow().message)
        val choices = WizardAgentProtocol.parse(question, Experiment("p")).getOrThrow()
        assertEquals(message, choices.message)
        assertEquals(listOf("запустить эксперимент", "продолжить серию"), choices.options)
    }

    @Test
    fun namesTheSharedPreparationSettingInPlainWords() {
        val raw = "Предлагаю sharedPreparation = true, не меняя repeats 1 и skipBaseline=true."

        val rendered = AssistantLanguage.display(raw)

        assertTrue("с общей подготовкой серии" in rendered)
        assertTrue("число повторов — 1" in rendered)
        assertTrue("без исходного окружения" in rendered)
        assertFalse("sharedPreparation" in rendered)
        assertTrue("без общей подготовки серии" in AssistantLanguage.display("Оставляем sharedPreparation = false."))
    }

    @Test
    fun normalizesSingleProtocolTokensButPreservesLiteralsSourceCodeFilesAndUrls() {
        val raw = "Итог · ~gate Passed~, ~quality 100~, ~run=Start~ без предварительных проб."
        val rendered = AssistantLanguage.display(raw.replace('~', Tick))
        assertTrue("условия выполнены" in rendered)
        assertTrue("оценка 100%" in rendered)
        assertTrue("запустить эксперимент без пробного запуска" in rendered)
        val examples = listOf(
            "Оставь метку «run=Start» в файле baseline.json и текст \"gate Passed\".",
            "Путь samples/baseline.md и пример https://example.org/baseline?run=Start.",
            "Файл ~$id.json~ лежит в ~/opt/baseline~.",
            "Проверь ~if (gate == Passed) run=Start~.",
            "~~~kotlin\nrun=Start\ngate Passed\n~~~",
            "В run.txt должно быть «100%». Стоимость 0.05, итог 10.50.",
        )
        examples.map { it.replace('~', Tick) }.forEach { assertEquals(it, AssistantLanguage.display(it)) }
    }

    @Test
    fun readsAreNamedAndIncompleteIdentifiersDoNotFlickerInTheStream() {
        assertEquals("Читаю файл", AssistantLanguage.activity("Вызывает read"))
        assertEquals("Файл прочитан", AssistantLanguage.activity("Вызвал read"))
        assertEquals("Не удалось прочитать файл", AssistantLanguage.activity("Ошибка · read"))
        assertEquals("Изучаю отчёт", AssistantLanguage.activity("Изучаю данные · report@12000"))
        assertEquals("Прочитал read.md", AssistantLanguage.activity("Прочитал read.md"))
        assertEquals("Изучаю отчёт", AssistantLanguage.display("Read: report"))
        assertEquals("Изучаю пробный отчёт", AssistantLanguage.reading("trial@12000"))
        assertEquals("Изучаю данные эксперимента", AssistantLanguage.display("Изучаю данные · $id"))
        assertEquals("По отчёту всё верно.", AssistantLanguage.display("По отчёту (id=$id) всё верно."))
        assertEquals("Изучаю отчёт", AssistantLanguage.display("Read · Изучаю отчёт"))
        val partial = AssistantLanguage.display("Подготовка 01234567-89ab-", streaming = true)
        assertFalse("01234567" in partial)
    }

    @Test
    fun technicalStatusesKeepTheNegativeOrInconclusiveMeaning() {
        val failed = AssistantLanguage.display("quality=37.5%, gate=Failed, verification=CompileFailed")
        assertTrue("37,5%" in failed)
        assertTrue("условия не выполнены" in failed)
        assertTrue("не собрался" in failed)
        val incomplete = AssistantLanguage.display("gate: Undetermined, verification: Unavailable")
        assertTrue("не хватает данных" in incomplete)
        assertTrue("не удалось оценить" in incomplete)
        val english = AssistantLanguage.display("The result is quality 100, gate Passed, verification Assessed.")
        assertEquals("The result is score 100%, requirements met.", english)
    }

    private companion object {

        const val Tick = '`'
    }
}
