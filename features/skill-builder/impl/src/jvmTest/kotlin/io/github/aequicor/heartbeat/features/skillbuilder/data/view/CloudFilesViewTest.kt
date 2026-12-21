package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.LongByReference
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Invoke the JNA callback pointers exactly as a 64-bit Cloud Files client would. */
class CloudFilesViewTest {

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
        for (stage in listOf("register", "connect")) {
            val api = Client(stage)
            val error = assertFailsWith<IllegalStateException> { CloudFilesView.connect(api, root, owner) }
            assertTrue("CfAPI" in error.message.orEmpty())
            assertEquals(
                if (stage == "register") listOf("register") else listOf("register", "connect", "unregister"),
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
            when (info.getInt(4)) {
                0 -> {
                    offsets.add(parameters.getLong(24))
                    data.write(parameters.getPointer(16).getByteArray(0, parameters.getLong(32).toInt()))
                }
                4 -> {
                    val count = parameters.getInt(32)
                    totals += parameters.getLong(16)
                    batches += count to (parameters.getInt(8) and 2 != 0)
                    repeat(count) {
                        val entry = parameters.getPointer(24).share(it * 88L)
                        val name = entry.getPointer(0)
                        var size = 0
                        while (name.getShort(size.toLong()).toInt() != 0) size += 2
                        val text = name.getByteArray(0, size).toString(Charsets.UTF_16LE)
                        items[text] = entry.getPointer(56).getLong(0)
                    }
                    parameters.setInt(36, count)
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

        override fun CfGetSyncRootInfoByPath(
            path: WString, type: Int, info: Pointer, size: Int, returned: Pointer?,
        ): Int = error("Unexpected recovery")

        override fun CfGetPlaceholderStateFromFindData(data: Pointer): Int = error("Unexpected scan")
    }
}
