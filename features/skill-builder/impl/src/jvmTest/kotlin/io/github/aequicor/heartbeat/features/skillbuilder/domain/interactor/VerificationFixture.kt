package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationPlan
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forOriginalTask
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers

internal open class VerificationFixture {

    private val testThreads = SkillTestDispatchers()

    protected val candidate = Hypothesis("private-name", "main-task", throughRepeatLimit = 1,
        files = mapOf("AGENTS.md" to "private-rule"))
    protected var rubric = Rubric(listOf(Criterion(title = "correct", gate = 3)))
    protected var supplement: (() -> String)? = null
    private val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
    protected var proposal: String? = null
    protected var includeSecondSource = false
    protected var noFinalText = false
    protected var reviewOnly = false
    protected var intermediateFailure = false
    protected var kotlinRepair = false
    protected val trigger = "shared/src/commonMain/kotlin/ru/aequicor/uikit/components/dropdown/" +
        "AuroraDropdownTrigger.kt"
    protected val badLine = "                StateDescription = value"
    protected val fixedLine = "                stateDescription = value"
    protected val promptLog = mutableListOf<Pair<String, String>>()
    protected val records = mutableListOf<ExecutionResult>()
    protected val temporary = mutableSetOf<Path>()
    protected val frames = mutableListOf<List<String>>()
    protected val storedImages = mutableListOf<Map<String, String>>()
    protected var evaluation = """{"rows":[{"id":1,"level":3,"evidence":"done"}],"regressions":[]}"""

    protected fun checkpoint(vararg checks: VerificationOutcome) = ExecutionResult(
        "row", candidate.id, 1, variant = candidate, outcomes = checks.toList(),
        artifacts = ExecutionResult.Artifacts(), assessmentReady = true,
    )

    protected fun snapshot(row: ExecutionResult) = ExecutionSnapshot(
        Experiment("p", prompt = "main-task", hypotheses = listOf(candidate), rubric = rubric).forOriginalTask(),
        "hash", rubric = rubric, results = listOf(row), usesOriginalPrompt = true,
    )

    protected suspend fun resume(row: ExecutionResult, available: List<String>? = null): ExecutionResult {
        val directory = Files.createTempDirectory("heartbeat-replay-").toRealPath()
        return try {
            val verification = VerificationInteractor(
                workspace, CheckDataSource { _, _ -> error("unexpected check on resume") },
                ProjectCheckCatalogImpl(testThreads.io), TaskCheckDataSourceImpl(testThreads.io, workspace),
            ) {}
            val runner = ExecutionInteractor(
                dao(), ScriptedAgent(directory), workspace, verification,
            ) {}
            runner.resumeAssessment(snapshot(row).copy(availableChecks = available), row, directory.toString())
                .getOrThrow()
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    protected suspend fun execute(
        checker: CheckDataSource,
        secondModule: Boolean = false,
        wrap: (WorkspaceDataSource.Trial) -> WorkspaceDataSource.Trial = { it },
    ): ExecutionResult {
        val root = Files.createTempDirectory("heartbeat-verification-").toRealPath()
        val directory = root.toString()
        val folder = workspace.temporary(directory)
        try {
            Files.writeString(root.resolve("task.txt"), "original")
            Files.writeString(root.resolve("package.json"), """{"scripts":{"test":"check-mock"}}""")
            if (secondModule) {
                val child = Files.createDirectory(root.resolve("orders"))
                Files.writeString(child.resolve("package.json"), """{"scripts":{"test":"check-mock"}}""")
            }
            if (kotlinRepair) {
                val wrapper = if (java.io.File.separatorChar == '\\') "gradlew.bat" else "gradlew"
                Files.writeString(root.resolve(wrapper), "")
                Files.writeString(root.resolve("settings.gradle.kts"), """include(":shared")""")
                Files.createDirectories(root.resolve(trigger).parent)
                Files.writeString(root.resolve("shared/build.gradle.kts"),
                    "plugins { alias(libs.plugins.kotlinMultiplatform) }\nkotlin { jvm() }")
            } else if (proposal != null) Files.writeString(root.resolve("Cart.ts"), "const price = 3;")
            if (includeSecondSource) Files.writeString(root.resolve("Basket.ts"), "const sku = 7;")
            val hash = workspace.fingerprint(directory)
            val retired = VerificationPlan(
                tests = "obsolete",
                task = VerificationPlan.Case("second-task", "second-secret"),
                counterexample = VerificationPlan.Case("unrelated-task", "negative-secret"),
            )
            val input = Experiment(
                "p", prompt = "main-task", writeInProject = true,
                verificationPlan = retired, hypotheses = listOf(candidate), rubric = rubric,
            ).forOriginalTask()
            val agent = ScriptedAgent(root)
            val catalog = ProjectCheckCatalogImpl(testThreads.io)
            val verification = VerificationInteractor(
                workspace, checker, catalog, TaskCheckDataSourceImpl(testThreads.io, workspace),
            ) {}
            val available = verification.availableChecks(directory).getOrThrow()
            val snapshot = ExecutionSnapshot(
                input, hash, rubric = rubric, availableChecks = available, usesOriginalPrompt = true,
                repairCompilation = proposal != null,
            )
            val runner = ExecutionInteractor(dao(), agent, workspace, verification) {}
            workspace.prepare(folder, directory, hash, transactional = true)
            try {
                val trial = workspace.variant(folder, candidate.files)
                return runner.execute(snapshot, wrap(trial), candidate, 1).getOrThrow()
            } finally {
                workspace.recover(folder, directory, hash, applied = false)
                assertEquals(hash, workspace.fingerprint(directory))
            }
        } finally {
            workspace.clean(folder)
            root.toFile().deleteRecursively()
        }
    }

    private fun dao(): ExperimentDataSource {
        val type = ExperimentDataSource::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "start" -> Unit
                "record" -> {
                    records.add(args[0] as ExecutionResult)
                    @Suppress("UNCHECKED_CAST")
                    storedImages.add(args[2] as Map<String, String>)
                    Unit
                }
                else -> error(method.name)
            }
        } as ExperimentDataSource
    }

