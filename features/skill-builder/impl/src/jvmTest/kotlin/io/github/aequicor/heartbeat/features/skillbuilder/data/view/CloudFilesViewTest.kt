package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

/** Invoke the JNA callback pointers exactly as a 64-bit Cloud Files client would. */
class CloudFilesViewTest {

    private val io = SkillTestDispatchers().io

    @Test
    fun localGitRootResolvesBeforeFirstListingAndOnlyPublishesOneLevel() = withFolders { root, owner ->
        val git = Files.createDirectory(root.resolve(".git"))
        Files.writeString(git.resolve("HEAD"), "ref: refs/heads/main")
        Files.createDirectory(git.resolve("objects"))
        Files.writeString(git.resolve("objects/pack"), "deferred")
        Files.writeString(root.resolve("readme"), "project")
        val api = Client()
        CloudFilesView.connect(api, root, owner).use { view ->
            val local = view.directory.resolve(".git")
            assertEquals(local, local.toRealPath())
            assertFalse(Files.isSameFile(git, local))
            assertEquals(setOf("HEAD", "objects"), api.items.keys)
            api.list()
            assertEquals(setOf("HEAD", "objects", "readme"), api.items.keys)
            api.read(api.items.getValue("HEAD"), 0, 4096)
            assertEquals("ref: refs/heads/main", api.data.toString("UTF-8"))
            api.list(api.items.getValue("objects"))
            assertTrue("pack" in api.items)
        }
    }

    @Test
    fun nextTrialAndJournalReleaseDoNotWaitForUnregister() = withFolders { source, base ->
        val queue = ArrayDeque<Runnable>()
        val clients = mutableListOf<Client>()
        val workspace = WorkspaceDataSourceImpl(
            io, ProjectSettingsDataSourceImpl(io), base, cleanupExecutor = { queue.add(it) },
        ) { root, owner, excluded ->
            CloudFilesView.connect(Client().also { clients.add(it) }, root, owner, excluded)
        }
        val original = Files.writeString(source.resolve("original"), "untouched")
        runBlocking {
            val path = source.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            val trial = workspace.variant(folder, mapOf())
            val first = Path.of(trial.directory)
            assertTrue(trial.capture().changedFiles.isEmpty())
            workspace.recover(folder, path, key, false)
            assertEquals(listOf("register", "connect", "placeholders", "disconnect"), clients.first().events)
            assertTrue(Files.exists(first))
            val next = Path.of(workspace.variant(folder, mapOf()).directory)
            assertTrue(next != first)
            val marker = Files.writeString(next.resolve("next"), "new")
            queue.removeFirst().run()
            assertEquals("unregister", clients.first().events.last())
            assertFalse(Files.exists(first))
            assertEquals("new", Files.readString(marker))
            workspace.recover(folder, path, key, false)
            workspace.clean(folder)
            assertEquals("disconnect", clients.last().events.last())
            queue.removeFirst().run()
            assertEquals("unregister", clients.last().events.last())
            assertFalse(Files.exists(Path.of(folder)))
            assertEquals("untouched", Files.readString(original))
        }
    }

    @Test
    fun replacedRootIsNotUnregisteredOrDeletedEvenWhenCleanupFinishesBeforeRelease() = withFolders { source, base ->
        val queue = ArrayDeque<Runnable>()
        val api = Client()
        val workspace = WorkspaceDataSourceImpl(
            io, ProjectSettingsDataSourceImpl(io), base, cleanupExecutor = { queue.add(it) },
        ) { root, owner, excluded -> CloudFilesView.connect(api, root, owner, excluded) }
        runBlocking {
            val path = source.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            val dir = Path.of(workspace.variant(folder, mapOf()).directory)
            workspace.recover(folder, path, key, false)
            Files.move(dir, base.resolve("original"))
            val marker = Files.writeString(Files.createDirectory(dir).resolve("foreign"), "keep")
            queue.removeFirst().run()
            workspace.clean(folder)
            assertFalse("unregister" in api.events)
            assertEquals("keep", Files.readString(marker))
        }
    }

