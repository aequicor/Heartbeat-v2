package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/** A comparison column. The run keeps absolute execution numbers for journals and saved evidence. */
public data class ExecutionVersion(
    val environment: String,
    val number: Int?,
    val hypothesis: Hypothesis?,
    val results: List<ExecutionResult>,
    val planned: Int,
) {

    val key: Pair<String, Int?> get() = environment to number
}

internal fun ExecutionSnapshot.comparisonVersions(): List<ExecutionVersion> {
    val grouped = results.groupBy { it.environment }
    return inputs.executionVariants.flatMap { original ->
        val id = original?.id ?: "baseline"
        val rows = grouped[id].orEmpty().sortedBy { it.number }
        if (original?.throughRepeatLimit == null || rows.isEmpty()) {
            val version = original?.version?.takeIf { original.throughRepeatLimit != null }
            listOf(ExecutionVersion(id, version, original, rows, inputs.repeats))
        } else {
            rows.versions(original, inputs.repeats)
        }
    }
}

private fun List<ExecutionResult>.versions(initial: Hypothesis, repeats: Int): List<ExecutionVersion> {
    var previous = initial
    var version = initial.version
    // Reports saved before version numbers were added still contain each exact hypothesis.
    val groups = groupBy { result ->
        val current = result.variant ?: previous
        if (current != previous) version = maxOf(version + 1, current.version)
        previous = current
        version
    }
    return groups.map { (number, rows) ->
        val rounds = (rows.size + repeats - 1) / repeats
        ExecutionVersion(initial.id, number, rows.first().variant ?: initial, rows, rounds * repeats)
    }
}
