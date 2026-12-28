package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.GenerationPreparation

@Suppress("TooManyFunctions") // One adapter owns the transaction boundary for a run, its guard and its evidence.
internal interface ExperimentDataSource {

    data class Guard(val snapshot: String, val operation: String, val journal: String)

    suspend fun list(): List<Experiment>

    suspend fun save(
        value: Experiment,
        receipt: Pair<ExecutionSnapshot, ExecutionResult>? = null,
        generated: Boolean = false,
    )

    suspend fun generation(id: String): GenerationPreparation?

    suspend fun saveGeneration(input: Experiment, preparation: GenerationPreparation?)

    suspend fun saveDrafts(value: Experiment)

    /** Changing the side chat profile leaves the experiment revision and trial evidence intact. */
    suspend fun saveAssistantProfile(base: Experiment, profile: EngineProfile)

    suspend fun readAssistant(experiment: String): String? = null

    suspend fun saveAssistant(experiment: String, payload: String) = Unit

    suspend fun currentRun(id: String): ExecutionSnapshot?

    suspend fun history(id: String): List<ExecutionSnapshot>

    suspend fun beginVersionApply(snapshot: ExecutionSnapshot, path: String, folder: String)

    suspend fun confirmVersionApply(snapshot: String)

    suspend fun saveRefinement(value: Experiment, snapshot: String, initial: ExecutionResult)

    suspend fun snapshot(id: String): ExecutionSnapshot?

    suspend fun begin(snapshot: ExecutionSnapshot, path: String, folder: String, generation: Boolean = false)

    /** A trial uses the same recovery journal as a run, without replacing the published series. */
    suspend fun beginTrial(snapshot: ExecutionSnapshot, path: String, folder: String)

    suspend fun trial(id: String): ExecutionSnapshot?

    suspend fun discardTrial(id: String)

    suspend fun acquireTrialApplication(path: String, snapshot: ExecutionSnapshot, variant: String, folder: String)

    /** A non-null result identifies the files already installed under the application's workspace guard. */
    suspend fun publishTrial(value: Experiment, snapshot: ExecutionSnapshot, result: ExecutionResult? = null)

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

    /** Resolve links before the isolated workspace for this repeat is discarded. */
    suspend fun captureReportImages(
        report: String,
        directory: String,
        artifacts: Map<String, String>,
    ): Map<String, String>

    /** Commit all regraded rows or the single pending manual review, atomically with the report images. */
    suspend fun replaceAssessments(
        snapshot: ExecutionSnapshot,
        path: String,
        results: List<ExecutionResult>,
        artifacts: Map<String, Map<String, String>>,
    )

    /** Null for legacy reports. A missing entry in a captured report must never resolve from a later run. */
    suspend fun reportImages(experiment: String, execution: String): Map<String, String>?

    /** User-added illustrations remain separate from the evaluator's captured Markdown destinations. */
    suspend fun reportIllustrations(experiment: String, execution: String): Map<String, String>

    /** A null source removes an existing local illustration by its display name. */
    suspend fun saveReportIllustration(experiment: String, execution: String, name: String, sourcePath: String?)

    suspend fun confirmRecovery(snapshot: String, id: String)

    suspend fun verified(id: String)
}
