package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlinx.serialization.Serializable

/** Additional instructions from the user, one text per agent. An agent never receives another agent's text. */
@Serializable
public data class AgentInstructions(
    val hypotheses: String = "",
    val criteria: String = "",
    val preparation: String = "",
    val evaluation: String = "",
) {

    public operator fun get(agent: InstructionAgent): String = when (agent) {
        InstructionAgent.Hypotheses -> hypotheses
        InstructionAgent.Criteria -> criteria
        InstructionAgent.Preparation -> preparation
        InstructionAgent.Evaluation -> evaluation
    }

    public fun with(agent: InstructionAgent, text: String): AgentInstructions = when (agent) {
        InstructionAgent.Hypotheses -> copy(hypotheses = text)
        InstructionAgent.Criteria -> copy(criteria = text)
        InstructionAgent.Preparation -> copy(preparation = text)
        InstructionAgent.Evaluation -> copy(evaluation = text)
    }

    public fun hasInstructions(agent: InstructionAgent): Boolean = get(agent).isNotBlank()

    public fun isEmpty(): Boolean = InstructionAgent.entries.none(::hasInstructions)

    /** The text addressed to the agent of [stage], or nothing when the stage has no such agent. */
    public fun forStage(stage: PromptStage): String = InstructionAgent.forStage(stage)?.let(::get).orEmpty()
}