    @Test
    fun directoriesArePopulatedOnDemandAndLargeFilesStreamInChunks() = withFolders { root, owner ->
        val files = Files.createDirectory(root.resolve("папка"))
        val bytes = ByteArray(1024 * 1024 + 93) { (it % 253).toByte() }
        val target = Files.write(files.resolve("source.dat"), bytes)
        val api = Client()
        val view = CloudFilesView.connect(api, root, owner)
        try {
            assertEquals(listOf("register", "connect"), api.events)
            assertTrue(api.items.isEmpty())
            api.list()
            assertEquals(setOf("папка"), api.items.keys)
            assertTrue(api.data.size() == 0)
            api.list(api.items.getValue("папка"))
            val id = api.items.getValue("source.dat")
            assertFalse(api.items.containsKey("later.kt"))
            api.read(id, 0, bytes.size.toLong())
            assertContentEquals(bytes, api.data.toByteArray())
            assertEquals(listOf(0L, 1048576L), api.offsets)
            assertContentEquals(bytes, Files.readAllBytes(target))
            api.read(id, 4096, 4096)
            assertContentEquals(bytes.copyOfRange(4096, 8192), api.data.toByteArray())
        } finally {
            view.close()
            view.close()
        }
        assertEquals(listOf("register", "connect", "disconnect", "unregister"), api.events)
    }

    @Test
    fun multipleBatchesAndEmptyDirectoriesCompleteTheListing() = withFolders { root, owner ->
        repeat(257) { Files.createFile(root.resolve("child-$it")) }
        Files.createDirectory(root.resolve("empty"))
        val api = Client()
        CloudFilesView.connect(api, root, owner).use {
            api.list()
            assertEquals(258, api.items.size)
            assertEquals(listOf(256 to false, 2 to true), api.batches)
            api.list(api.items.getValue("empty"))
            assertEquals(0 to true, api.batches.last())
            api.read(-1L, 0, 4096)
            assertTrue(api.status < 0)
            assertEquals(0, api.data.size())
            // An invalid identity still fails capture, unlike an unsupported directory entry.
            assertFailsWith<IllegalStateException> { it.changes() }
        }
    }

    @Test
    fun declinedReadDoesNotPoisonTheChangeReport() = withFolders { root, owner ->
        val original = "a".repeat(5000)
        Files.writeString(root.resolve("data.bin"), original)
        val lines = mutableListOf<String>()
        val api = Client()
        val provider = CloudFilesProvider(api, root, owner, log = { lines += it })
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.list()
        api.nextResult = 0x8007017C.toInt()
        api.read(api.items.getValue("data.bin"), 0, 5000)
        assertEquals(0, api.data.size())
        assertTrue(api.status < 0)
        assertEquals(1, lines.size)
        assertTrue("0x8007017C" in lines.single(), "lines=$lines")
        assertTrue(provider.changes { api.items.mapValues { 9 } }.isEmpty())
    }

    @Test
    fun cancelledListingKeepsPublishedChangesAndAllowsACompleteRetry() = withFolders { root, owner ->
        repeat(520) { Files.createFile(root.resolve("child-$it")) }
        val api = Client()
        val provider = CloudFilesProvider(api, root, owner)
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.cancelBatch = 2
        api.processedBeforeCancel = 3
        api.list()
        assertEquals(0, api.status)
        assertEquals(2, api.batches.size)
        assertEquals(259, api.items.size)
        val published = api.items.keys.toList()
        val edited = published.first()
        val deleted = published.last()
        val changes = provider.changes {
            api.items.mapValues { 9 } - deleted + mapOf(edited to 1, "new" to 0)
        }
        assertEquals(setOf(Path.of(edited), Path.of(deleted), Path.of("new")), changes)
        val retry = provider.changes {
            api.list()
            api.items.mapValues { 9 }
        }
        assertEquals(520, api.items.size)
        assertTrue(retry.isEmpty())
    }

