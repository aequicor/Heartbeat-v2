package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantRequestTest {

    @Test
    fun fullSetupCanPrepareBothSectionsWithoutATrial() {
        for (text in listOf("Настрой эксперимент на случайной задаче", "Пожалуйста, настрой полностью эксперимент")) {
            assertFalse(WizardKind.GenerateHypotheses.needsWorkRequest(text))
            assertFalse(WizardKind.GenerateCriteria.needsWorkRequest(text))
            assertTrue(WizardKind.Trial.needsWorkRequest(text))
        }
        assertTrue(WizardKind.GenerateCriteria.needsWorkRequest("Измени только промпт"))
        assertTrue(WizardKind.Trial.needsWorkRequest("Сделай проще", preparing = true))
        assertFalse(WizardKind.Trial.needsWorkRequest("Теперь проверь и запусти", preparing = true))
        assertTrue(WizardKind.Trial.needsWorkRequest("Не запускай", preparing = true))
        assertTrue(WizardKind.GenerateHypotheses.needsWorkRequest("Что значит «настрой эксперимент»?"))
    }

    @Test
    fun adviceAndReferencesToACompletedRunDoNotAuthorizeWorkers() {
        val questions = listOf(
            "Какая гипотеза может иметь реальный успех?", "Сравни гипотезы по отчёту",
            "Why did the last run fail?", "Что делает команда «запусти»?",
        )
        for (text in questions) {
            assertTrue(WizardKind.Trial.needsWorkRequest(text))
            assertTrue(WizardKind.GenerateHypotheses.needsWorkRequest(text))
            assertTrue(WizardKind.GenerateCriteria.needsWorkRequest(text))
            assertFalse(WizardKind.Read.needsWorkRequest(text))
        }
    }

    @Test
    fun explicitRequestsPreserveGenerationAndPreflightChecks() {
        val text = "Сгенерируй гипотезы без запуска эксперимента"
        assertTrue(WizardKind.Trial.needsWorkRequest(text))
        assertFalse(WizardKind.GenerateHypotheses.needsWorkRequest(text))
        assertFalse(WizardKind.Trial.needsWorkRequest("Изучи отчёт и перезапусти эксперимент"))
        assertFalse(WizardKind.Trial.needsWorkRequest("Could you rerun the experiment?"))
        assertTrue(WizardKind.Trial.needsWorkRequest("Исправь критерии, но не запускай проверку"))
    }
}
