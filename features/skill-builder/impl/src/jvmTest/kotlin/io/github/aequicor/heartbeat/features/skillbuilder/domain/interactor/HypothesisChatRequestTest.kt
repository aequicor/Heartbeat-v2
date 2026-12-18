package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HypothesisChatRequestTest {

    @Test
    fun automaticReviewIncludesFullReportContextInAgentRequest() {
        val report = "Основа доработки — версия 2.\nПоследняя проверка №2 · 81,5%\nВыводы: нужна физическая проверка."

        val request = hypothesisChatRequest("Доработай гипотезу по отчёту исполнения №2.", report)

        assertTrue("Доработай гипотезу по отчёту исполнения №2." in request)
        assertTrue("Последняя проверка №2" in request)
        assertTrue("нужна физическая проверка" in request)
    }

    @Test
    fun ordinaryChatDoesNotDuplicateInstruction() {
        assertEquals("сделай новее", hypothesisChatRequest("сделай новее", "сделай новее"))
    }
}
