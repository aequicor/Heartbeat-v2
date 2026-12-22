package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** Data available for one turn. Null means the corresponding stage has not supplied that value. */
public data class PromptContext(
    val variant: Hypothesis? = null,
    val refinement: Hypothesis? = null,
    val criteria: List<String>? = null,
    val rubric: Rubric? = null,
    val existingCriteria: List<String>? = null,
    val repeatNumber: Int? = null,
    val diff: String? = null,
    val response: String? = null,
    val diagnostic: String? = null,
    /** One-based criterion IDs for follow-up. An empty list requests only regressions. */
    val assessmentIds: List<Int>? = null,
    /** Paths already present in the project exclusion config during preparation. */
    val existingExclusions: List<String>? = null,
)