    @Test
    fun cancelledFirstListingCanBeRequestedAgain() = withFolders { root, owner ->
        Files.createFile(root.resolve("original"))
        val api = Client()
        val provider = CloudFilesProvider(api, root, owner)
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.cancelBatch = 1
        api.list()
        assertEquals(0, api.status)
        assertTrue(provider.changes { mapOf() }.isEmpty())
        api.list()
        assertEquals(setOf("original"), api.items.keys)
        assertEquals(setOf(Path.of("original")), provider.changes { mapOf() })
    }

    @Test
    fun cancelledReadAndRedundantListingDoNotHideALaterAccessError() = withFolders { root, owner ->
        val content = ByteArray(1024 * 1024 + 1)
        Files.write(root.resolve("file"), content)
        val api = Client()
        val provider = CloudFilesProvider(api, root, owner)
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.list()
        val id = api.items.getValue("file")
        api.cancelBatch = 2
        api.list()
        api.nextResult = 0x8007018E.toInt()
        api.read(id, 0, content.size.toLong())
        assertEquals(0, api.status)
        assertEquals(0, api.data.size())
        api.read(id, 0, content.size.toLong())
        assertContentEquals(content, api.data.toByteArray())
        assertTrue(provider.changes { mapOf("file" to 9) }.isEmpty())
        api.nextResult = 0x80070005.toInt()
        api.list()
        assertTrue(api.status < 0)
        val failure = assertFailsWith<IllegalStateException> { provider.changes() }
        assertTrue("0x80070005" in failure.cause?.message.orEmpty())
    }

    @Test
    fun linksAreNotPublishedOrReportedAsDeletions() = withFolders { root, owner ->
        val outside = Files.createDirectory(owner.resolve("outside"))
        Files.writeString(outside.resolve("private.txt"), "unrelated")
        val onlyLinks = Files.createDirectory(root.resolve("links"))
        val content = Files.writeString(root.resolve("source.kt"), "source")
        val link = root.resolve("linked")
        val nested = onlyLinks.resolve("nested")
        try {
            linkDirectory(link, outside)
            linkDirectory(nested, outside)
            if (root.fileSystem.separator == "/") {
                Files.createSymbolicLink(root.resolve("broken"), root.resolve("missing"))
                Files.createSymbolicLink(root.resolve("alias.kt"), content)
            }
            val api = Client()
            val provider = CloudFilesProvider(api, root, owner)
            api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
            api.list()
            assertEquals(0, api.status)
            assertEquals(setOf("source.kt", "links"), api.items.keys)
            api.list(api.items.getValue("links"))
            assertEquals(0, api.status)
            assertEquals(listOf(2 to true, 0 to true), api.batches)
            assertEquals(listOf(2L, 0L), api.totals)
            api.read(api.items.getValue("source.kt"), 0, Files.size(content))
            assertContentEquals(Files.readAllBytes(content), api.data.toByteArray())

            Files.createDirectory(owner.resolve("links"))
            val changes = provider.changes { dir ->
                if (dir == owner) mapOf("source.kt" to 1, "links" to 9) else mapOf()
            }
            assertEquals(setOf(Path.of("source.kt")), changes)
        } finally {
            Files.deleteIfExists(link)
            Files.deleteIfExists(nested)
        }
    }

    private fun linkDirectory(link: Path, target: Path) {
        if (link.fileSystem.separator == "/") {
            Files.createSymbolicLink(link, target)
        } else {
            // A local junction works on NTFS without granting symlink privileges to the test runner.
            val process = ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            assertEquals(0, process.waitFor(), output)
        }
    }

    @Test
    fun noAlternateWorkspaceWhenRegistrationOrConnectionFails() = withFolders { root, owner ->
        Files.writeString(Files.createDirectory(root.resolve(".git")).resolve("HEAD"), "head")
        for (stage in listOf("register", "connect", "git")) {
            val api = Client(stage)
            val error = assertFailsWith<IllegalStateException> { CloudFilesView.connect(api, root, owner) }
            assertTrue("CfAPI" in error.message.orEmpty())
            assertEquals(
                when (stage) {
                    "register" -> listOf("register")
                    "connect" -> listOf("register", "connect", "unregister")
                    else -> listOf("register", "connect", "git", "disconnect", "unregister")
                },
                api.events,
            )
            assertTrue(Files.list(owner).use { it.findAny().isEmpty })
        }
    }

