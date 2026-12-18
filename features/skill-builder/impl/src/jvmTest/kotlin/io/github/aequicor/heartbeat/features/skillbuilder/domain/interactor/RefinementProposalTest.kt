package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlin.test.Test
import kotlin.test.assertEquals

class RefinementProposalTest {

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
