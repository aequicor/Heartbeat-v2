package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid

/** Fork only the active environment. Prior evaluations retain their original version in history. */
internal fun ExecutionSnapshot.restartFrom(current: Experiment, row: ExecutionResult): ExecutionSnapshot {
    val previous = checkNotNull(variantFor(row))
    val chosen = current.hypotheses.single { it.id == row.environment }
    check(chosen.changesExecution(previous) && chosen.version > previous.version &&
        chosen.parentVersion == previous.version
    ) {
        "Сохраните исправленную версию гипотезы."
    }
    val input = current.copy(quickHypothesisId = inputs.quickHypothesisId).forSnapshot()
    check(input.executionVariants.map { it?.id } == inputs.executionVariants.map { it?.id })
    val prefix = results.takeWhile { it.environment != row.environment }.map {
        it.copy(id = Uuid.random().toString())
    }
    val spent = spentRounds.getOrElse(row.environment) { 0 } + (row.number - 1) / input.repeats
    return copy(
        id = Uuid.random().toString(), inputs = input, results = prefix,
        spentRounds = spentRounds + (row.environment to spent),
    )
}

internal fun Experiment.stopsAfter(environment: String, number: Int): Boolean =
    number > 0 && repeats > 0 && ((number - 1) % repeats + 1) in breakpoints[environment].orEmpty()
