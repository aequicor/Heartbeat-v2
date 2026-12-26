package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** An agent that can receive additional instructions of its own. The execution agent never receives any. */
public enum class InstructionAgent(public val label: String, internal val key: String) {
    Hypotheses("Гипотезы", "hypotheses"),
    Criteria("Критерии", "criteria"),
    Preparation("Подготовка", "preparation"),
    Evaluation("Оценка", "evaluation");

    public companion object {

        /** The hypothesis agent also refines a hypothesis and discusses it with the user. */
        public fun forStage(stage: PromptStage): InstructionAgent? = when (stage) {
            PromptStage.Hypotheses, PromptStage.Refinement -> Hypotheses
            PromptStage.Criteria -> Criteria
            PromptStage.Preparation -> Preparation
            PromptStage.Evaluation -> Evaluation
            PromptStage.Execution -> null
        }
    }
}
