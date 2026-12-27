package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.PendingPermission
import io.github.aequicor.heartbeat.features.aiengine.api.session.PermissionOption
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionListConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionPage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionQuestionnaire
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTurn
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallLimits
import io.github.aequicor.heartbeat.features.skillbuilder.data.recovery.ToolCallWatchdog
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

class AgentPermissionTest {

    private companion object {
        const val MillisPerMinute = 60_000L
        val PollSeconds = ToolCallWatchdog.PollMillis.milliseconds
    }

    private val testThreads = SkillTestDispatchers()

    @Test
    fun executorCanReadOnlyTaskFilesAndKeepsTheOriginalPrompt() = checkTaskFiles()

    @Test
    fun cancelledExecutorRemovesTemporaryTaskFiles() = checkTaskFiles(cancel = true)

    @Test
    fun textOnlyExecutorGetsOriginalBinaryAndTextFilesByPath() = checkTaskFiles(embedded = false)

    @Test
    fun executorDoesNotStageResourcesInTheSourceProject() = checkTaskFiles(inView = false)

    private fun checkTaskFiles(
        inView: Boolean = true,
        cancel: Boolean = false,
        embedded: Boolean = true,
    ) = runBlocking {
        val folder = Files.createTempDirectory("task-files-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val io = testThreads.io
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true, attachmentsSupported = embedded)
            val view = Files.createDirectory(folder.resolve("work"))
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, {}, {}, io,
                attachmentFiles = PromptAttachmentDataSourceImpl(folder.toString(), io),
                isExecutionView = { inView && it == view.toString() },
            )
            fun add(name: String, mime: String, bytes: ByteArray): PromptAttachment {
                val relative = "skill-builder/user/$name"
                val file = folder.resolve("attachments").resolve(relative)
                Files.createDirectories(file.parent)
                Files.write(file, bytes)
                return PromptAttachment(name = name, mimeType = mime, managedPath = relative)
            }
            val png = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            )
            val picture = add("clipboard-1.png", "image/png", png)
            val note = add("заметки.txt", "text/plain", "данные".encodeToByteArray())
            val audio = add("sound.mp3", "audio/mpeg", byteArrayOf(-1, -5, 0, 1))
            val deferred = add("large.txt", "text/plain", "deferred".encodeToByteArray()).copy(deferred = true)
            val hidden = add("expected.png", "image/png", png + 0)
            val input = Experiment(
                "project", prompt = "Сравни с образцом. ", engine = engine.key.id,
                promptDetails = Experiment.Details(files = listOf(picture, note, audio, deferred)),
                expectedDetails = Experiment.Details(files = listOf(hidden)),
            )
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint")
            dao.begin(snapshot, view.toString(), folder.toString())
            dao.start(snapshot.id, ExecutionResult("execution", "baseline", 1))
            withTimeout(10_000) {
                val request = async {
                    agent.ask(
                        input.forRole(false), view.toString(), "Исполнение", input.render(PromptStage.Execution),
                        snapshot = snapshot.id, execution = "execution",
                    )
                }
                val turn = engine.sent.receive()
                assertEquals(input.prompt, turn.text)
                val files = turn.promptFiles.filterIsInstance<SessionEvent.PromptFile.Resource>()
                if (embedded) {
                    assertEquals(listOf(picture.name, note.name, audio.name), files.map { it.name })
                    val binary = assertIs<SessionEvent.PromptFile.Resource.Content.Binary>(files.first().content)
                    assertContentEquals(png, Base64.decode(binary.base64))
                } else {
                    assertTrue(files.isEmpty())
                    assertEquals(SessionEvent.PromptFile.Text("заметки.txt\nданные"), turn.promptFiles.first())
                }
                val link = turn.promptFiles.filterIsInstance<SessionEvent.PromptFile.ResourceLink>().single()
                assertEquals("deferred", Files.readString(Path.of(URI(link.uri))))
                val staged = Files.list(view).use { it.toList() }
                assertEquals(if (inView) 3 else 0, staged.size)
                if (inView) {
                    val paths = assertIs<SessionEvent.PromptFile.Text>(turn.promptFiles.last()).content
                    assertFalse(hidden.name in paths)
                    assertTrue(deferred.name in paths)
                    for (file in listOf(picture, note, audio)) {
                        val line = paths.lineSequence().single { file.name in it }
                        val path = staged.single { it.fileName.toString() in line }
                        val source = folder.resolve("attachments").resolve(file.managedPath)
                        assertContentEquals(Files.readAllBytes(source), Files.readAllBytes(path))
                    }
                }
                if (cancel) request.cancelAndJoin() else {
                    engine.complete(turn)
                    request.await()
                }
                assertTrue(Files.list(view).use { it.findAny().isEmpty })
                assertContentEquals(png, Files.readAllBytes(folder.resolve("attachments").resolve(picture.managedPath)))
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun evaluatorCanMeasureOriginalPixelsOnlyInItsIsolatedView() = runBlocking {
        val folder = Files.createTempDirectory("review-images-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val io = testThreads.io
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true, attachmentsSupported = true)
            val view = Files.createDirectory(folder.resolve("view"))
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, {}, {}, io,
                attachmentFiles = PromptAttachmentDataSourceImpl(folder.toString(), io),
                isExecutionView = { it == view.toString() },
            )
            val png = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            )
            val attachment = PromptAttachment(name = "sample.png", mimeType = "image/png",
                managedPath = "skill-builder/user/original.png")
            val original = folder.resolve("attachments").resolve(attachment.managedPath)
            Files.createDirectories(original.parent)
            Files.write(original, png)
            val input = Experiment("project", engine = engine.key.id,
                expectedDetails = Experiment.Details(files = listOf(attachment)))
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint")
            dao.begin(snapshot, view.toString(), folder.toString())
            dao.start(snapshot.id, ExecutionResult("execution", "baseline", 1))
            withTimeout(10_000) {
                val request = async {
                    agent.ask(input, view.toString(), "Оценка", input.render(PromptStage.Evaluation),
                        snapshot = snapshot.id, execution = "execution", isolatedReview = true)
                }
                val turn = engine.sent.receive()
                val staged = Files.list(view).use { it.toList().single() }
                assertTrue(staged.fileName.toString() in turn.text)
                assertTrue(attachment.name in turn.text)
                assertContentEquals(png, Files.readAllBytes(staged))
                engine.complete(turn)
                request.await()
                assertTrue(Files.notExists(staged))
                assertContentEquals(png, Files.readAllBytes(original))
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun hypothesisAgentReceivesExpectedImagesAndDocumentsAfterReload() = runBlocking {
        val folder = Files.createTempDirectory("agent-expected-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(folder.resolve("project"))
            val engine = TestEngine(scripted = true, attachmentsSupported = true)
            val io = testThreads.io
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, {}, {}, io,
                attachmentFiles = PromptAttachmentDataSourceImpl(folder.toString(), io),
            )
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io), folder.resolve("tmp"))
            val author = HypothesisInteractor(agent, workspace, ExperimentInteractor())
            val png = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            )
            fun attach(name: String, bytes: ByteArray, deferred: Boolean): PromptAttachment {
                val path = "skill-builder/образец 1/$name"
                val file = folder.resolve("attachments").resolve(path)
                Files.createDirectories(file.parent)
                Files.write(file, bytes)
                return PromptAttachment(
                    name = name, mimeType = if (name.endsWith(".png")) "image/png" else "text/plain",
                    sizeBytes = bytes.size.toLong(), managedPath = path, deferred = deferred,
                    description = "Образец для $name",
                )
            }
            val expected = listOf(
                attach("inline.png", png, false),
                attach("readme.txt", "Пример".encodeToByteArray(), false),
                attach("later.png", png, true),
                attach("later.txt", "отложенный текст".encodeToByteArray(), true),
            )
            val input = Experiment(
                "project", engine = engine.key.id, prompt = "Review", expected = "Как на образце",
                expectedDetails = Experiment.Details(files = expected),
            )
            dao.save(input.copy(templates = input.prompts))
            val saved = dao.list().single()
            assertTrue(saved.render(PromptStage.Execution).attachedFiles.isEmpty())
            withTimeout(10_000) {
                val run = async { author.generate(saved, null, project.toString()).getOrThrow() }
                val turn = engine.sent.receive()
                assertTrue("<expected_attachments>" in turn.text)
                val names = turn.text.substringAfter("<expected_attachments>")
                    .substringBefore("</expected_attachments>")
                expected.forEachIndexed { index, file ->
                    assertTrue("${index + 1}. \"${file.name}\"" in names)
                    assertEquals(1, names.split("description: \"${file.description}\"").size - 1)
                    assertFalse(file.managedPath in turn.text)
                }
                assertEquals(4, turn.promptFiles.size)
                val image = assertIs<SessionEvent.PromptFile.Resource>(turn.promptFiles[0])
                assertEquals("image/png", image.mimeType)
                assertNull(image.description)
                val binary = assertIs<SessionEvent.PromptFile.Resource.Content.Binary>(image.content)
                assertContentEquals(png, Base64.decode(binary.base64))
                val text = assertIs<SessionEvent.PromptFile.Resource>(turn.promptFiles[1])
                assertEquals("Пример", assertIs<SessionEvent.PromptFile.Resource.Content.Text>(text.content).value)
                for (i in 2..3) {
                    val link = assertIs<SessionEvent.PromptFile.ResourceLink>(turn.promptFiles[i])
                    assertEquals(expected[i].name, link.name)
                    assertEquals(expected[i].mimeType, link.mimeType)
                    assertEquals(expected[i].description, link.description)
                    val path = Path.of(URI(link.uri))
                    assertEquals(folder.resolve("attachments").resolve(expected[i].managedPath), path)
                    val original = if (i == 2) png else "отложенный текст".encodeToByteArray()
                    assertContentEquals(original, Files.readAllBytes(path))
                    assertEquals(expected[i].sizeBytes, link.sizeBytes)
                }
                assertFalse("отложенный текст" in turn.text)
                val reply = """[{"name":"А","prompt":"Review in detail","files":{}}]"""
                val message = SessionTimelineItem.AgentMessage("r", listOf(SessionContent.Text(reply)))
                engine.completeWith(turn, listOf(message))
                assertEquals(1, run.await().size)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun hypothesisTurnKeepsDeferredTextOutsideTheProjectAndRemovesItAfterwards() = runBlocking {
        val folder = Files.createTempDirectory("agent-hypothesis-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val project = Files.createDirectory(folder.resolve("project"))
            val engine = TestEngine(scripted = true)
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val agent = AgentDataSourceImpl(engine, dao, {}, {}, {}, {}, testThreads.io)
            val input = Experiment(
                "project", engine = engine.key.id,
                attachments = mapOf("note" to "Legacy text"), deferred = setOf("note"),
            )
            dao.save(input)
            val name = ".attachment-${java.util.UUID.randomUUID()}.txt"
            val prompt = PromptMessage(Json.encodeToString(name), "", mapOf("note" to name))
            withTimeout(10_000) {
                val run = async { agent.ask(input, project.toString(), AgentDataSource.HypothesisPhase, prompt) }
                val turn = engine.sent.receive()
                val file = Path.of(Json.decodeFromString<String>(turn.text))
                assertFalse(file.startsWith(project))
                assertTrue(Files.list(project).use { it.findAny().isEmpty })
                assertEquals("Legacy text", Files.readString(file))
                engine.complete(turn)
                assertEquals("done", run.await().text)
                assertTrue(Files.notExists(file))
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun chatCannotFallBackToTheSharedEngineOrUseAnOrdinaryDraft() = runBlocking {
        val folder = Files.createTempDirectory("private-chat-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val shared = TestEngine(scripted = true)
            val privateEngine = TestEngine(scripted = true)
            val io = testThreads.io
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io), folder.resolve("tmp"))
            val created = mutableListOf<String?>()
            val facade = object : AiEngineFacade by shared {
                override fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String?): AiEngine? {
                    created += analysisDirectory
                    return privateEngine.takeIf { created.size > 1 }
                }
            }
            val agent = AgentDataSourceImpl(facade, dao, {}, {}, {}, {}, io)
            val input = Experiment("project", engine = shared.key.id)
            dao.save(input)
            suspend fun ask(directory: String) =
                agent.ask(input, directory, AgentDataSource.AssistantPhase, PromptMessage("Analyse", ""))
            assertFailsWith<IllegalStateException> { ask(folder.toString()) }
            assertFailsWith<IllegalStateException> {
                workspace.isolated(null, copyProject = false, forDraft = true) { agent.discover(input, it) }
            }
            withTimeout(10_000L) {
                workspace.isolated(null, copyProject = false, forDraft = true) { directory ->
                    agent.discover(input, directory)
                    assertEquals(directory, created.last())
                    coroutineScope {
                        val reply = async { ask(directory) }
                        privateEngine.complete(privateEngine.sent.receive())
                        assertEquals("done", reply.await().text)
                    }
                }
            }
            assertEquals(2, created.size)
            assertTrue(created.all { it != null && Files.notExists(Path.of(it)) })
            assertEquals(1, privateEngine.disposed)
            assertEquals(2, privateEngine.closed)
            assertEquals(0, shared.closed)
            assertTrue(shared.prompts.isEmpty())
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun windowsDraftSharesOnePrivateAcpRuntimeUntilDisposalBeforeDirectoryCleanup() {
        if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) return
        runBlocking {
            val folder = Files.createTempDirectory("draft-acp-").toRealPath()
            val connection = object : DatabaseConnection {
                override val driver = JvmSqlDriverFactory(folder.toString())
                    .create("test.db", HeartbeatDatabase.Schema)
            }
            val created = mutableListOf<DirectoryHoldingEngine>()
            try {
                val project = Files.createDirectory(folder.resolve("project"))
                Files.writeString(project.resolve("source.txt"), "original")
                val shared = TestEngine(scripted = true)
                val live = shared.getOrCreateSession(SessionConfig(workingDirectory = project.toString()))
                shared.sessions.value = mapOf(live.key to SessionStatus.Idle)
                val facade = object : AiEngineFacade by shared {
                    override fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String?): AiEngine {
                        assertNull(analysisDirectory)
                        assertEquals(shared.key, key)
                        return DirectoryHoldingEngine().also { created += it }
                    }
                }
                val io = testThreads.io
                val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
                val workspace = WorkspaceDataSourceImpl(io, ProjectSettingsDataSourceImpl(io), folder.resolve("tmp"))
                val agent = AgentDataSourceImpl(facade, dao, {}, {}, {}, {}, io, workspace::isDraftCopy)
                val input = Experiment("project", engine = shared.key.id)
                dao.save(input)
                val scratch = withTimeout(10_000L) {
                    workspace.isolated(project.toString(), copyProject = true, forDraft = true) { directory ->
                        agent.discover(input, directory)
                        val runtime = created.single()
                        assertEquals(0, runtime.engine.disposed)
                        assertEquals(1, runtime.engine.closed)
                        coroutineScope {
                            val answer = async {
                                agent.ask(input, directory, DraftPhase, PromptMessage("Check", ""))
                            }
                            runtime.engine.complete(runtime.engine.sent.receive())
                            assertEquals("done", answer.await().text)
                        }
                        assertEquals(listOf(true, false), runtime.opened.map { it.preview })
                        assertTrue(runtime.opened.all { it.workingDirectory == directory })
                        assertEquals(2, runtime.engine.closed)
                        assertEquals(0, runtime.engine.disposed)
                        Path.of(directory)
                    }
                }
                val runtime = created.single()
                assertEquals(1, runtime.engine.disposed)
                assertEquals("original", runtime.sourceAtDispose)
                assertTrue(Files.notExists(scratch))
                assertEquals("original", Files.readString(project.resolve("source.txt")))
                assertEquals(0, shared.disposed)
                assertEquals(0, shared.closed)
                assertTrue(shared.prompts.isEmpty())
                assertEquals(SessionStatus.Idle, shared.sessions.value[live.key])
            } finally {
                created.forEach { it.releaseHandle() }
                connection.driver.close()
                folder.toFile().deleteRecursively()
            }
        }
    }

    /** Simulate a helper retaining its cwd after both session/close calls, until its own runtime exits. */
    private class DirectoryHoldingEngine(val engine: TestEngine = TestEngine(scripted = true)) : AiEngine by engine {
        val opened = mutableListOf<SessionConfig>()
        private var directoryHandle: WinNT.HANDLE? = null
        var sourceAtDispose: String? = null

        override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session {
            if (directoryHandle == null) {
                val handle = Kernel32.INSTANCE.CreateFile(
                    checkNotNull(config.workingDirectory), WinNT.GENERIC_READ,
                    WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE, null, WinNT.OPEN_EXISTING,
                    WinNT.FILE_FLAG_BACKUP_SEMANTICS, null,
                )
                check(handle != null && handle != WinBase.INVALID_HANDLE_VALUE) {
                    "CreateFile failed with ${Kernel32.INSTANCE.GetLastError()}"
                }
                directoryHandle = handle
            }
            opened += config
            return engine.getOrCreateSession(config, existing)
        }

        override suspend fun dispose() {
            try {
                val root = Path.of(checkNotNull(opened.first().workingDirectory))
                sourceAtDispose = Files.readString(root.resolve("source.txt"))
                engine.dispose()
            } finally {
                releaseHandle()
            }
        }

        fun releaseHandle() {
            val handle = directoryHandle ?: return
            check(Kernel32.INSTANCE.CloseHandle(handle))
            directoryHandle = null
        }
    }

    @Test
    fun eachRequestRequiresItsOwnAnswerDespiteReplaysAndDelayedRemoval() = runBlocking {
        val folder = Files.createTempDirectory("agent-requests").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine()
            val requests = Channel<List<AgentRequest>>(Channel.UNLIMITED)
            val agent = AgentDataSourceImpl(
                engine, dao,
                { entries -> if (entries.none { it.acknowledged }) requests.trySend(entries) },
                {}, {}, {}, testThreads.io,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            val prompt = PromptMessage("Check the filter.", "")
            suspend fun ask() = agent.ask(input, folder.toString(), "stage", prompt)
            withTimeout(10_000) {
                val run = async { ask() }
                val first = requests.receive()
                assertEquals(listOf("one", "two"), first.map { it.id })
                assertTrue(engine.answers.isEmpty())
                agent.answer(first[0], "no", mapOf())
                agent.answer(first[0], "no", mapOf())
                assertEquals(listOf(first[1]), requests.receive())
                assertEquals(1, engine.answers.size)
                val command = first[1]
                assertEquals("proceed_once", command.allowOnce)
                agent.answer(command, "proceed_once_and_switch_to_default", mapOf())
                agent.answer(command, "proceed_always_project", mapOf())
                assertEquals(1, engine.answers.size)
                agent.answer(command, "proceed_once", mapOf())
                val question = requests.receive().single()
                assertFalse(question.permission)
                assertEquals("question", question.id)
                agent.answer(question, "decline", mapOf())
                assertTrue(requests.receive().isEmpty())
                assertEquals("done", run.await().text)
                assertEquals(3, engine.answers.size)
                assertEquals(SessionEvent.AnswerPermission("one", "no"), engine.answers[0])
                assertEquals(SessionEvent.AnswerPermission("two", "proceed_once"), engine.answers[1])
                assertTrue(engine.answers[2] is SessionEvent.AnswerQuestionnaire)
                assertEquals(AgentDataSource.Delivery.NoOutstandingAnswer, agent.checkDelivery(input.id))

                val next = async { ask() }
                val fresh = requests.receive().single()
                assertTrue(fresh.session != first[0].session)
                agent.answer(first[0], "no", mapOf())
                assertEquals(3, engine.answers.size)
                agent.answer(fresh, "yes", mapOf())
                assertEquals("done", next.await().text)
                assertEquals(SessionEvent.AnswerPermission("one", "yes"), engine.answers.last())
                assertEquals(listOf(prompt.text, prompt.text), engine.prompts)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun executorQuestionnaireIsDeclinedAutomaticallyWhileTheSeriesRuns() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.sent.receive()
        engine.questionnaire(SessionQuestionnaire("q-1", "Нужны уточнения по задаче", listOf()))
        assertEquals("done", run.await().text)
        val expected: List<SessionEvent> = listOf(
            SessionEvent.AnswerQuestionnaire("q-1", QuestionnaireAnswer.Decline),
        )
        assertEquals(expected, engine.answers)
        assertTrue("Запрос агента отклонён автоматически: серия идёт без оператора" in engine.logs)
    }

    @Test
    fun completedReplySurvivesCloseTimeoutAndOnlyReleaseIsRetried() = runBlocking {
        val folder = Files.createTempDirectory("agent-close-timeout").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true).apply { closeTimeouts = 1 }
            val agent = AgentDataSourceImpl(engine, dao, {}, {}, {}, {}, testThreads.io)
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint", usesVariantPrompt = true)
            dao.begin(snapshot, folder.toString(), folder.toString())
            val row = ExecutionResult("execution", "baseline", 1)
            dao.start(snapshot.id, row)
            withTimeout(10_000) {
                val result = async {
                    agent.ask(input, folder.toString(), "Исполнение", PromptMessage("review", ""), snapshot.id, row.id)
                }
                engine.complete(engine.sent.receive())
                assertEquals("done", result.await().text)
            }
            assertEquals(1, dao.access { unconfirmedSessions(snapshot.id).executeAsList().size })
            agent.verifyRelease(snapshot.id)
            assertTrue(dao.access { unconfirmedSessions(snapshot.id).executeAsList().isEmpty() })
            assertEquals(2, engine.closed)
            assertEquals(1, engine.prompts.size)
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun evaluatorPromptIsPublishedBeforeTurn() = runBlocking {
        val folder = Files.createTempDirectory("agent-evaluator").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val events = mutableListOf<ExecutionResult.Activity>()
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, { events += it }, {}, testThreads.io,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            withTimeout(10_000) {
                val run = async {
                    agent.ask(input, folder.toString(), "Оценка", PromptMessage("score this", ""))
                }
                val turn = engine.sent.receive()
                engine.completeWith(turn, listOf(
                    SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("ok"))),
                ))
                assertEquals("ok", run.await().text)
            }
            assertTrue(events.any {
                it.phase == "Оценка" && it.kind == "prompt" && "score this" in it.detail
            })
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun evaluatorWithSelectedWriteModeStartsIsolatedReview() = runBlocking {
        val folder = Files.createTempDirectory("agent-evaluator-write").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(
                engine, dao, {}, {}, {}, {}, testThreads.io,
            )
            val base = Experiment("project", engine = engine.key.id)
            val input = base.withAssessment(
                EngineProfile(engine.key.id, mode = "workspace-write"),
            ).forRole(evaluating = true)
            assertTrue(input.writeInProject)
            dao.save(input)
            val snapshot = ExecutionSnapshot(input, "fingerprint")
            dao.begin(snapshot, folder.toString(), folder.toString(), generation = true)
            dao.start(snapshot.id, ExecutionResult("execution", "baseline", 1))
            withTimeout(10_000) {
                val run = async {
                    agent.ask(
                        input, folder.toString(), "Оценка", PromptMessage("score this", ""),
                        snapshot = snapshot.id, execution = "execution", isolatedReview = true,
                    )
                }
                val turn = engine.sent.receive()
                engine.completeWith(turn, listOf(
                    SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("ok"))),
                ))
                assertEquals("ok", run.await().text)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun oneTimeApprovalMustBeUnambiguousAndPreserveTheMode() = runBlocking {
        val session = TestEngine().getOrCreateSession(SessionConfig())
        val plain = PermissionOption("proceed_once", "Allow", "allow_once")
        val switch = PermissionOption("proceed_once_and_switch_to_default", "Switch", "allow_once")
        val always = PermissionOption("always", "Always", "allow_always")
        fun mapped(vararg options: PermissionOption) =
            PendingPermission("one", "tool", "Run check", options.toList()).toRequest(session)

        assertEquals(plain.id, mapped(plain, switch).allowOnce)
        assertEquals(plain.id, mapped(switch, plain, plain).allowOnce)
        assertEquals(null, mapped(switch).allowOnce)
        assertEquals(null, mapped(always).allowOnce)
        assertEquals(null, mapped(plain, always.copy(id = plain.id)).allowOnce)
        val collision = mapped(plain, plain.copy(kind = "reject_once"))
        assertEquals(null, collision.allowOnce)
        assertEquals(setOf("cancel"), collision.options.keys)
        assertEquals(null, mapped(plain.copy(id = "a"), plain.copy(id = "b")).allowOnce)
        assertFalse(mapped(always).approvalOffered)
    }

    @Test
    fun completedExecutionWithChangesNeedsNoChatMessage() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.completeWith(turn, listOf(
            SessionTimelineItem.AgentMessage("reason", listOf(SessionContent.Text("private")), reasoning = true),
            SessionTimelineItem.AgentMessage("empty", listOf(SessionContent.Text("   "))),
        ))
        assertEquals("", run.await().text)
        assertEquals(listOf("ORIGINAL_USER_PROMPT"), engine.prompts)
        assertEquals(1, engine.closed)
    }

    @Test
    fun emptyExecutionAsksOnlyForTheSummaryInTheSameSession() = withAgent(hasChanges = { false }) { engine, ask ->
        val run = async { ask() }
        val task = engine.sent.receive()
        engine.completeWith(task, listOf())
        val summary = engine.sent.receive()
        assertTrue(summary.turnId != task.turnId)
        assertFalse(task.text in summary.text)
        assertTrue("only a brief summary" in summary.text)
        assertTrue(summary.promptFiles.isEmpty())
        assertEquals(task.validatedSettings, summary.validatedSettings)
        assertEquals(0, engine.closed)
        engine.complete(summary)
        assertEquals("done", run.await().text)
        assertEquals(2, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun stoppedWorkerCannotTriggerAnotherPromptOrSkipFailure() = withAgent(hasChanges = { true }) { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Idle, SessionTurn.Status.Stopped)
        assertEquals("Агент не завершил задачу", run.await().message)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun secondEmptyReplyCannotTriggerAnotherRequest() = withAgent(hasChanges = { false }) { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf())
        engine.completeWith(engine.sent.receive(), listOf())
        assertTrue("после запроса итога" in result.await().message.orEmpty())
        assertEquals(2, engine.prompts.size)
    }

    @Test
    fun emptyChunkDoesNotEraseTheLastVisibleReply() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.completeWith(engine.sent.receive(), listOf(
            SessionTimelineItem.AgentMessage("message", listOf(SessionContent.Text("result"))),
            SessionTimelineItem.AgentMessage("blank", listOf(SessionContent.Text("\n"))),
        ))
        assertEquals("result", run.await().text)
    }

    @Test
    fun emptyStructuredReplyRemainsAnError() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.completeWith(engine.sent.receive(), listOf())
        assertEquals("Нет ответа агента", run.await().message)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun silentTurnContinuesAfterSleepWithoutResending() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        delay(8.hours)
        assertTrue(run.isActive)
        assertEquals(0, engine.closed)
        engine.complete(turn)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(0, engine.cancellations)
        assertEquals(listOf(turn.text), engine.prompts)
    }

    @Test
    fun silentTurnCanStillBeStoppedAfterSleep() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        delay(8.hours)
        assertTrue(run.isActive)
        run.cancelAndJoin()
        assertEquals(1, engine.cancellations)
        assertEquals(1, engine.closed)
        assertEquals(listOf(turn.text), engine.prompts)
    }

    @Test
    fun transientLossKeepsTheRunningTurnAndWaitsForItsOwnCompletion() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Running)
        engine.recovering.receive()
        assertEquals(0, engine.closed)
        engine.complete(turn)
        assertEquals("done", run.await().text)
        assertEquals(1, engine.prompts.size)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.closed)
    }

    @Test
    fun transportRestartReopensByKeyAndContinuesOnlyInTheRecoveredHistory() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.state.value = AiEngineState.Failed("ACP agent disconnected")
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Failed)
        val continuation = engine.sent.receive()
        assertEquals(1, engine.reopened)
        assertEquals(listOf("mode:read-only", "model:selected"), engine.restoredSettings)
        assertEquals(turn.validatedSettings, continuation.validatedSettings)
        assertEquals(0, engine.closed)
        assertTrue(continuation.text.contains("Resume the previous task"))
        assertFalse(continuation.text.contains(turn.text))
        assertTrue(continuation.turnId != turn.turnId)
        engine.complete(continuation)
        assertEquals("done", run.await().text)
        assertEquals(1, engine.closed)
    }

    @Test
    fun retriesConfirmedRejectionButNeverReplaysAcceptedWork() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("HTTP 503"), SessionTurn.Status.Rejected)
        val retry = engine.sent.receive()
        assertEquals(turn.text, retry.text)
        assertTrue(turn.turnId != retry.turnId)
        engine.interrupt(SessionStatus.Failed("ECONNRESET"), SessionTurn.Status.Failed)
        val continuation = engine.sent.receive()
        assertTrue(continuation.text.contains("Resume the previous task"))
        engine.complete(continuation)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
    }

    @Test
    fun providerFailureBeforeFirstChunkContinuesInPlaceWithoutReplayingThePrompt() = withAgent { engine, ask ->
        val run = async { ask() }
        val original = engine.sent.receive()
        val error = "Internal error: turn failed: Не удалось подключиться к провайдеру ИИ."
        engine.interrupt(SessionStatus.Failed(error), SessionTurn.Status.SendFailed)
        val next = engine.sent.receive()
        assertTrue(next.text.contains("Resume the previous task"))
        assertFalse(next.text.contains(original.text))
        assertTrue(next.promptFiles.isEmpty())
        assertEquals(original.validatedSettings, next.validatedSettings)
        assertTrue(original.turnId != next.turnId)
        engine.complete(next)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.closed)
    }

    @Test
    fun providerRetriesShareOneBudgetAndKeepTheFinalReason() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        val reason = "Internal error: turn failed: Connection error.: connect ECONNREFUSED 127.0.0.1:49617"
        repeat(7) {
            engine.sent.receive()
            engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.SendFailed)
        }
        val message = run.await().message.orEmpty()
        assertTrue("6 попыток" in message)
        assertTrue("ECONNREFUSED" in message)
        assertEquals(1, engine.prompts.count { it == "ORIGINAL_USER_PROMPT" })
        assertEquals(7, engine.prompts.size)
    }

    @Test
    fun aProviderMessageWithoutATurnFailureCannotTriggerAnotherPrompt() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        val reason = "Не удалось подключиться к провайдеру ИИ."
        engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.SendFailed)
        assertTrue(reason in run.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun providerAuthenticationFailureDoesNotRetry() = withAgent { engine, ask ->
        val run = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        val reason = "Internal error: turn failed: Не удалось подключиться к провайдеру ИИ. HTTP 401"
        engine.interrupt(SessionStatus.Failed(reason), SessionTurn.Status.Failed)
        assertTrue("401" in run.await().message.orEmpty())
        assertTrue(engine.recovering.tryReceive().isFailure)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun cancellationDuringUnknownDeliveryClosesWithoutResending() = withAgent { engine, ask ->
        val run = async { ask() }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("request timed out"), SessionTurn.Status.SendFailed)
        repeat(2) { engine.recovering.receive() }
        run.cancelAndJoin()
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun missingHistoryCannotTriggerASecondTask() = withAgent { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.dropHistory = true
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.SendFailed)
        assertTrue("без подтверждения" in result.await().message.orEmpty())
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    @Test
    fun aLateDisconnectDoesNotDiscardAConfirmedReply() = withAgent { engine, ask ->
        val run = async { ask() }
        val turn = engine.sent.receive()
        engine.complete(turn)
        engine.interrupt(SessionStatus.Unavailable, SessionTurn.Status.Completed)
        assertEquals("done", run.await().text)
        assertEquals(0, engine.reopened)
        assertEquals(1, engine.prompts.size)
    }

    @Test
    fun permanentErrorIsReportedImmediatelyWithRedactedReason() = withAgent { engine, ask ->
        val result = async { assertFailsWith<IllegalStateException> { ask() } }
        engine.sent.receive()
        engine.interrupt(SessionStatus.Failed("401 password=confidentialtoken"), SessionTurn.Status.Rejected)
        val message = result.await().message.orEmpty()
        assertTrue("401" in message)
        assertFalse("confidentialtoken" in message)
        assertEquals(1, engine.prompts.size)
        assertEquals(1, engine.closed)
    }

    private val clock = TestClock()
    private val limits = ToolCallLimits(
        commandMillis = 10 * MillisPerMinute, toolMillis = 2 * MillisPerMinute, interruptions = 3,
    )
    private val guarded: () -> ToolCallWatchdog get() = { ToolCallWatchdog(limits) { clock.nanos } }

    @Test
    fun longCommandIsStoppedAndTheSameSessionContinues() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            engine.running(build("gradlew assembleDebug"))
            tick(39)
            assertEquals(0, engine.cancellations)

            tick()
            assertEquals(1, engine.cancellations)
            assertEquals(
                "Вызов «gradlew assembleDebug» шёл дольше 10 мин и остановлен. Агент продолжит работу в той же сессии.",
                engine.notices.single().title,
            )
            // Nothing is sent while the engine is still stopping the turn.
            assertEquals(1, engine.prompts.size)
            engine.cancelled()
            val continuation = engine.sent.receive()
            assertTrue(continuation.text.contains("exceeded the time limit"))
            assertTrue(continuation.text.contains("Check the current state first"))
            assertTrue(continuation.turnId != turn.turnId)
            assertEquals(turn.validatedSettings, continuation.validatedSettings)
            assertEquals(0, engine.closed)
            engine.complete(continuation)
            assertEquals("done", run.await().text)
            assertEquals(2, engine.prompts.size)
            assertEquals(1, engine.closed)
        }

    @Test
    fun fourthLongCallStopsTheStageInsteadOfAnotherInterruption() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { assertFailsWith<IllegalStateException> { ask() } }
            repeat(limits.interruptions) { index ->
                engine.sent.receive()
                engine.running(build("gradlew test #$index"))
                tick(40)
                assertEquals(index + 1, engine.cancellations)
                engine.cancelled()
            }
            engine.sent.receive()
            engine.running(build("gradlew test #3"))
            tick(40)

            val message = run.await().message.orEmpty()
            assertTrue(message.contains("«gradlew test #3» снова превысил предел времени (10 мин)"), message)
            assertTrue(message.contains("после 3 прерываний"), message)
            // The stage releases its session: the running turn is stopped, and nothing more is sent.
            assertEquals(4, engine.cancellations)
            assertEquals(4, engine.prompts.size)
            assertEquals(3, engine.notices.size)
        }

    @Test
    fun sleepOfTheComputerLeavesTheCallItsRemainingTime() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            engine.sent.receive()
            engine.running(build("gradlew assembleDebug"))
            tick(39)

            // The computer sleeps for two hours, and the process with it.
            clock.nanos += 2.hours.inWholeNanoseconds
            tick()
            assertEquals(0, engine.cancellations)
            tick()
            assertEquals(1, engine.cancellations)

            engine.cancelled()
            val continuation = engine.sent.receive()
            assertTrue(continuation.text.contains("exceeded the time limit"))
            engine.complete(continuation)
            assertEquals("done", run.await().text)
            assertEquals(2, engine.prompts.size)
        }

    @Test
    fun aCallBoundedByTheAgentIsLeftToItsOwnLimit() =
        withAgent(hasChanges = { true }, watchdog = guarded) { engine, ask ->
            val run = async { ask() }
            val turn = engine.sent.receive()
            engine.running(build("gradlew test", timeoutMillis = 20 * MillisPerMinute))
            tick(60)

            assertEquals(0, engine.cancellations)
            assertEquals(listOf(turn.text), engine.prompts)
            engine.complete(turn)
            assertEquals("done", run.await().text)
        }

    @Test
    fun intermediateCommandsDoNotDetermineTheFinalBuildStatus() = withAgent { engine, ask ->
        val run = async { ask() }
        val event = engine.sent.receive()
        val failure = "e: file:///shared/DetailTemplate.kt:47:22 Unresolved reference 'fillMaxWidth'."
        val commands = listOf("gradlew :shared:compileKotlinJvm", "npm run build", "./custom-compile")
        val errors = commands.map { command ->
            build(command).copy(
                status = ToolCallStatus.FAILED,
                output = listOf(ToolOutput.Command("", failure, 1)),
            )
        }
        val retry = build("./project-check").copy(
            status = ToolCallStatus.COMPLETED,
            output = listOf(ToolOutput.Command("OK", "", 0)),
        )
        val done = SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("done")))
        engine.completeWith(event, errors + listOf(retry, done))
        val answer = run.await()
        assertEquals("done", answer.text)
        assertTrue(engine.events.any { it.kind == "tool" && it.status == "failed" })
        assertNull(answer.compiled)
        assertNull(answer.diagnostic)
    }

    private fun build(command: String, timeoutMillis: Long? = null) = SessionTimelineItem.ToolCall(
        "build-$command", "bash", ToolCallStatus.IN_PROGRESS,
        kind = ToolCallKind.EXECUTE, command = command, timeoutMillis = timeoutMillis,
    )

    /** Waits for [count] polls of a silent turn, 15 seconds of the test clock apart. */
    private suspend fun TestScope.tick(count: Int = 1) {
        repeat(count) {
            clock.nanos += PollSeconds.inWholeNanoseconds
            advanceTimeBy(PollSeconds)
            runCurrent()
        }
    }

    private class TestClock {
        var nanos = 0L
    }

    private fun withAgent(
        hasChanges: (suspend () -> Boolean)? = null,
        watchdog: () -> ToolCallWatchdog = { ToolCallWatchdog() },
        block: suspend TestScope.(TestEngine, suspend () -> AgentDataSource.Reply) -> Unit,
    ) = runTest(timeout = 10.seconds) {
        val io = StandardTestDispatcher(testScheduler)
        val folder = Files.createTempDirectory("agent-reconnect").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(folder.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            val dao = ExperimentDao(connection, io, { _, _, _ -> mapOf() }, { it })
            val engine = TestEngine(scripted = true)
            val agent = AgentDataSourceImpl(
                engine, dao, {},
                { line ->
                    engine.logs += line
                    if (line.startsWith("Восстановление связи")) engine.recovering.trySend(line)
                },
                { engine.events += it }, {}, io, watchdog = watchdog,
            )
            val input = Experiment("project", engine = engine.key.id)
            dao.save(input)
            block(engine) {
                agent.ask(input, folder.toString(), "Исполнение", PromptMessage("ORIGINAL_USER_PROMPT", ""),
                    hasExecutionChanges = hasChanges)
            }
        } finally {
            connection.driver.close()
            folder.toFile().deleteRecursively()
        }
    }

    private object TestKey : AiEngineKey {

        override val id = "test"
        override val name = "Test"
        override val connection = AiEngineConnection.ACP
        override val description = "Local test"
    }

    private class TestEngine(
        private val scripted: Boolean = false,
        private val attachmentsSupported: Boolean = false,
    ) : AiEngine, AiEngineFacade {

        override val key = TestKey
        override val state = MutableStateFlow<AiEngineState>(AiEngineState.Ready)
        override val sessions = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())
        override val availableEngines = MutableStateFlow(listOf(key))
        override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(mapOf(key to state.value))
        val answers = mutableListOf<SessionEvent>()
        val prompts = mutableListOf<String>()
        val logs = mutableListOf<String>()
        val events = mutableListOf<ExecutionResult.Activity>()
        val notices get() = events.filter { it.kind == "notice" }

        override fun getEngine(key: AiEngineKey): AiEngine = this

        override fun dispatch(event: AiEngineEvent) {
            check(event == AiEngineEvent.Connect)
            state.value = AiEngineState.Ready
        }

        override suspend fun getListSessions(config: SessionListConfig): SessionPage = error("Not used")

        private lateinit var active: TestSession
        val sent = Channel<SessionEvent.SendPrompt>(Channel.UNLIMITED)
        val recovering = Channel<String>(Channel.UNLIMITED)
        val restoredSettings = mutableListOf<String>()
        var dropHistory = false
        var reopened = 0
        var cancellations = 0
        var closed = 0
        var closeTimeouts = 0
        var disposed = 0

        fun interrupt(status: SessionStatus, outcome: SessionTurn.Status) {
            val current = active.state.value
            val turn = checkNotNull(current.turn).copy(
                status = outcome, accepted = outcome == SessionTurn.Status.Failed,
            )
            active.state.value = current.copy(status = status, turn = turn)
        }

        /** The agent reports these timeline items in the running turn. */
        fun running(vararg items: SessionTimelineItem) {
            val current = active.state.value
            active.state.value = current.copy(
                status = SessionStatus.Running,
                messages = current.messages.copy(items = current.messages.items + items),
            )
        }

        /** The agent asks an unattended questionnaire mid-turn. */
        fun questionnaire(question: SessionQuestionnaire) {
            active.state.value = active.state.value.copy(questionnaires = listOf(question))
        }

        /** Cancelling ends the turn and its running calls, as the ACP layer does. */
        fun cancelled() {
            val current = active.state.value
            active.state.value = current.copy(
                status = SessionStatus.Idle,
                turn = checkNotNull(current.turn).copy(status = SessionTurn.Status.Stopped),
                messages = current.messages.copy(items = current.messages.items.map { item ->
                    if (item !is SessionTimelineItem.ToolCall) item else when (item.status) {
                        ToolCallStatus.IN_PROGRESS, ToolCallStatus.PENDING ->
                            item.copy(status = ToolCallStatus.CANCELLED)
                        else -> item
                    }
                }),
            )
        }

        fun complete(event: SessionEvent.SendPrompt) {
            completeWith(event, listOf(SessionTimelineItem.AgentMessage("reply", listOf(SessionContent.Text("done")))))
        }

        fun completeWith(event: SessionEvent.SendPrompt, messages: List<SessionTimelineItem>) {
            val current = active.state.value
            active.state.value = current.copy(
                status = SessionStatus.Idle,
                turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Completed, accepted = true),
                messages = current.messages.copy(items = current.messages.items + messages),
            )
        }

        override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session {
            if (existing == null) {
                check(!scripted || prompts.isEmpty())
                val id = if (config.preview) "preview-$closed" else prompts.size.toString()
                val created = SessionKey(key, id, workingDirectory = config.workingDirectory)
                active = TestSession(created)
            } else {
                check(existing == active.key && existing.workingDirectory == config.workingDirectory)
                check(state.value == AiEngineState.Ready)
                reopened++
                val replay = active.state.value.messages.copy(sync = HistorySyncStatus.AVAILABLE)
                active = TestSession(existing)
                if (!dropHistory) active.state.value = SessionState(SessionStatus.Idle, replay, settings(reset = true))
            }
            return active
        }

        override suspend fun closeSession(key: SessionKey) {
            check(key == active.key)
            closed++
            if (closed <= closeTimeouts) {
                active.state.value = active.state.value.copy(status = SessionStatus.Closed)
                sessions.value = mapOf(key to SessionStatus.Closed)
                error("ACP request timed out")
            }
        }

        override suspend fun dispose() {
            disposed++
        }

        private fun settings(reset: Boolean): SessionSettings {
            fun selector(id: String, selected: String, fallback: String) = SessionSettings.Selector(
                id, if (reset) fallback else selected,
                listOf(selected, fallback).map { SessionSettings.Choice(it, it) },
            )
            return SessionSettings(
                model = selector("model", "selected", "other"),
                securityMode = selector("mode", "read-only", "workspace-write"),
            )
        }

        private inner class TestSession(override val key: SessionKey) : Session {

            override val supportsEmbeddedResources = attachmentsSupported
            override val supportsImagePrompts = attachmentsSupported
            private val window = MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY)
            override val state = MutableStateFlow(SessionState(SessionStatus.Idle, window, settings(reset = false)))
            private val grant = PermissionOption("yes", "Grant", "allow_once")
            private val reject = PermissionOption("no", "Reject", "reject_once")
            private val persist = PermissionOption("never", "Never", "reject_always")
            private val choice = PendingPermission("one", "tool", "Question", listOf(grant, persist, reject))
            private val command = PendingPermission(
                "two", "command", "Run check", listOf(
                    PermissionOption("proceed_once_and_switch_to_default", "Switch and allow", "allow_once"),
                    PermissionOption("proceed_always_project", "Always", "allow_always"),
                    PermissionOption("proceed_once", "Allow", "allow_once"),
                    reject,
                ),
            )

            override suspend fun selectSetting(id: String, value: String): SessionSettings {
                restoredSettings += "$id:$value"
                val current = state.value.settings
                val selected = when (id) {
                    "mode" -> current.copy(securityMode = current.securityMode?.copy(current = value))
                    "model" -> current.copy(model = current.model?.copy(current = value))
                    else -> error("Unknown setting")
                }
                state.value = state.value.copy(settings = selected)
                return selected
            }

            override fun dispatch(event: SessionEvent) {
                when (event) {
                    is SessionEvent.SendPrompt -> {
                        prompts.add(event.text)
                        val turn = SessionTurn(checkNotNull(event.turnId), SessionTurn.Status.Running)
                        if (scripted) {
                            val user = SessionTimelineItem.UserMessage(turn.id, listOf(SessionContent.Text(event.text)))
                            val history = state.value.messages
                            state.value = state.value.copy(
                                status = SessionStatus.Running, turn = turn,
                                messages = history.copy(items = history.items + user),
                            )
                            sent.trySend(event)
                            return
                        }
                        val permissions = if (prompts.size == 1) {
                            listOf(choice, choice, command)
                        } else listOf(choice)
                        state.value = state.value.copy(
                            status = SessionStatus.AwaitingPermission(permissions), turn = turn,
                        )
                    }
                    SessionEvent.Cancel -> cancellations++
                    is SessionEvent.AnswerPermission -> respond(event, event.requestId)
                    is SessionEvent.CancelPermission -> respond(event, event.requestId)
                    is SessionEvent.AnswerQuestionnaire -> respond(event, event.requestId)
                    else -> error("Unexpected event")
                }
            }

            private fun respond(event: SessionEvent, id: String) {
                answers.add(event)
                val current = state.value
                state.value = when {
                    // Keep the old permission in the snapshot and report unrelated activity.
                    prompts.size == 1 && id == "one" -> current.copy(turn = current.turn?.copy(accepted = true))
                    prompts.size == 1 && id == "two" -> current.copy(
                        status = SessionStatus.AwaitingPermission(listOf(choice)),
                        questionnaires = listOf(SessionQuestionnaire("question", "Choose a label", listOf())),
                    )
                    else -> {
                        val reply = SessionTimelineItem.AgentMessage("done", listOf(SessionContent.Text("done")))
                        current.copy(
                            status = SessionStatus.Idle,
                            messages = window.copy(items = listOf(reply)),
                            turn = current.turn?.copy(status = SessionTurn.Status.Completed),
                            questionnaires = listOf(),
                        )
                    }
                }
            }
        }
    }
}
