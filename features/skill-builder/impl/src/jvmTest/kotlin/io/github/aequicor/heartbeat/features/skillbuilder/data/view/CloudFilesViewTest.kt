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
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Invoke the JNA callback pointers exactly as a 64-bit Cloud Files client would. */
class CloudFilesViewTest {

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
            Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), base, cleanupExecutor = { queue.add(it) },
        ) { root, owner -> CloudFilesView.connect(Client().also { clients.add(it) }, root, owner) }
        val original = Files.writeString(source.resolve("original"), "untouched")
        runBlocking {
            val path = source.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            val trial = workspace.variant(folder, emptyMap())
            val first = Path.of(trial.directory)
            assertTrue(trial.capture().changedFiles.isEmpty())
            workspace.recover(folder, path, key, false)
            assertEquals(listOf("register", "connect", "disconnect"), clients.first().events)
            assertTrue(Files.exists(first))
            val next = Path.of(workspace.variant(folder, emptyMap()).directory)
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
            Dispatchers.IO, ProjectSettingsDataSourceImpl(Dispatchers.IO), base, cleanupExecutor = { queue.add(it) },
        ) { root, owner -> CloudFilesView.connect(api, root, owner) }
        runBlocking {
            val path = source.toString()
            val key = workspace.executionFingerprint(path)
            val folder = workspace.temporary(path)
            workspace.prepare(folder, path, key)
            val dir = Path.of(workspace.variant(folder, emptyMap()).directory)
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
        assertTrue(provider.changes { emptyMap() }.isEmpty())
        api.list()
        assertEquals(setOf("original"), api.items.keys)
        assertEquals(setOf(Path.of("original")), provider.changes { emptyMap() })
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
                if (dir == owner) mapOf("source.kt" to 1, "links" to 9) else emptyMap()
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

        val events = mutableListOf<String>()
        val items = mutableMapOf<String, Long>()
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
            if (status < 0) return 0
            if (nextResult != 0) return nextResult.also { nextResult = 0 }
            when (info.getInt(4)) {
                0 -> {
                    offsets.add(parameters.getLong(24))
                    data.write(parameters.getPointer(16).getByteArray(0, parameters.getLong(32).toInt()))
                }
                4 -> {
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
                    }
                    parameters.setInt(36, processed)
                    if (cancelled) return 0x8007018E.toInt()
                }
                else -> error("Unexpected operation")
            }
            return 0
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
            assertEquals(".git", Path.of(directory.toString()).fileName.toString())
            assertEquals(1, flags)
            repeat(count) {
                val entry = entries.share(it * 88L)
                val name = entry.getPointer(0)
                var size = 0
                while (name.getShort(size.toLong()).toInt() != 0) size += 2
                items[name.getByteArray(0, size).toString(Charsets.UTF_16LE)] = entry.getPointer(56).getLong(0)
            }
            processed.value = count
            return event("git")
        }

        override fun CfGetSyncRootInfoByPath(
            path: WString, type: Int, info: Pointer, size: Int, returned: Pointer?,
        ): Int = error("Unexpected recovery")

        override fun CfGetPlaceholderStateFromFindData(data: Pointer): Int = error("Unexpected scan")
    }
}
