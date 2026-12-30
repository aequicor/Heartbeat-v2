package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionContent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.replyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.DraftPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ExperimentInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.HypothesisInteractor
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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

internal class AgentAttachmentTest {

    private val testThreads = SkillTestDispatchers()

    @Test
    fun executorCanReadOnlyTaskFilesAndKeepsTheOriginalPrompt() = checkTaskFiles()

    @Test
    fun cancelledExecutorRemovesTemporaryTaskFiles() = checkTaskFiles(cancel = true)

    @Test
    fun textOnlyExecutorGetsOriginalBinaryAndTextFilesByPath() = checkTaskFiles(embedded = false)

    @Test
    fun executorDoesNotStageResourcesInTheSourceProject() = checkTaskFiles(inView = false)

    @Test
    fun transferWorkerKeepsOriginalTextAndImageGuidance() = checkTaskFiles(inView = false, phase = "Перенос")

    private fun checkTaskFiles(
        inView: Boolean = true,
        cancel: Boolean = false,
        embedded: Boolean = true,
        phase: String = "Исполнение",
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
                engine, dao, replyCorrection(), {}, {}, {}, {}, io,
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
                        input.forRole(false), view.toString(), phase, input.render(PromptStage.Execution),
                        snapshot = snapshot.id, execution = "execution",
                    )
                }
                val turn = engine.sent.receive()
                assertEquals(input.prompt, turn.text)
                assertTaskFiles(turn, embedded, inView, input, view, png)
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

    private fun assertTaskFiles(
        turn: SessionEvent.SendPrompt,
        embedded: Boolean,
        inView: Boolean,
        input: Experiment,
        view: Path,
        png: ByteArray,
    ) {
        val (picture, note, audio) = input.promptDetails.files
        val deferred = input.promptDetails.files.last()
        val hidden = input.expectedDetails.files.single()
        val folder = view.parent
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
        val guidance = assertIs<SessionEvent.PromptFile.Text>(turn.promptFiles.last()).content
        assertTrue("text-only" in guidance)
        assertFalse("Read the exact bytes" in guidance)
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
                engine, dao, replyCorrection(), {}, {}, { engine.events += it }, {}, io,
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
                val staged = Files.list(view).use { files ->
                    files.filter { Files.isRegularFile(it) }.toList().single()
                }
                assertTrue(staged.fileName.toString() in turn.text)
                assertTrue(attachment.name in turn.text)
                assertContentEquals(png, Files.readAllBytes(staged))
                val image = assertIs<SessionEvent.PromptFile.Resource>(turn.promptFiles.single())
                val binary = assertIs<SessionEvent.PromptFile.Resource.Content.Binary>(image.content)
                assertContentEquals(png, Base64.decode(binary.base64))
                assertEquals(turn.text, engine.events.single { it.kind == "prompt" }.detail)
                assertTrue("text-only" in turn.text)
                assertFalse("Read these exact files with tools" in turn.text)
                val report = """{"rows":[{"id":1,"level":3,"evidence":"verified"}],"regressions":[]}"""
                val message = SessionTimelineItem.AgentMessage("r", listOf(SessionContent.Text(report)))
                engine.completeWith(turn, listOf(message))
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
                engine, dao, replyCorrection(), {}, {}, {}, {}, io,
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
                assertExpectedFiles(turn, expected, folder, png)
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

    private fun assertExpectedFiles(
        turn: SessionEvent.SendPrompt,
        expected: List<PromptAttachment>,
        folder: Path,
        png: ByteArray,
    ) {
        assertTrue("text-only" in turn.text)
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
            val agent = AgentDataSourceImpl(engine, dao, replyCorrection(), {}, {}, {}, {}, testThreads.io)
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
            val agent = AgentDataSourceImpl(facade, dao, replyCorrection(), {}, {}, {}, {}, io)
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
                val agent = AgentDataSourceImpl(
                    facade, dao, replyCorrection(), {}, {}, {}, {}, io, workspace::isDraftCopy,
                )
                val input = Experiment("project", engine = shared.key.id)
                dao.save(input)
                val scratch = withTimeout(10_000L) {
                    workspace.isolated(project.toString(), copyProject = true, forDraft = true) { directory ->
                        agent.discover(input, directory)
                        val runtime = created.single()
                        assertEquals(0, runtime.engine.disposed)
                        assertEquals(1, runtime.engine.closed)
                        coroutineScope {
                            val answer = async { agent.ask(input, directory, DraftPhase, PromptMessage("Check", "")) }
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
}
