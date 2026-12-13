package io.github.aequicor.heartbeat.features.skillbuilder.data.dao

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.skillbuilder.data.entity.FrozenInputsEntity
import io.github.aequicor.heartbeat.features.skillbuilder.db.SkillQueries
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource.Guard
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Suppress("TooManyFunctions") // One adapter owns the transaction boundary for a run and its evidence.
internal class ExperimentDao(
    private val connection: DatabaseConnection,
    private val ioDispatcher: CoroutineDispatcher,
    private val captureImages: (String, String, Map<String, String>) -> Map<String, String>,
) : ExperimentDataSource {

    suspend fun <T> access(block: SkillQueries.() -> T): T = withContext(ioDispatcher) {
        val queries = SkillQueries(connection.driver)
        queries.transactionWithResult { queries.block() }
    }

    override suspend fun list(): List<Experiment> = access {
        pruneSnapshots()
        experiments().executeAsList().map { row ->
            FrozenInputsEntity.decodeExperiment(row.inputs).copy(
                hypotheses = variants(row.id).executeAsList().map { Json.decodeFromString<Hypothesis>(it) },
            )
        }
    }

    override suspend fun save(value: Experiment, receipt: Pair<ExecutionSnapshot, ExecutionResult>?): Unit = access {
        val old = experiment(value.id).executeAsOneOrNull()
        val inputs = Json.encodeToString(value.copy(hypotheses = listOf()))
        if (old == null) {
            check(value.revision == 0L)
            createExperiment(value.id, value.project, value.name, value.revision, inputs)
        } else {
            check(old.revision + 1 == value.revision) { "Эксперимент изменён. Откройте его заново." }
            editExperiment(value.name, value.revision, inputs, value.id)
            clearVariants(value.id)
        }
        value.hypotheses.forEachIndexed { index, variant ->
            addVariant(variant.id, value.id, index.toLong(), Json.encodeToString(variant))
        }
        receipt?.let { (snapshot, result) ->
            recordApplication(result.id, snapshot.id, result.environment, snapshot.fingerprint)
        }
    }

    override suspend fun currentRun(id: String): ExecutionSnapshot? = access {
        activeSnapshot(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = results(row.id).executeAsList().filter { it.evidence.isNotBlank() }.map {
                    Json.decodeFromString<ExecutionResult>(it.evidence).copy(restored = it.restored == 1L)
                },
                applied = applied(row.id).executeAsList(),
            )
        }
    }

    override suspend fun snapshot(id: String): ExecutionSnapshot? = access {
        snapshotById(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = results(row.id).executeAsList().filter { it.evidence.isNotBlank() }.map {
                    Json.decodeFromString<ExecutionResult>(it.evidence).copy(restored = it.restored == 1L)
                },
                applied = applied(row.id).executeAsList(),
            )
        }
    }

    override suspend fun begin(
        snapshot: ExecutionSnapshot,
        path: String,
        folder: String,
        generation: Boolean,
    ): Unit = access {
        val input = snapshot.inputs
        check(guard(path).executeAsOneOrNull() == null) { "Папка занята или требуется проверка окружения." }
        check(!guardedExperiment(input.id).executeAsOne()) { "Эксперимент занят или требует восстановления." }
        check(experiment(input.id).executeAsOne().revision == input.revision)
        val frozen = FrozenInputsEntity.from(snapshot)
        freeze(snapshot.id, input.id, input.revision, Json.encodeToString(frozen), snapshot.fingerprint,
            input.repeats.toLong())
        acquire(path, snapshot.id, if (generation) "generate" else "run", "pending", folder)
        if (!generation) replacePreviousRun(input.id, snapshot.id)
    }

    override suspend fun guardFor(path: String): Guard? = access {
        guard(path).executeAsOneOrNull()?.let { Guard(it.snapshot_id, it.operation, it.ownership_journal_ref) }
    }

    override suspend fun acquireApplication(
        path: String,
        snapshot: ExecutionSnapshot,
        variant: String,
        folder: String,
    ): Unit = access {
        check(guard(path).executeAsOneOrNull() == null) { "Папка занята или требуется восстановление" }
        check(activeSnapshot(snapshot.inputs.id).executeAsOneOrNull()?.id == snapshot.id) {
            "Результат заменён новым запуском."
        }
        check(experiment(snapshot.inputs.id).executeAsOne().revision == snapshot.inputs.revision)
        acquire(path, snapshot.id, "apply:$variant", "pending", folder)
    }

    override suspend fun release(snapshot: String): Unit = access {
        val transient = isGenerationGuard(snapshot).executeAsOne()
        releaseGuard(snapshot)
        if (transient) forgetGeneration(snapshot)
        pruneSnapshots()
    }

    override suspend fun start(id: String, snapshot: String, environment: String, number: Int): Unit = access {
        startRepeat(id, snapshot, environment, number.toLong())
    }

    override suspend fun record(
        result: ExecutionResult,
        finished: Boolean,
        artifacts: Map<String, String>,
    ): Unit = withContext(ioDispatcher) {
        val owner = if (finished && result.reportMarkdown.isNotBlank()) {
            access { reportImageOwner(result.id).executeAsOne() }
        } else null
        // Read and validate the images while the checkout is still guarded, outside the write transaction.
        val images = owner?.let {
            Json.encodeToString(captureImages(result.reportMarkdown, it.canonical_path, artifacts))
        }
        val evidence = Json.encodeToString(result)
        access {
            if (owner != null && images != null) {
                check(reportImageOwner(result.id).executeAsOne() == owner)
                val saved = addEvent("report:images", "report_images", null, images, owner.session_key)
                check(saved.value == 1L)
                acknowledge(owner.session_key)
            }
            check(saveEvidence(if (finished) "saved" else "running", evidence, result.id).value == 1L)
        }
    }

    override suspend fun reportImages(experiment: String, execution: String): Map<String, String>? = access {
        readReportImages(experiment, execution).executeAsOneOrNull()?.let { Json.decodeFromString(it) }
    }

    override suspend fun verified(id: String): Unit = access { verifyRepeat(id) }
}
