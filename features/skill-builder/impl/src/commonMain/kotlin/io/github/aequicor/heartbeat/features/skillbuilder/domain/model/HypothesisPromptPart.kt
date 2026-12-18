package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

public enum class HypothesisPromptPart(val label: String) {
    System("Системный промпт"),
    Generation("Промпт генерации"),
    Refinement("Промпт сквозной доработки"),
}