    @Test
    fun nativeSearchSupportsLongWindowsPathsAndKeepsExistingPrefixes() {
        val path = "C:\\cf-view\\" + "module\\".repeat(45) + "исходники"
        val extended = "\\\\?\\$path"
        assertEquals(extended, CloudFilesIndex.nativePath(path))
        assertEquals(extended, CloudFilesIndex.nativePath(extended))
        assertEquals("\\\\?\\UNC\\host\\share\\src", CloudFilesIndex.nativePath("\\\\host\\share\\src"))
    }

    @Test
    fun excludedDirectoriesAreNotOpenedAndIncludedErrorsIdentifyTheFolder() = withFolders { root, _ ->
        val index = CloudFilesIndex(root)
        val cache = Path.of(".git/objects")
        val sources = Path.of("app/src")
        for (dir in listOf(cache, sources)) {
            Files.createDirectories(root.resolve(dir))
            index.populated(dir, setOf("file"))
        }
        val changed = index.changes({ it != cache }) { folder ->
            assertEquals(root.resolve(sources), folder)
            mapOf("file" to 9)
        }
        assertTrue(changed.isEmpty())
        val failure = assertFailsWith<IllegalStateException> {
            index.changes({ it != cache }) { throw CloudFilesIndex.listingError(root.relativize(it), 5) }
        }
        assertTrue("Win32 5" in failure.message.orEmpty())
        assertTrue(sources.toString() in failure.message.orEmpty())
    }

    @Test
    fun onlyPopulatedDirectoriesAreCheckedForChanges() = withFolders { root, _ ->
        val index = CloudFilesIndex(root)
        Files.createDirectory(root.resolve("untouched"))
        index.populated(Path.of(""), setOf("untouched", "edited.kt", "deleted.kt", "same.kt"))
        val changed = index.changes {
            assertEquals(root, it)
            mapOf("untouched" to 9, "edited.kt" to 1, "same.kt" to 9, "new.kt" to 0)
        }
        assertEquals(setOf(Path.of("edited.kt"), Path.of("deleted.kt"), Path.of("new.kt")), changed)
    }

