package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment

@Suppress("TooManyFunctions") // One adapter owns the transaction boundary for a run, its guard and its evidence.
internal interface ExperimentDataSource {

    data class Guard(val snapshot: String, val operation: String, val journal: String)

    suspend fun list(): List<Experiment>

    suspend fun save(value: Experiment, receipt: Pair<ExecutionSnapshot, ExecutionResult>? = null)

    suspend fun saveDrafts(value: Experiment)

    suspend fun currentRun(id: String): ExecutionSnapshot?

    suspend fun snapshot(id: String): ExecutionSnapshot?

    suspend fun begin(snapshot: ExecutionSnapshot, path: String, folder: String, generation: Boolean = false)

    suspend fun reacquire(snapshot: ExecutionSnapshot, path: String, folder: String)

    suspend fun guardFor(path: String): Guard?

    suspend fun acquireApplication(path: String, snapshot: ExecutionSnapshot, variant: String, folder: String)

    suspend fun release(snapshot: String)

    suspend fun start(snapshot: String, initial: ExecutionResult)

    suspend fun record(
        result: ExecutionResult,
        finished: Boolean = true,
        artifacts: Map<String, String> = mapOf(),
    )

    /** Null for legacy reports. A missing entry in a captured report must never resolve from a later run. */
    suspend fun reportImages(experiment: String, execution: String): Map<String, String>?

    /** User-added illustrations remain separate from the evaluator's captured Markdown destinations. */
    suspend fun reportIllustrations(experiment: String, execution: String): Map<String, String>

    /** A null source removes an existing local illustration by its display name. */
    suspend fun saveReportIllustration(experiment: String, execution: String, name: String, sourcePath: String?)

    suspend fun verified(id: String)
}
