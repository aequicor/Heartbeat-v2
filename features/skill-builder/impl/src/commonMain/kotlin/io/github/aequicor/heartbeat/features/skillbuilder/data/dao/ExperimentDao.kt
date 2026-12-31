package io.github.aequicor.heartbeat.features.skillbuilder.data.dao

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.features.skillbuilder.data.entity.FrozenInputsEntity
import io.github.aequicor.heartbeat.features.skillbuilder.db.SkillQueries
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource.Guard
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.GenerationPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.canResumeWith
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.completeTrial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.preparationInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.sameCriteria
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withRunVersions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReportInputs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

private const val LegacyNoTextChanges = "Агент не изменил текстовые файлы проекта."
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
    private val recoverScreenshots: (Map<String, String>) -> Map<String, String> = { it },
) : ExperimentDataSource {

    companion object {
        const val AcpRequestTimeout = "ACP request timed out"
    }

    suspend fun <T> access(block: SkillQueries.() -> T): T = withContext(ioDispatcher) {
        val queries = SkillQueries(connection.driver)
        queries.transactionWithResult { queries.block() }
    }

    override suspend fun list(): List<Experiment> = access {
        experiments().executeAsList().map { row ->
            val input = FrozenInputsEntity.decodeExperiment(row.inputs).copy(
                hypotheses = variants(row.id).executeAsList().map { Json.decodeFromString<Hypothesis>(it) },
            )
            // Older builds saved through refinements only in the execution evidence. Keep the
            // selected card unchanged so a paused legacy run can still resume with its original inputs.
            if (input.hypotheses.none { it.throughRepeatLimit != null && it.id !in input.versionHistory }) input
            else {
                val latest = publishedSeries(row.id).executeAsList().firstOrNull()
                val variants = latest?.let { readRows(it) }.orEmpty().mapNotNull { it.variant }.groupBy { it.id }
                val recovered = input.hypotheses.filterNot { it.id in input.versionHistory }.mapNotNull { card ->
                    val prior = variants[card.id].orEmpty().distinctBy { it.version }
                        .filter { it.version != card.version }
                    if (prior.isEmpty()) null else card.id to prior
                }
                input.copy(versionHistory = input.versionHistory + recovered)
            }
        }
    }

    override suspend fun generation(id: String): GenerationPreparation? = access {
        generationPayload(id).executeAsOneOrNull()?.let { Json.decodeFromString<GenerationPreparation>(it) }
    }

    override suspend fun saveGeneration(input: Experiment, preparation: GenerationPreparation?): Unit = access {
        check(experiment(input.id).executeAsOne().revision == input.revision) {
            "Эксперимент изменён. Откройте его заново."
        }
        if (preparation == null) clearGeneration(input.id)
        else writeGeneration(input.id, Json.encodeToString(preparation))
    }

    override suspend fun save(
        value: Experiment,
        receipt: Pair<ExecutionSnapshot, ExecutionResult>?,
        generated: Boolean,
    ): Unit = access {
        persistExperiment(value, receipt)
        val preparation = generationPayload(value.id).executeAsOneOrNull()
        if (preparation != null) {
            val saved = Json.decodeFromString<GenerationPreparation>(preparation)
            if (generated || saved.inputs != value.preparationInputs()) clearGeneration(value.id)
        }
        deleteInactiveTrials(value.id)
    }

    private fun SkillQueries.persistExperiment(value: Experiment, receipt: Pair<ExecutionSnapshot, ExecutionResult>?) {
        require(value.restoreSelection.isEmpty()) { "Восстановление выбора доступно только в отчёте." }
        val old = experiment(value.id).executeAsOneOrNull()
        val inputs = Json.encodeToString(value.copy(hypotheses = listOf()))
        if (old == null) {
            check(value.revision == 0L)
            createExperiment(value.id, value.project, value.name, value.revision, inputs)
        } else {
            check(old.revision + 1 == value.revision) { "Эксперимент изменён. Откройте его заново." }
            val previous = FrozenInputsEntity.decodeExperiment(old.inputs)
            if (!previous.rubric.sameCriteria(value.rubric)) {
                check(!guardedExperiment(value.id).executeAsOne() || receipt != null) {
                    "Завершите исполнение перед изменением критериев."
                }
                clearHistory(value.id)
            }
            editExperiment(value.name, value.revision, inputs, value.id)
            clearVariants(value.id)
        }
        value.hypotheses.forEachIndexed { index, variant ->
            addVariant(variant.id, value.id, index.toLong(), Json.encodeToString(variant))
        }
        if (receipt != null) {
            val (snapshot, result) = receipt
            recordApplication(result.id, snapshot.id, result.environment, snapshot.fingerprint)
        }
    }

    override suspend fun saveDrafts(value: Experiment): Unit = access {
        val row = experiment(value.id).executeAsOne()
        check(row.revision == value.revision) { "Эксперимент изменён. Откройте его заново." }
        val stored = FrozenInputsEntity.decodeExperiment(row.inputs)
        val inputs = Json.encodeToString(stored.copy(
            drafts = value.drafts, proposals = value.proposals, breakpoints = value.breakpoints,
        ))
        editExperiment(row.name, row.revision, inputs, value.id)
    }

    override suspend fun saveAssistantProfile(base: Experiment, profile: EngineProfile): Unit = access {
        val row = experiment(base.id).executeAsOne()
        check(row.project_id == base.project && row.revision == base.revision) {
            "Эксперимент изменён. Откройте его заново."
        }
        // A profile-only edit does not advance the revision. Compare the previous override as well.
        val inputs = Json.parseToJsonElement(row.inputs).jsonObject
        val previous = inputs["assistant"]?.let { Json.decodeFromJsonElement<EngineProfile?>(it) }
        check(previous == base.assistant) { "Профиль агента эксперимента изменён. Откройте настройки заново." }
        val updated = JsonObject(inputs + ("assistant" to Json.encodeToJsonElement(profile)))
        editExperiment(row.name, row.revision, updated.toString(), base.id)
    }

    override suspend fun readAssistant(experiment: String): String? = access {
        assistantPayload(experiment).executeAsOneOrNull()
    }

    override suspend fun saveAssistant(experiment: String, payload: String): Unit = access {
        writeAssistant(experiment, payload)
    }

    suspend fun lastRunExperimentId(): String? = access { lastRunExperiment().executeAsOneOrNull() }

    override suspend fun currentRun(id: String): ExecutionSnapshot? = access {
        activeSnapshot(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = readRows(row.id),
                applied = applied(row.id).executeAsList(),
                appliedResults = appliedResults(row.id).executeAsList(),
            )
        }
    }

    override suspend fun history(id: String): List<ExecutionSnapshot> = access {
        publishedSeries(id).executeAsList().mapNotNull { readSnapshot(it) }
    }

    override suspend fun beginVersionApply(snapshot: ExecutionSnapshot, path: String, folder: String): Unit = access {
        reserve(snapshot, path, folder, generation = true)
        check(markVersionGuard("version", snapshot.id, "generate").value == 1L)
    }

    override suspend fun confirmVersionApply(snapshot: String): Unit = access {
        check(markVersionGuard("version-applied", snapshot, "version").value == 1L)
    }

    override suspend fun snapshot(id: String): ExecutionSnapshot? = access { readSnapshot(id) }

    override suspend fun trial(id: String): ExecutionSnapshot? = access {
        trialInfo(id).executeAsOneOrNull()?.let { readSnapshot(id) }
    }

    private fun SkillQueries.readSnapshot(id: String): ExecutionSnapshot? =
        snapshotById(id).executeAsOneOrNull()?.let { row ->
            FrozenInputsEntity.decode(row.frozen).toDomain(row.fingerprint, row.id).copy(
                results = readRows(row.id),
                applied = applied(row.id).executeAsList(),
                appliedResults = appliedResults(row.id).executeAsList(),
            )
        }

    private fun SkillQueries.readRows(snapshot: String): List<ExecutionResult> =
        results(snapshot).executeAsList().map { row ->
            if (row.evidence.isNotBlank()) {
                val result = Json.decodeFromString<ExecutionResult>(row.evidence).copy(restored = row.restored == 1L)
                if (row.phase == "saved" && !result.restored) recoverTimedOutReply(snapshot, result) else result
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

    // Older builds stored the final activity and captured files but lost the reply on a close timeout.
    // Reconstruct only the assessment checkpoint. The original failure remains until assessment succeeds.
    private fun SkillQueries.recoverTimedOutReply(snapshot: String, result: ExecutionResult): ExecutionResult {
        val last = result.activity.lastOrNull() ?: return result
        val recoverable = result.capturedBeforeTimeout() && last.phase == "Исполнение" &&
            last.kind == "message" && last.status == "done" && last.title.isNotBlank() && last.title != "[скрыто]"
        return if (recoverable && lastExecutionTurnCompleted(snapshot, result.id).executeAsOne()) {
            result.copy(response = last.title, assessmentReady = true)
        } else result
    }

    override suspend fun begin(
        snapshot: ExecutionSnapshot,
        path: String,
        folder: String,
        generation: Boolean,
    ): Unit = access {
        reserve(snapshot, path, folder, generation)
        // A manual revision forks the series. Preserve completed environments in front of the new version.
        snapshot.results.forEach { row ->
            check(!generation && row.restored)
            startRepeat(row.id, snapshot.id, row.environment, row.number.toLong())
            check(saveEvidence("saved", Json.encodeToString(row), row.id).value == 1L)
            check(verifyRepeat(row.id).value == 1L)
        }
    }

    override suspend fun beginTrial(snapshot: ExecutionSnapshot, path: String, folder: String): Unit = access {
        val previous = activeSnapshot(snapshot.inputs.id).executeAsOneOrNull()?.id
        reserve(snapshot, path, folder, generation = false)
        deleteInactiveTrials(snapshot.inputs.id)
        markTrial(snapshot.id, path, previous)
    }

    private fun SkillQueries.reserve(
        snapshot: ExecutionSnapshot,
        path: String,
        folder: String,
        generation: Boolean,
    ) {
        val input = snapshot.inputs
        require(input.restoreSelection.isEmpty()) { "Используйте редактируемые настройки эксперимента." }
        check(guard(path).executeAsOneOrNull() == null) { "Папка занята или требуется проверка окружения." }
        check(!guardedExperiment(input.id).executeAsOne()) { "Эксперимент занят или требует восстановления." }
        val owner = experiment(input.id).executeAsOne()
        check(owner.revision == input.revision && owner.project_id == input.project) {
            "Эксперимент изменён. Откройте его заново."
        }
        val frozen = FrozenInputsEntity.from(snapshot)
        freeze(snapshot.id, input.id, input.revision, Json.encodeToString(frozen), snapshot.fingerprint,
            input.repeats.toLong())
        acquire(path, snapshot.id, if (generation) "generate" else "run", "pending", folder)
    }

    override suspend fun discardTrial(id: String): Unit = access {
        if (trialInfo(id).executeAsOneOrNull() == null) return@access
        check(deleteTrial(id).value == 1L) { "Сначала завершите восстановление папки пробного запуска." }
    }

    override suspend fun acquireTrialApplication(
        path: String,
        snapshot: ExecutionSnapshot,
        variant: String,
        folder: String,
    ): Unit = access {
        check(checkedTrialPath(snapshot) == path) { "Изменилась папка пробного запуска." }
        check(guard(path).executeAsOneOrNull() == null && !guardedExperiment(snapshot.inputs.id).executeAsOne()) {
            "Папка занята или требуется восстановление."
        }
        check(snapshot.results.any { it.environment == variant && snapshot.applicableVariant(it) != null }) {
            "Настройки для применения отсутствуют в пробном запуске."
        }
        acquire(path, snapshot.id, "apply:$variant", "pending", folder)
    }

    override suspend fun publishTrial(
        value: Experiment,
        snapshot: ExecutionSnapshot,
        result: ExecutionResult?,
    ): Unit = access {
        val path = checkedTrialPath(snapshot)
        check(snapshot.matchesPublication(value)) {
            "Предложение изменилось после проверки. Повторите пробный запуск."
        }
        val lock = guard(path).executeAsOneOrNull()
        if (result == null) {
            check(lock == null && !guardedExperiment(value.id).executeAsOne()) { "Папка занята." }
        } else {
            check(lock?.snapshot_id == snapshot.id && lock.operation == "apply:${result.environment}") {
                "Применение настроек не подтверждено."
            }
            checkNotNull(snapshot.applicableVariant(result)) { "Результат не подходит для применения." }
        }
        // One commit is the recovery decision for the file journal. Preserve the tested selection and report IDs.
        persistExperiment(value.withRunVersions(snapshot), result?.let { snapshot to it })
        val skipped = value.selected.map { it.id }.toSet() - snapshot.inputs.selected.map { it.id }.toSet()
        val publishedInputs = snapshot.inputs.copy(revision = value.revision, restoreSelection = skipped)
        val promoted = snapshot.copy(inputs = publishedInputs)
        val frozen = Json.encodeToString(FrozenInputsEntity.from(promoted))
        check(publishSnapshot(value.revision, frozen, snapshot.id).value == 1L)
        check(unmarkTrial(snapshot.id).value == 1L)
    }

    private fun SkillQueries.checkedTrialPath(snapshot: ExecutionSnapshot): String {
        val trial = checkNotNull(trialInfo(snapshot.id).executeAsOneOrNull()) { "Пробный запуск больше недоступен." }
        val input = snapshot.inputs
        val owner = experiment(input.id).executeAsOne()
        check(owner.project_id == input.project && owner.revision == input.revision &&
            activeSnapshot(input.id).executeAsOneOrNull()?.id == trial.previous_snapshot_id
        ) { "Эксперимент или его основная серия изменились. Повторите пробный запуск." }
        check(snapshot == readSnapshot(snapshot.id)) { "Результат пробного запуска изменился." }
        check(snapshot.completeTrial()) { "Пробный запуск не завершён." }
        check(unconfirmedSessions(snapshot.id).executeAsList().isEmpty()) { "Закройте предыдущие сессии." }
        return trial.canonical_path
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
        val row = experiment(snapshot.inputs.id).executeAsOne()
        val editable = FrozenInputsEntity.decodeExperiment(row.inputs).copy(
            hypotheses = variants(row.id).executeAsList().map { Json.decodeFromString<Hypothesis>(it) },
        )
        check(row.revision == editable.revision && snapshot.matchesReportInputs(editable)) {
            "Эксперимент изменён после проверки"
        }
        acquire(path, snapshot.id, "apply:$variant", "pending", folder)
    }

    override suspend fun release(snapshot: String): Unit = access {
        val transient = isGenerationGuard(snapshot).executeAsOne()
        releaseGuard(snapshot)
        if (transient) forgetGeneration(snapshot)
    }

    override suspend fun saveRefinement(value: Experiment, snapshot: String, initial: ExecutionResult): Unit = access {
        check(value.resumeSnapshotId == snapshot && activeSnapshot(value.id).executeAsOne().id == snapshot)
        check(initial.variant != null && value.hypotheses.any {
            it.id == initial.environment && it.version == initial.variant.version
        })
        persistExperiment(value, null)
        reserveRepeat(snapshot, initial)
    }

    override suspend fun start(snapshot: String, initial: ExecutionResult): Unit = access {
        reserveRepeat(snapshot, initial)
    }

    private fun SkillQueries.reserveRepeat(snapshot: String, initial: ExecutionResult) {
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
                val saved = addEvent("report:images", "report_images_v2", null, images, owner.session_key)
                check(saved.value == 1L)
                acknowledge(owner.session_key)
            }
            check(saveEvidence(if (finished) "saved" else "running", evidence, result.id).value == 1L)
        }
    }

    override suspend fun captureReportImages(
        report: String,
        directory: String,
        artifacts: Map<String, String>,
    ): Map<String, String> = withContext(ioDispatcher) { captureImages(report, directory, artifacts) }

    override suspend fun replaceAssessments(
        snapshot: ExecutionSnapshot,
        path: String,
        results: List<ExecutionResult>,
        artifacts: Map<String, Map<String, String>>,
    ): Unit = withContext(ioDispatcher) {
        val target = results.singleOrNull()?.let { replacement ->
            snapshot.results.singleOrNull { it.id == replacement.id }
        }
        val single = target?.takeIf { it.review == ExecutionResult.Review.Editing || it.missingGrades }
        val originals = if (single == null) snapshot.results else listOf(single)
        check(results.size == originals.size && results.isNotEmpty())
        val reports = results.zip(originals).map { (result, original) ->
            check(result.isAssessmentOf(original))
            val images = artifacts.getValue(result.id)
            Json.encodeToString(result) to Json.encodeToString(images)
        }
        access {
            val lock = guard(path).executeAsOneOrNull()
            val owned = lock?.snapshot_id == snapshot.id && lock.operation == "run"
            check(owned && readSnapshot(snapshot.id) == snapshot) {
                "Серия изменилась. Оценки не заменены."
            }
            results.forEachIndexed { index, result ->
                val (evidence, images) = reports[index]
                val previous = reportIllustrationOwner(snapshot.inputs.id, result.id).executeAsOneOrNull()
                check(reopenAssessment(snapshot.id, result.id).value == 1L)
                val owner = reportImageOwner(result.id).executeAsOne()
                check(addEvent("report:images", "report_images_v2", null, images, owner.session_key).value == 1L)
                acknowledge(owner.session_key)
                if (previous != null && previous.session_key != owner.session_key) {
                    for (item in reportIllustrationsForSession(previous.session_key).executeAsList()) {
                        val added = addEvent(
                            item.event_id, "report_illustration", null, item.payload, owner.session_key,
                        )
                        check(added.value == 1L)
                        acknowledge(owner.session_key)
                    }
                }
                check(saveEvidence("saved", evidence, result.id).value == 1L)
                check(verifyRepeat(result.id).value == 1L)
            }
        }
    }

    override suspend fun reportImages(experiment: String, execution: String): Map<String, String>? =
        withContext(ioDispatcher) {
            val row = access { readReportImages(experiment, execution).executeAsOneOrNull() }
                ?: return@withContext null
            val images = Json.decodeFromString<Map<String, String>>(row.payload)
            // Only recover links rejected by the old directory restrictions. A newer run may reuse a missing path.
            if (row.kind != "report_images" || images.values.none { it.isEmpty() }) return@withContext images
            val recovered = recoverScreenshots(images)
            if (recovered == images) return@withContext images
            val updated = Json.encodeToString(recovered)
            access {
                if (recoverReportImages(updated, row.session_key, row.payload).value == 1L) recovered
                else readReportImages(experiment, execution).executeAsOneOrNull()?.let {
                    Json.decodeFromString<Map<String, String>>(it.payload)
                }
            }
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
                    ?.let { Json.decodeFromString<Map<String, String>>(it.payload) }.orEmpty()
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

    override suspend fun confirmRecovery(snapshot: String, id: String): Unit = access {
        val row = results(snapshot).executeAsList().single { it.execution_id == id }
        check(row.restored == 0L)
        if (row.evidence.isNotBlank()) {
            val saved = Json.decodeFromString<ExecutionResult>(row.evidence)
            val updated = saved.copy(recoveredAfterInterruption = true)
            check(saveEvidence(row.phase, Json.encodeToString(updated), id).value == 1L)
        }
    }

    override suspend fun verified(id: String): Unit = access {
        check(verifyRepeat(id).value == 1L) { "Нет сохранённого результата для подтверждения." }
    }
}

