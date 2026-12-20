package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class AssistantSourcesTest {

    private val experiment = Experiment("project", id = "sales")
    private val result = ExecutionResult(
        "source", "baseline", 1, reportMarkdown = "Первая версия", restored = true,
        evidence = listOf("Подтверждение"), weightedScore = 100.0,
    )
    private val old = ExecutionSnapshot(experiment, "fingerprint", results = listOf(result))

    @Test
    fun oldIdOnlyConversationUpgradesOnlyFromItsOwnExactSource() {
        val legacy = Json.decodeFromString<AssistantThread>(
            """{"messages":[{"id":"reply","text":"Результат","reportId":"source"}]}""",
        )
        assertTrue(legacy.restoreSources("other", old).reports.isEmpty())
        val newer = old.copy(results = listOf(result.copy(id = "second", reportMarkdown = "Вторая версия")))
        assertTrue(legacy.restoreSources(experiment.id, newer).reports.isEmpty())
        val upgraded = legacy.restoreSources(experiment.id, old)
        val reopened = Json.decodeFromString<AssistantThread>(Json.encodeToString(upgraded))
        val archived = reopened.restoreSources(experiment.id, newer).reports.getValue(result.id)
        assertEquals("Первая версия", archived.markdown)
        assertEquals(result.evidence, archived.evidence)
        assertEquals(100.0, archived.quality)
    }

    @Test
    fun reportPagesAndTrialReadsAreDeduplicatedAndNeverSentAsHistory() {
        val extra = result.copy(id = "trial", reportMarkdown = "", response = "Ответ пробного запуска")
        val trial = old.copy(results = listOf(extra, result.copy(id = "running", restored = false)))
        val sources = AssistantSources(experiment.id)
        sources.read("trial", old, trial)
        sources.read("report@100", old, trial)
        sources.read("source", old, trial)
        val message = sources.cite(AssistantMessage(text = "Сопоставил данные"))
        val thread = AssistantThread(listOf(message), reports = sources.reports)
        assertEquals(listOf("trial", "source"), message.reportIds)
        assertEquals(message.reportIds.toSet(), thread.reports.keys)
        assertEquals("Ответ пробного запуска", thread.reports.getValue("trial").markdown)
        assertEquals(listOf("Сопоставил данные"), thread.context.map { it.text })
        assertEquals(thread.reports, thread.complete(AssistantMessage(text = "Готово")).reports)
    }

    @Test
    fun legacyServiceTermsDoNotChangeUserTextOrReport() {
        val message = "Проверь baseline, gate Passed, run=Start"
        val oldChat = AssistantThread(
            messages = listOf(AssistantMessage(text = message, user = true), AssistantMessage(text = message)),
        )
        val updated = oldChat.restoreLanguage()
        assertEquals(message, updated.messages.first().text)
        val reply = updated.messages.last().text
        assertTrue("baseline" !in reply && "gate Passed" !in reply && "run=Start" !in reply)
    }
}
