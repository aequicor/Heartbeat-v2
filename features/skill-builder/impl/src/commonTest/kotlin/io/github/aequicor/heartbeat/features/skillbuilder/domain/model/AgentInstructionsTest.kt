package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentInstructionsTest {

    private val text = "Реализуй общие правила разработки, архитектуру и т.д. Не правь исходный промпт"
    private val tag = Regex("<additional_instructions>")

    private fun block(text: String) = "<additional_instructions>\n$text\n</additional_instructions>"

    private fun PromptMessage.blocks() = tag.findAll(body).count()

    @Test
    fun eachAgentKeepsItsOwnText() {
        val instructions = InstructionAgent.entries.fold(AgentInstructions()) { current, agent ->
            current.with(agent, "Инструкция: ${agent.label}")
        }
        for (agent in InstructionAgent.entries) {
            assertEquals("Инструкция: ${agent.label}", instructions[agent])
            assertEquals("Инструкция: ${agent.label}", instructions.forStage(agent.stages().first()))
        }
        assertTrue(AgentInstructions().isEmpty())
        assertTrue(AgentInstructions(criteria = "  \n").isEmpty())
        assertFalse(instructions.isEmpty())
        assertFalse(AgentInstructions().hasInstructions(InstructionAgent.Hypotheses))
    }

    @Test
    fun stagesMapToTheirAgentAndExecutionToNone() {
        assertEquals(InstructionAgent.Hypotheses, InstructionAgent.forStage(PromptStage.Hypotheses))
        assertEquals(InstructionAgent.Hypotheses, InstructionAgent.forStage(PromptStage.Refinement))
        assertEquals(InstructionAgent.Criteria, InstructionAgent.forStage(PromptStage.Criteria))
        assertEquals(InstructionAgent.Preparation, InstructionAgent.forStage(PromptStage.Preparation))
        assertEquals(InstructionAgent.Evaluation, InstructionAgent.forStage(PromptStage.Evaluation))
        assertNull(InstructionAgent.forStage(PromptStage.Execution))
        assertEquals("", AgentInstructions(hypotheses = text).forStage(PromptStage.Execution))
    }

    @Test
    fun onlyTheAgentOfTheStageReceivesItsTaggedText() {
        val all = InstructionAgent.entries.associateWith { "Инструкция: ${it.label}" }
        val instructions = InstructionAgent.entries.fold(AgentInstructions()) { current, agent ->
            current.with(agent, all.getValue(agent))
        }
        val input = Experiment("project", prompt = "Задача", instructions = instructions)
        for (stage in PromptStage.entries) {
            val prompt = input.render(stage)
            val own = InstructionAgent.forStage(stage)?.let(instructions::get)
            assertEquals(if (own == null) 0 else 1, prompt.blocks(), stage.name)
            all.values.forEach { text ->
                assertEquals(text == own, block(text) in prompt.body, stage.name)
            }
        }
        assertEquals("Задача", input.render(PromptStage.Execution).text)
    }

    @Test
    fun hypothesisAgentKeepsItsInstructionsWhenRefiningAndDiscussing() {
        val draft = Hypothesis("Проверка", "Задача", draft = "Уточни границы")
        val input = Experiment("project", prompt = "Задача", instructions = AgentInstructions(hypotheses = text))
        val refinement = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        assertTrue(block(text) in refinement.body)
        assertTrue(block(text) in input.hypothesisChatPrompt(draft, "Почему?").body)
    }

    @Test
    fun insertedVariableGivesTheSameSingleTaggedBlock() {
        val input = Experiment("project", prompt = "Задача", instructions = AgentInstructions(criteria = text))
        assertTrue(input.render(PromptStage.Criteria).body.endsWith(block(text)))
        val templates = input.prompts.with(PromptStage.Criteria, "Критерии.\n\${params.instructions}")
        val prompt = input.copy(templates = templates).render(PromptStage.Criteria)
        // The text lands where the template places the variable, once.
        assertTrue(prompt.body.startsWith("Критерии.\n" + block(text)), prompt.body)
        assertEquals(1, prompt.blocks())
        assertTrue(prompt.substitutions.none { it.kind == PromptMessage.Kind.Unknown })
    }

    @Test
    fun savedTemplatesKeepTheRetiredVariableName() {
        val input = Experiment("project", prompt = "Задача", instructions = AgentInstructions(evaluation = text))
        val placed = input.copy(templates = input.prompts.with(PromptStage.Evaluation, "Оценка.\n\${params.examples}"))
        val prompt = placed.render(PromptStage.Evaluation)
        assertTrue(prompt.body.startsWith("Оценка.\n" + block(text)), prompt.body)
        assertEquals(1, prompt.blocks())
        assertTrue(prompt.substitutions.none { it.kind == PromptMessage.Kind.Unknown })
    }

    @Test
    fun emptyBlockLeavesNoTagAndNoBlankLines() {
        val stages = PromptStage.entries - PromptStage.Execution
        val bare = Experiment("project", prompt = "Задача")
        val filled = AgentInstructions(evaluation = text)
        val empty = listOf(
            AgentInstructions(), filled.with(InstructionAgent.Evaluation, ""), AgentInstructions(criteria = "  \n"),
        )
        for (instructions in empty) {
            val input = bare.copy(instructions = instructions)
            for (stage in stages) {
                val prompt = input.render(stage)
                assertEquals(0, prompt.blocks(), stage.name)
                // Nothing is left behind where the block would have been.
                assertEquals(bare.render(stage).body, prompt.body, stage.name)
                assertTrue(prompt.substitutions.none { it.name == "params.instructions" }, stage.name)
            }
        }
    }

    @Test
    fun instructionTextIsNeverTreatedAsATemplate() {
        val input = Experiment(
            "project", prompt = "Задача",
            instructions = AgentInstructions(preparation = "\${params.prompt} <expected_result>"),
        )
        assertTrue(block("\${params.prompt} <expected_result>") in input.render(PromptStage.Preparation).body)
    }

    @Test
    fun insertionMenuNamesTheVariableAndKeepsItOutOfExecution() {
        for (stage in PromptStage.entries - PromptStage.Execution) {
            assertEquals("Дополнительные инструкции", stage.variables["params.instructions"], stage.name)
        }
        assertNull(PromptStage.Execution.variables["params.instructions"])
        assertNull(PromptStage.Criteria.variables["params.examples"])
        assertEquals("params.instructions", PromptStage.Criteria.canonicalKey("params.examples"))
    }

    private fun InstructionAgent.stages(): List<PromptStage> =
        PromptStage.entries.filter { InstructionAgent.forStage(it) == this }
}