private fun ExecutionResult.capturedBeforeTimeout(): Boolean {
    val error = failure ?: return false
    val closeTimeout = error.stage == ExecutionResult.Failure.Stage.Execute &&
        error.kind == ExecutionResult.Failure.Kind.Error && error.message == ExperimentDao.AcpRequestTimeout
    val captured = artifacts != null && (hasSavedChanges || artifacts.missing.singleOrNull() == LegacyNoTextChanges)
    return closeTimeout && captured && response.isBlank() && !assessmentReady
}

private fun ExecutionResult.isAssessmentOf(original: ExecutionResult): Boolean =
    id == original.id && environment == original.environment && number == original.number &&
        response == original.response && artifacts == original.artifacts && failure == null && restored
/** Cards skipped for this run only can be re-enabled in the editable experiment without rewriting its evidence. */
private fun ExecutionSnapshot.matchesPublication(value: Experiment): Boolean {
    if (value.revision != inputs.revision + 1 || value.hypotheses.size != inputs.hypotheses.size) return false
    val tested = value.hypotheses.mapIndexed { index, variant ->
        if (inputs.hypotheses[index].selected) variant else variant.copy(selected = false)
    }
    return inputs.sameInputs(value.copy(revision = inputs.revision, hypotheses = tested))
}

private fun String.imageName(): String = substringBefore('?').substringBefore('#')
    .substringAfterLast('/').substringAfterLast('\\').replace("%20", " ")