    private inline fun withFolders(block: (Path, Path) -> Unit) {
        val temp = Files.createTempDirectory("heartbeat-cfapi").toRealPath()
        try {
            block(Files.createDirectory(temp.resolve("project")), Files.createDirectory(temp.resolve("journal")))
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    private class Client(val fail: String = "") : CloudFilesApi {

        // State queries work on any file through the real cldflt, the fake only stubs transfers.
        // A placeholder it materialized is an ordinary file, so the fake answers that state itself.
        private val real = CloudFilesApi.load()
        private var root: Path? = null

        override fun CfGetPlaceholderStateFromFindData(data: Pointer): Int {
            val state = real.CfGetPlaceholderStateFromFindData(data)
            return if (state == 0 && data.getWideString(FindDataNameOffset) in items) InSyncPlaceholder else state
        }

        val events = mutableListOf<String>()
        val items = mutableMapOf<String, Long>()
        val sizes = mutableMapOf<Long, Long>()
        var currentListed = Long.MAX_VALUE
        val data = ByteArrayOutputStream()
        val offsets = mutableListOf<Long>()
        val batches = mutableListOf<Pair<Int, Boolean>>()
        val totals = mutableListOf<Long>()
        var status = 0
        var cancelBatch = -1
        var processedBeforeCancel = 0
        var nextResult = 0
        private lateinit var callbacks: Pointer

        private fun event(stage: String): Int {
            events += stage
            return if (stage == fail) -2147024891 else 0
        }

        override fun CfRegisterSyncRoot(path: WString, registration: Pointer, policies: Pointer, flags: Int): Int {
            assertEquals(72, registration.getInt(0))
            assertEquals(24, policies.getInt(0))
            assertEquals(2, policies.getInt(4))
            assertEquals(2, policies.getInt(8))
            return event("register")
        }

        override fun CfConnectSyncRoot(
            path: WString,
            callbacks: Pointer,
            context: Pointer?,
            flags: Int,
            key: LongByReference,
        ): Int {
            this.callbacks = callbacks
            root = Path.of(path.toString())
            key.value = 91L
            return event("connect")
        }

        fun list(id: Long? = null) = invoke(24, id, 0, 0)

        fun read(id: Long, at: Long, length: Long) {
            data.reset()
            invoke(8, id, at, length)
        }

        private fun invoke(callback: Long, id: Long?, at: Long, length: Long) {
            Memory(152).use { info ->
                info.clear()
                info.setInt(0, 152)
                info.setLong(8, 91L)
                info.setLong(48, 42L)
                info.setLong(72, if (id == null) 42L else 43L)
                info.setLong(112, 100L)
                info.setLong(144, 11L)
                Memory(40).use { params ->
                    if (id != null) {
                        params.setLong(32, id)
                        info.setPointer(88, params.share(32))
                        info.setInt(96, 8)
                        currentListed = sizes[id] ?: Long.MAX_VALUE
                    }
                    params.setLong(16, at)
                    params.setLong(24, length)
                    Function.getFunction(callbacks.getPointer(callback)).invokeVoid(arrayOf(info, params))
                }
            }
        }

        override fun CfExecute(info: Pointer, parameters: Pointer): Int {
            assertEquals(48, info.getInt(0))
            assertEquals(91L, info.getLong(8))
            assertEquals(100L, info.getLong(16))
            assertEquals(11L, info.getLong(40))
            assertEquals(40, parameters.getInt(0))
            status = parameters.getInt(12)
            val operation = info.getInt(4)
            val overrun = operation == 0 && parameters.getLong(24) + parameters.getLong(32) > currentListed
            var result = 0
            when {
                status < 0 -> Unit
                nextResult != 0 -> result = nextResult.also { nextResult = 0 }
                overrun -> result = 0x8007017C.toInt()
                operation == 0 -> {
                    offsets.add(parameters.getLong(24))
                    data.write(parameters.getPointer(16).getByteArray(0, parameters.getLong(32).toInt()))
                }
                operation == 4 -> {
                    val count = parameters.getInt(32)
                    totals += parameters.getLong(16)
                    batches += count to (parameters.getInt(8) and 2 != 0)
                    val cancelled = batches.size == cancelBatch
                    val processed = if (cancelled) processedBeforeCancel else count
                    repeat(processed) {
                        val entry = parameters.getPointer(24).share(it * 88L)
                        val name = entry.getPointer(0)
                        var size = 0
                        while (name.getShort(size.toLong()).toInt() != 0) size += 2
                        val text = name.getByteArray(0, size).toString(Charsets.UTF_16LE)
                        items[text] = entry.getPointer(56).getLong(0)
                        sizes[items.getValue(text)] = entry.getLong(48)
                    }
                    parameters.setInt(36, processed)
                    if (cancelled) result = 0x8007018E.toInt()
                }
                else -> error("Unexpected operation")
            }
            return result
        }

        override fun CfDisconnectSyncRoot(key: Long): Int {
            assertEquals(91L, key)
            return event("disconnect")
        }

        override fun CfUnregisterSyncRoot(path: WString) = event("unregister")

        override fun CfCreatePlaceholders(
            directory: WString,
            entries: Pointer,
            count: Int,
            flags: Int,
            processed: IntByReference,
        ): Int {
            val created = Path.of(directory.toString())
            assertTrue(created == root || created == root?.resolve(".git"), "directory=$directory")
            assertEquals(1, flags)
            val result = event(if (created == root) "placeholders" else "git")
            if (result != 0) return result // a failed call leaves no placeholder behind
            repeat(count) {
                val entry = entries.share(it * 88L)
                val name = entry.getPointer(0)
                var size = 0
                while (name.getShort(size.toLong()).toInt() != 0) size += 2
                val text = name.getByteArray(0, size).toString(Charsets.UTF_16LE)
                val id = entry.getPointer(56).getLong(0)
                items[text] = id
                sizes[id] = entry.getLong(48)
                // Like the platform, a placeholder exists on disk before the index lists its folder.
                val target = created.resolve(text)
                if (entry.getInt(40) and FileAttributeDirectory != 0) Files.createDirectory(target) else {
                    Files.createFile(target)
                }
            }
            processed.value = count
            return result
        }

        override fun CfGetSyncRootInfoByPath(
            path: WString, type: Int, info: Pointer, size: Int, returned: Pointer?,
        ): Int = error("Unexpected recovery")
    }

    @Test
    fun grownSourceServesTheListedPrefixWithoutPoisoning() = withFolders { root, owner ->
        val original = "a".repeat(5000)
        Files.writeString(root.resolve("data.bin"), original)
        val lines = mutableListOf<String>()
        val api = Client()
        val provider = CloudFilesProvider(api, root, owner, log = { lines += it })
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.list()
        val id = api.items.getValue("data.bin")
        Files.writeString(root.resolve("data.bin"), original + "b".repeat(100)) // grew after the listing
        api.read(id, 0, 5000)
        assertEquals(original, api.data.toString("UTF-8")) // the listed prefix is served
        assertEquals(0, api.status)
        assertTrue(lines.isEmpty()) // nothing declined: the serve stays within the listed size
        assertTrue(provider.changes { api.items.mapValues { 9 } }.isEmpty()) // the capture completes
    }

    @Test
    fun shrunkOrDeletedSourceDeclinesTheTailWithoutPoisoning() = withFolders { root, owner ->
        val original = "a".repeat(5000)
        Files.writeString(root.resolve("data.bin"), original)
        val lines = mutableListOf<String>()
        val api = Client()
        val provider = CloudFilesProvider(api, source = root, root = owner, log = { lines += it })
        api.CfConnectSyncRoot(WString(owner.toString()), provider.table, null, 0, LongByReference())
        api.list() // FETCH_PLACEHOLDERS: transfer-created placeholders hydrate via FETCH_DATA
        val id = api.items.getValue("data.bin")
        Files.writeString(root.resolve("data.bin"), original.take(4096)) // shrank below the listing
        api.read(id, 0, 5000)
        assertEquals(original.take(4096), api.data.toString("UTF-8")) // the available prefix is served
        assertEquals(1, lines.count { "недоступен" in it })
        assertTrue(provider.changes { api.items.mapValues { 9 } }.isEmpty()) // no poison
        Files.delete(root.resolve("data.bin")) // removed after the listing
        // cldflt drops the failed placeholder; the retry read is declined in full (its identity
        // is unknown to a fresh FETCH_DATA) and the view stays un-poisoned for the change report.
        api.read(id, 0, 5000)
        assertEquals(0, api.data.size())
        assertEquals(2, lines.size)
        assertTrue(lines.all { "data.bin" in it }, "lines=$lines")
        assertTrue(provider.changes { api.items.mapValues { 9 } }.isEmpty()) // still no poison
    }

    // The real cldflt: once another process has edited a listed placeholder, every reader sees the edit.
    @Test
    fun editedPlaceholderIsReadAsWrittenAndTheSourceStaysIntact() = withFolders { root, owner ->
        val original = "old ".repeat(2000)
        val source = Files.writeString(root.resolve("Module.kt"), original)
        val edited = original + "\n// changed by the agent\n"
        val replacement = Files.writeString(owner.resolveSibling(owner.fileName.toString() + "-edit.kt"), edited)
        fun command(vararg words: String): String {
            val process = ProcessBuilder("cmd.exe", "/d", "/c", *words).redirectErrorStream(true).start()
            return process.inputStream.bufferedReader().use { it.readText() }.replace("\r\n", "\n").trim()
        }
        CloudFilesView.connect(CloudFilesApi.load(), root, owner).use { view ->
            val file = view.directory.resolve("Module.kt")
            // Only another process triggers FETCH_PLACEHOLDERS; the provider process sees an empty folder.
            assertEquals("Module.kt", command("dir", "/b", view.directory.toString()))
            assertEquals(original.trim(), command("type", file.toString()))
            command("copy", "/y", replacement.toString(), file.toString())
            assertEquals(edited, Files.readString(file))
            assertEquals(edited.trim(), command("type", file.toString()))
            assertEquals(setOf(Path.of("Module.kt")), view.changes())
            assertEquals(original, Files.readString(source))
        }
    }

    @Test
    fun projectExclusionsAreNeverPublishedToTheTrial() = withFolders { root, owner ->
        Files.createDirectories(root.resolve(".gradle/configuration-cache"))
        Files.createDirectories(root.resolve("app/build"))
        Files.writeString(root.resolve(".gradle/configuration-cache/entry.bin"), "stored for another folder")
        Files.writeString(root.resolve("app/build/old.txt"), "old output")
        Files.writeString(root.resolve("app/source.kt"), "source")
        val api = Client()
        CloudFilesView.connect(api, root, owner, excluded = setOf(".gradle", "*/build")).use {
            api.list()
            assertEquals(setOf("app"), api.items.keys)
            api.list(api.items.getValue("app"))
            assertEquals(setOf("app", "source.kt"), api.items.keys)
        }
    }

    // The real cldflt: excluded project state never reaches the trial, so a tool starts from a clean folder.
    @Test
    fun excludedProjectStateIsAbsentFromTheView() = withFolders { root, owner ->
        Files.createDirectories(root.resolve(".gradle"))
        Files.createDirectories(root.resolve("Module/build"))
        Files.writeString(root.resolve(".gradle/state.bin"), "stored for another folder")
        Files.writeString(root.resolve("Module/build/old.txt"), "old output")
        Files.writeString(root.resolve("Module/source.kt"), "source")
        fun listed(dir: Path): String {
            val process = ProcessBuilder("cmd.exe", "/d", "/c", "dir", "/b", dir.toString())
                .redirectErrorStream(true).start()
            return process.inputStream.bufferedReader().use { it.readText() }.trim()
        }
        CloudFilesView.connect(
            CloudFilesApi.load(), root, owner, excluded = setOf(".gradle", "*/build"),
        ).use { view ->
            assertEquals("Module", listed(view.directory))
            assertFalse(Files.exists(view.directory.resolve(".gradle")))
            assertEquals("source.kt", listed(view.directory.resolve("Module")))
            assertFalse(Files.exists(view.directory.resolve("Module/build")))
            assertEquals("stored for another folder", Files.readString(root.resolve(".gradle/state.bin")))
        }
    }

    // The real cldflt: writes from the provider process never trigger FETCH_PLACEHOLDERS. A trial without
    // settings still starts with a published root, so a file created beside the settings is captured.
    @Test
    fun rootIsPublishedForATrialWithoutSettings() = withFolders { root, owner ->
        Files.writeString(root.resolve("Module.kt"), "source")
        Files.createDirectory(root.resolve("Module"))
        CloudFilesView.open(root, owner).use { view ->
            view.prepareSettings(setOf())
            val names = Files.list(view.directory).use { entries -> entries.map { it.fileName.toString() }.toList() }
            assertEquals(listOf("Module", "Module.kt"), names.sorted())
            Files.writeString(view.directory.resolve("Created.kt"), "created beside the settings")
            assertEquals(setOf(Path.of("Created.kt")), view.changes())
        }
    }
}

// WIN32_FIND_DATAW.cFileName and the placeholder state the fake client answers for its own entries.
private const val FindDataNameOffset = 44L
private const val InSyncPlaceholder = 9
private const val FileAttributeDirectory = 0x10
