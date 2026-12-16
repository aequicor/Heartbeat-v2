package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource.Probe
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.diagnosticExcerpt
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

private const val DiagnosticLimit = 2_000
private const val MaxChecks = 4
private const val MaxGaps = 2
private const val MaxImages = 6
private const val MaxText = 512
private const val MaxOccurrences = 1_000

/** Host-only verification. The worker has already completed and receives no further messages. */
internal class VerificationInteractor(
    private val workspace: WorkspaceDataSource,
    private val local: CheckDataSource,
    private val catalog: ProjectCheckCatalog,
    private val tasks: TaskCheckDataSource,
    private val notify: (String) -> Unit,
) {

    data class Evidence(
        val outcomes: List<VerificationOutcome>,
        val images: Map<String, String> = mapOf(),
        val captions: Map<String, String> = mapOf(),
    ) {

        fun withIllustrations(pictures: List<String>): Evidence {
            if (pictures.isEmpty()) return this
            val extra = pictures.distinct().take(MaxImages).associateBy { "heartbeat-worker-${Uuid.random()}.png" }
            return copy(
                images = images + extra,
                captions = captions + extra.keys.associateWith { "Изображение из ответа исполнителя" },
            ).distinctFrames()
        }

        fun forAssessment(snapshot: ExecutionSnapshot, artifacts: ExecutionResult.Artifacts): Evidence {
            val catalogue = AutomaticCheck(snapshot.availableChecks.orEmpty())
            val verified = outcomes.map { check ->
                val host = check.label == VerificationOutcome.Automatic && !check.control && check.passed == true
                val target = check.target
                if (host && target != null && !catalogue.covers(target, artifacts)) {
                    check.copy(
                        passed = null,
                        detail = "Проверка не охватывает все изменённые модули.\n${check.detail}",
                    )
                } else check
            }
            return copy(outcomes = verified).distinctFrames()
        }

        /** Images are canonical PNGs. Keep the first stable path and all observations for each distinct frame. */
        fun distinctFrames(): Evidence {
            val unique = linkedMapOf<String, String>()
            val titles = linkedMapOf<String, MutableSet<String>>()
            for ((path, content) in images) {
                if (content.isBlank()) continue
                val existing = unique.entries.firstOrNull { it.value == content }?.key
                if (existing == null && unique.size == MaxImages) continue
                val key = existing ?: path
                unique[key] = content
                captions[path].orEmpty().lineSequence().filter(String::isNotBlank)
                    .toCollection(titles.getOrPut(key) { linkedSetOf() })
            }
            return copy(images = unique, captions = titles.mapValues { it.value.joinToString("\n") })
        }
    }

    @Throwable(CancellationException::class)
    suspend fun availableChecks(root: String): Result<List<String>> = runCatching {
        catalog.discover(root).map { it.id }
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun check(
        snapshot: ExecutionSnapshot,
        trial: WorkspaceDataSource.Trial,
        artifacts: ExecutionResult.Artifacts,
    ): Result<Evidence> = runCatching {
        // Legacy runs must not trigger retired custom commands when an evaluation is resumed.
        val frozen = snapshot.availableChecks ?: return@runCatching Evidence(listOf())
        val plan = snapshot.inputs.taskChecks
        require(plan.count { !it.uncovered } <= MaxChecks && plan.count { it.uncovered } <= MaxGaps)
        require(plan.map { it.label }.distinct().size == plan.size)
        notify("Проверка результата")
        val collector = Collector()
        val candidates = AutomaticCheck(frozen)
        val selected = workspace.isolated(trial.directory, copyProject = true) { directory ->
            val options = catalog.discover(directory)
            val target = candidates.select(options, artifacts)
            val fixtures = candidates.fixtures(options, artifacts, plan.filter { it.valid() })
            for (test in plan.filter { it.fixture.isBlank() && it.valid() }) {
                collector.observe(test, tasks.count(directory, test))
            }
            if (target != null) {
                collector.project = runProjectCheck(directory, target)
                collector.suiteImages = tasks.screenshots(directory, target)
                if (collector.project?.passed == true && collector.suiteImages.isEmpty() && fixtures.isEmpty() &&
                    target.id.startsWith("gradle:")
                ) {
                    capturePreview(directory, target, artifacts)?.let { collector.frame("Предпросмотр интерфейса", it) }
                }
            }
            fixtures
        }
        for ((target, fixtures) in selected) runComposeChecks(trial, target, fixtures, collector)
        collector.evidence(plan).forAssessment(snapshot, artifacts)
    }.rethrowCancellation()

    // This image illustrates the implementation only. It cannot make a check pass or affect the grade.
    private suspend fun capturePreview(
        directory: String,
        target: Option,
        artifacts: ExecutionResult.Artifacts,
    ): String? = runCatching {
        val probe = tasks.stagePreview(directory, target, artifacts.changedFiles) ?: return@runCatching null
        notify("Снимок интерфейса")
        val result = local.run(directory, "${target.command} --tests *.${probe.name}")
        if (result.exitCode == 0) tasks.observe(directory, probe).image else null
    }.rethrowCancellation().getOrNull()

    private suspend fun runProjectCheck(directory: String, target: Option): VerificationOutcome {
        val outcome = local.run(directory, target.command)
        val detail = buildString {
            appendLine(target.name)
            append(outcome.exitCode?.let { "Код завершения $it" } ?: "Проверка недоступна")
            if (outcome.diagnostic.isNotBlank()) {
                appendLine()
                append(outcome.diagnostic.redactSecrets().diagnosticExcerpt(DiagnosticLimit))
            }
        }
        return VerificationOutcome(VerificationOutcome.Automatic, outcome.exitCode?.let { it == 0 },
            detail, target = target.id)
    }

    /** Replay baseline fixtures in a fresh copy. Never alter the suite whose result was recorded above. */
    private suspend fun runComposeChecks(
        trial: WorkspaceDataSource.Trial,
        target: Option,
        checks: List<TaskCheck>,
        collector: Collector,
    ) {
        notify("Проверка сценариев интерфейса")
        workspace.isolated(trial.directory, copyProject = true) { directory ->
            if (target !in catalog.discover(directory)) return@isolated
            val probes = linkedMapOf<TaskCheck, Probe>()
            for (test in checks) {
                val original = trial.originalTest(test.path) ?: continue
                tasks.stage(directory, test, original)?.also { probes[test] = it }
            }
            if (probes.isEmpty()) return@isolated
            // Probe names are generated by the host. No user or model strings are interpolated into arguments.
            val filters = probes.values.joinToString(" ") { "--tests *.${it.name}" }
            val result = local.run(directory, "${target.command} $filters")
            for ((test, probe) in probes) {
                val observation = tasks.observe(directory, probe)
                collector.observe(test, observation.count.takeIf { result.exitCode == 0 })
                if (observation.count != null) observation.image?.let { collector.frame(test.label, it) }
            }
        }
    }

    private class Collector {

        var project: VerificationOutcome? = null
        var suiteImages = listOf<String>()
        private val measured = mutableMapOf<TaskCheck, VerificationOutcome>()
        private val images = linkedMapOf<String, String>()
        private val captions = linkedMapOf<String, String>()

        fun observe(test: TaskCheck, count: Int?) {
            if (count == null) return
            val unit = if (test.fixture.isBlank()) "Вхождений в файле" else "Видимых элементов"
            val detail = "$unit — $count. Ожидалось — ${test.count}."
            measured[test] = VerificationOutcome(test.label, count == test.count, detail, control = true)
        }

        fun frame(title: String, content: String) {
            if (content.isBlank()) return
            val name = "heartbeat-check-${Uuid.random()}.png"
            images[name] = content
            captions[name] = title.redactSecrets()
        }

        fun evidence(plan: List<TaskCheck>): Evidence {
            suiteImages.forEachIndexed { index, png -> frame("Снимок из тестов проекта · ${index + 1}", png) }
            val suite = project ?: VerificationOutcome(
                VerificationOutcome.Automatic, null,
                "Подходящая проверка для этих изменений не найдена. Результат не подтверждён.",
            )
            val outcomes = plan.map { test ->
                val reason = if (test.uncovered) {
                    "Не найден воспроизводимый сценарий проекта. Условие не проверено."
                } else {
                    "Не удалось получить измерение. Проверьте файл или исходный сценарий."
                }
                measured[test] ?: VerificationOutcome(test.label, null, reason, control = true)
            }
            return Evidence(listOf(suite) + outcomes, images, captions)
        }
    }
}

private fun TaskCheck.valid(): Boolean {
    val bounded = !uncovered && text.isNotBlank() && count in 0..MaxOccurrences
    return bounded && listOf(title, path, text, fixture, click).all { it.length <= MaxText && !containsSecrets(it) }
}

internal val ExecutionResult.Artifacts.reviewDiff: String get() = compactDiff ?: implementationDiff

internal val ExecutionResult.Artifacts.incomplete: Boolean get() = omittedFiles || compactOmitted
