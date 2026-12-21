package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlin.test.Test
import kotlin.test.assertEquals

class RefinementProposalTest {

    @Test
    fun fileOnlyRefinementUsesTheEditedPromptAndName() {
        val draft = Hypothesis("До правки", "Изменённый промпт")
        val input = Experiment("project", prompt = "Исходная задача", hypotheses = listOf(draft))
        val response = """[{"files":{"./AGENTS.md":"Read the reference."}}]"""
        val refined = ExperimentInteractor().proposals(input, response, draft.id).getOrThrow().single()
        assertEquals(draft.name, refined.name)
        assertEquals(draft.prompt, refined.prompt)
        assertEquals("Read the reference.", refined.files["AGENTS.md"])
    }

    @Test
    fun refinementKeepsUnchangedDescriptionAndFilesFromThePreviousHypothesis() {
        val draft = Hypothesis(
            name = "H", prompt = "Исходный промпт", description = "Полное описание гипотезы",
            files = mapOf(
                "AGENTS.md" to "Старое правило",
                "skills/demo/SKILL.md" to "Инструкция навыка",
            ),
        )
        val input = Experiment("project", hypotheses = listOf(draft))
        val response =
            """[{"name":"H","prompt":"Уточнённый промпт","description":"","files":{"AGENTS.md":"Новое правило"}}]"""

        val refined = ExperimentInteractor().proposals(input, response, draft.id).getOrThrow().single()

        assertEquals("Полное описание гипотезы", refined.description)
        assertEquals("Новое правило", refined.files["AGENTS.md"])
        assertEquals("Инструкция навыка", refined.files["skills/demo/SKILL.md"])
    }
}