    private inner class ScriptedAgent(private val project: Path) : AgentDataSource {

        override val engines = mapOf<String, String>()

        override suspend fun legacyImage(experiment: String, execution: String): String? = null

        override suspend fun verifyRelease(snapshot: String) = Unit

        override suspend fun discover(input: Experiment, folder: String) = error("unexpected")

        override suspend fun checkDelivery(experiment: String) = error("unexpected")

        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) =
            error("unexpected")

        override suspend fun ask(
            input: Experiment,
            directory: String,
            phase: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
            onEdited: suspend (Set<String>) -> Unit,
            isolatedReview: Boolean,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            val path = Path.of(directory)
            if (path != project) temporary.add(path)
            promptLog.add(phase to prompt.text)
            return when (phase) {
                "Оценка" -> {
                    assertTrue(isolatedReview)
                    if (Files.exists(project.resolve("task.txt"))) {
                        assertFalse(path == project)
                        val expected = Files.readString(project.resolve("task.txt"))
                        assertEquals(expected, Files.readString(path.resolve("task.txt")))
                    }
                    for (token in listOf("private-rule", "private-name", "negative-secret",
                        "second-secret", "control-output", "specific failure")) {
                        assertFalse(token in prompt.text, token)
                    }
                    frames.add(prompt.frames)
                    val text = if (frames.size == 1) evaluation else supplement?.invoke() ?: evaluation
                    Reply(
                        text, charge = ExecutionResult.Charge(0.1, "USD"),
                        compiled = false.takeIf { intermediateFailure },
                        diagnostic = "earlier attempt failed".takeIf { intermediateFailure },
                        assessmentActions = setOf("check-ui", "probe-ui"),
                    )
                }
                "Исправление сборки" -> {
                    assertTrue(isolatedReview)
                    assertTrue(Files.list(path).use { it.findAny().isEmpty })
                    if (kotlinRepair) {
                        assertTrue("Unresolved reference 'StateDescription'" in prompt.text)
                        assertTrue("70 | $badLine" in prompt.text)
                        assertFalse(project.toString() in prompt.text)
                    } else assertTrue("Cannot find name" in prompt.text)
                    assertFalse("private-worker" in prompt.text || "private-rule" in prompt.text)
                    assertFalse(input.writeInProject)
                    assertTrue(input.attachments.isEmpty() && prompt.files.isEmpty())
                    if (proposal == "cancel") throw CancellationException("Stopped")
                    Reply(checkNotNull(proposal))
                }
                "Исполнение" -> executeWorker(path, prompt, onEdited, hasExecutionChanges)
                else -> error(phase)
            }
        }

        private suspend fun executeWorker(
            path: Path,
            prompt: PromptMessage,
            onEdited: suspend (Set<String>) -> Unit,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            assertEquals(project, path)
            assertEquals("main-task", prompt.text)
            assertTrue(prompt.contract.isEmpty())
            assertEquals("original", Files.readString(path.resolve("task.txt")))
            return when {
                reviewOnly -> Reply("Review complete")
                kotlinRepair -> failedKotlinBuild(path, onEdited)
                else -> writeWorkerChanges(path, onEdited, hasExecutionChanges)
            }
        }

        private suspend fun failedKotlinBuild(path: Path, onEdited: suspend (Set<String>) -> Unit): Reply {
            val source = path.resolve(trigger)
            val code = "package sample\nimport androidx.compose.ui.semantics.SemanticsPropertyReceiver\n" +
                "import androidx.compose.ui.semantics.stateDescription\n" + "\n".repeat(65) +
                "fun SemanticsPropertyReceiver.trigger(value: String) {\n$badLine\n}\n"
            Files.writeString(source, code)
            onEdited(setOf(trigger))
            val diagnostic = "e: ${source.toUri()}:70:17 Unresolved reference 'StateDescription'."
            return Reply("private-worker", compiled = false, diagnostic = diagnostic)
        }

        private suspend fun writeWorkerChanges(
            path: Path,
            onEdited: suspend (Set<String>) -> Unit,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply {
            Files.writeString(path.resolve("task.txt"), "result")
            val edits = mutableSetOf("task.txt")
            if (proposal != null) {
                Files.writeString(path.resolve("Cart.ts"), "const price = 3;\nconst value = missing;")
                if (includeSecondSource) {
                    Files.writeString(path.resolve("Basket.ts"), "const sku = 7;\nconst item = unknownKey;")
                    edits.add("Basket.ts")
                }
                edits.add("Cart.ts")
            }
            if (Files.isDirectory(path.resolve("orders"))) {
                edits += listOf("orders/Order.ts", "Price.ts")
                Files.writeString(path.resolve("orders/Order.ts"), "order")
                Files.writeString(path.resolve("Price.ts"), "price")
            }
            onEdited(edits)
            return if (noFinalText) {
                assertTrue(checkNotNull(hasExecutionChanges).invoke())
                Reply("")
            } else Reply("private-worker")
        }
    }
}
