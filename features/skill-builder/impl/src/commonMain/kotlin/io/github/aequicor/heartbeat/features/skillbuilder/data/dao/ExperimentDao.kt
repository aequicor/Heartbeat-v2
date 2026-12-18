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

private const val IllustrationPrefix = "report:illustration:"
private const val MaxIllustrations = 6
private const val MaxIllustrationCharacters = 24L * 1024 * 1024
private const val MaxIllustrationName = 255

@Suppress("TooManyFunctions") // One adapter owns the transaction boundary for a run and its evidence.
internal class ExperimentDao(
    private val connection: DatabaseConnection,
    private val ioDispatcher: CoroutineDispatcher,
    private val captureImages: (String, String, Map<String, String>) -> Map<String, String>,
    private val readIllustration: (String) -> String,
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

    override suspend fun saveDrafts(value: Experiment): Unit = access {
        val row = experiment(value.id).executeAsOne()
        check(row.revision == value.revision) { "Эксперимент изменён. Откройте его заново." }
        val stored = FrozenInputsEntity.decodeExperiment(row.inputs)
        val inputs = Json.encodeToString(stored.copy(drafts = value.drafts, proposals = value.proposals))
        editExperiment(row.name, row.revision, inputs, value.id)
    }

    override suspend fun currentRun(id: String): ExecutionSnapshot? = access {
        activeSnapshot(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = readRows(row.id),
                applied = applied(row.id).executeAsList(),
                appliedResults = appliedResults(row.id).executeAsList(),
            )
        }
    }

    override suspend fun snapshot(id: String): ExecutionSnapshot? = access {
        snapshotById(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = readRows(row.id),
                applied = applied(row.id).executeAsList(),
                appliedResults = appliedResults(row.id).executeAsList(),
            )
        }
    }

    private fun SkillQueries.readRows(snapshot: String): List<ExecutionResult> =
        results(snapshot).executeAsList().map { row ->
            if (row.evidence.isNotBlank()) {
                Json.decodeFromString<ExecutionResult>(row.evidence).copy(restored = row.restored == 1L)
            } else {
                ExecutionResult(
                    row.execution_id, row.environment_key, row.repeat_number.toInt(),
                    failure = ExecutionResult.Failure(
                        ExecutionResult.Failure.Stage.Execute, ExecutionResult.Failure.Kind.Interrupted,
                        "Исполнение не завершилось. Повтор можно запустить заново.",
                    ),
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

    override suspend fun reacquire(snapshot: ExecutionSnapshot, path: String, folder: String): Unit = access {
        val input = snapshot.inputs
        check(guard(path).executeAsOneOrNull() == null && !guardedExperiment(input.id).executeAsOne()) {
            "Папка занята или требуется восстановление."
        }
        val current = activeSnapshot(input.id).executeAsOneOrNull()
        val row = experiment(input.id).executeAsOne()
        val editable = FrozenInputsEntity.decodeExperiment(row.inputs).copy(
            hypotheses = variants(input.id).executeAsList().map { Json.decodeFromString<Hypothesis>(it) },
        )
        check(current?.id == snapshot.id && row.revision == editable.revision && snapshot.canResumeWith(editable)) {
            "Эксперимент изменился. Откройте его заново."
        }
        val saved = slots(snapshot.id).executeAsList()
        check(saved.map { it.execution_id } == snapshot.results.map { it.id } &&
            saved.map { it.restored == 1L } == snapshot.results.map { it.restored }
        ) { "Серия изменилась. Откройте её заново." }
        check(applied(snapshot.id).executeAsList().isEmpty()) { "Настройки из этой серии уже применены." }
        check(unconfirmedSessions(snapshot.id).executeAsList().isEmpty()) { "Закройте предыдущие сессии." }
        acquire(path, snapshot.id, "run", "pending", folder)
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

    override suspend fun start(snapshot: String, initial: ExecutionResult): Unit = access {
        val rows = slots(snapshot).executeAsList()
        val slot = rows.singleOrNull {
            it.environment_key == initial.environment && it.repeat_number == initial.number.toLong()
        }
        check(rows.none { it.restored == 0L && it != slot }) { "Уже есть незавершённый повтор." }
        if (slot == null) {
            startRepeat(initial.id, snapshot, initial.environment, initial.number.toLong())
        } else {
            check(slot.execution_id == initial.id && slot.restored == 0L) { "Повтор изменился или уже завершён." }
        }
        // Reserve the exact selected version before launching an agent, even if the process dies mid-turn.
        check(saveEvidence("running", Json.encodeToString(initial), initial.id).value == 1L)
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

    override suspend fun reportIllustrations(experiment: String, execution: String): Map<String, String> = access {
        val owner = reportIllustrationOwner(experiment, execution).executeAsOneOrNull() ?: return@access mapOf()
        reportIllustrationsForSession(owner.session_key).executeAsList().associate {
            it.event_id.removePrefix(IllustrationPrefix) to it.payload
        }
    }

    override suspend fun saveReportIllustration(
        experiment: String,
        execution: String,
        name: String,
        sourcePath: String?,
    ): Unit = withContext(ioDispatcher) {
        require(name.isNotBlank() && name.length <= MaxIllustrationName && name == name.trim() &&
            name.none { it.isISOControl() || it in "/\\:" } && name.substringAfterLast('.', "").isNotBlank()
        ) { "Укажите имя изображения с расширением без пути." }
        val event = IllustrationPrefix + name
        if (sourcePath == null) {
            access {
                val owner = editableOwner(experiment, execution)
                check(removeReportIllustration(owner, event).value == 1L) { "Иллюстрация уже удалена." }
            }
        } else {
            val owner = access { editableOwner(experiment, execution) }
            // Keep decoding outside the transaction. Recheck the execution and revision before inserting.
            val png = readIllustration(sourcePath)
            access {
                check(editableOwner(experiment, execution) == owner) { "Отчёт изменился. Откройте его заново." }
                val original = readReportImages(experiment, execution).executeAsOneOrNull()
                    ?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty()
                val entries = reportIllustrationSizes(owner).executeAsList()
                check(entries.none { it.event_id.equals(event, ignoreCase = true) } &&
                    original.keys.none { it.imageName().equals(name, ignoreCase = true) }
                ) { "Изображение с таким именем уже есть в отчёте." }
                check(entries.size < MaxIllustrations) { "В отчёт можно добавить до 6 иллюстраций." }
                check(entries.sumOf { it.encoded_size } + png.length <= MaxIllustrationCharacters) {
                    "Общий размер иллюстраций после обработки превышает 24 МиБ."
                }
                check(addEvent(event, "report_illustration", null, png, owner).value == 1L) {
                    "Не удалось добавить иллюстрацию. Откройте отчёт заново."
                }
                acknowledge(owner)
            }
        }
    }

    private fun SkillQueries.editableOwner(experiment: String, execution: String): String {
        val owner = checkNotNull(reportIllustrationOwner(experiment, execution).executeAsOneOrNull()) {
            "Завершённый отчёт недоступен."
        }
        val report = Json.decodeFromString<ExecutionResult>(owner.evidence)
        check(report.id == execution && report.failure == null && report.reportMarkdown.isNotBlank()) {
            "Для этого исполнения нет завершённого отчёта."
        }
        check(owner.current_revision == owner.report_revision) { "Эксперимент изменён после проверки." }
        val project = catalogRecord(owner.project_id).executeAsOneOrNull()
        val path = project?.canonical_path
        check(project?.status == "ACTIVE" && path != null && !catalogGuarded(owner.project_id, path).executeAsOne()) {
            "Проект занят или недоступен."
        }
        return owner.session_key
    }

    override suspend fun verified(id: String): Unit = access {
        check(verifyRepeat(id).value == 1L) { "Нет сохранённого результата для подтверждения." }
    }
}

private fun String.imageName(): String = substringBefore('?').substringBefore('#')
    .substringAfterLast('/').substringAfterLast('\\').replace("%20", " ")
