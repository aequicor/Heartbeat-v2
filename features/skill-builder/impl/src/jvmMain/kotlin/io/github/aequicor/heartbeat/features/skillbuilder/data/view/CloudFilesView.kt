package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Memory
import com.sun.jna.WString
import com.sun.jna.ptr.LongByReference
import java.lang.ref.Reference
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** One temporary, local-only Windows sync root per trial. No connection to a cloud service. */
internal class CloudFilesView private constructor(
    private val api: CloudFilesApi,
    private var provider: CloudFilesProvider?,
    override val directory: Path,
) : ExecutionView {

    private val root = WString(directory.toString())
    private val connection = LongByReference()
    private var registered = false
    private var connected = false

    private fun start() {
        val name = wide("Heartbeat Lab")
        val version = wide("1.0")
        val identity = directory.identity()
        val id = Memory(identity.size.toLong()).apply { write(0, identity, 0, identity.size) }
        // CF_SYNC_REGISTRATION. Keep the unique identity separate from the stable provider GUID.
        val registration = Memory(72).apply {
            clear()
            setInt(0, size().toInt())
            setPointer(8, name)
            setPointer(16, version)
            setPointer(24, id)
            setInt(32, identity.size)
            setLong(52, 0x4123D3844A681524L)
            setLong(60, 0x6AE9F0023819ACB2L)
        }
        val policies = Memory(24).apply {
            clear()
            setInt(0, size().toInt())
            setShort(4, 2) // CF_HYDRATION_POLICY_FULL on first data access
            setShort(8, 2) // CF_POPULATION_POLICY_FULL on first access to each folder
        }
        try {
            api.CfRegisterSyncRoot(root, registration, policies, 0).checkCloudResult("Регистрация папки")
            registered = true
        } finally {
            Reference.reachabilityFence(name)
            Reference.reachabilityFence(version)
            Reference.reachabilityFence(id)
        }
        api.CfConnectSyncRoot(root, checkNotNull(provider).table, null, 0, connection)
            .checkCloudResult("Подключение папки")
        connected = true
        // Native worker threads own callback pointers until disconnect, even if the store is recreated.
        live[directory] = this
    }

    override fun changes(includeDirectory: (Path) -> Boolean): Set<Path> {
        check(connected)
        return checkNotNull(provider).changes(includeDirectory)
    }

    @Synchronized
    fun disconnect() {
        if (connected) {
            api.CfDisconnectSyncRoot(connection.value).checkCloudResult("Отключение папки")
            connected = false
            live.remove(directory, this)
            // Release the potentially large index and callback table before queued unregistration.
            provider = null
        }
    }

    @Synchronized
    override fun close() {
        disconnect()
        if (registered) {
            api.CfUnregisterSyncRoot(root).checkCloudResult("Удаление регистрации папки")
            registered = false
        }
    }

    companion object {

        private const val Folder = "cf-view"
        private val live = ConcurrentHashMap<Path, CloudFilesView>()

        fun open(source: Path, owner: Path): CloudFilesView {
            check(Files.getFileStore(owner).type().equals("NTFS", ignoreCase = true)) {
                "CfAPI требует временную папку на диске NTFS."
            }
            return connect(CloudFilesApi.load(), source, owner)
        }

        internal fun connect(api: CloudFilesApi, source: Path, owner: Path): CloudFilesView {
            // Unregister traverses the whole tree. A repeat must never reuse a retiring sync root.
            val dir = Files.createTempDirectory(owner, "$Folder-")
            val provider = CloudFilesProvider(api, source, dir)
            val view = CloudFilesView(api, provider, dir)
            try {
                provider.prepareGit()
                view.start()
                provider.publishGit()
                return view
            } catch (failure: Throwable) {
                try {
                    view.close()
                    Files.deleteIfExists(dir.resolve(".git"))
                    Files.delete(dir)
                } catch (cleanup: Exception) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        /** On restart, only unregister a sync root with the exact journal-specific identity. */
        fun roots(owner: Path): List<Path> = Files.newDirectoryStream(owner).use { entries ->
            entries.filter { it.fileName.toString().let { name -> name == Folder || name.startsWith("$Folder-") } }
        }

        fun detach(dir: Path) {
            check(Files.isDirectory(dir, NOFOLLOW_LINKS) && dir.toRealPath() == dir)
            val current = live[dir]
            if (current != null) {
                current.close()
                return
            }
            val api = CloudFilesApi.load()
            if (!CloudFilesIndex.isSyncRoot(api, dir)) return
            val root = WString(dir.toString())
            val expected = dir.identity()
            Memory(1056L + 65536).use { info ->
                api.CfGetSyncRootInfoByPath(root, 1, info, info.size().toInt(), null)
                    .checkCloudResult("Проверка регистрации")
                check(info.getInt(1052) == expected.size && info.getByteArray(1056, expected.size).contentEquals(expected)) {
                    "Временная папка CfAPI принадлежит другому приложению."
                }
            }
            api.CfUnregisterSyncRoot(root).checkCloudResult("Очистка прерванного исполнения")
        }

        private fun Path.identity(): ByteArray {
            val suffix = if (fileName.toString() == Folder) "" else "/$fileName"
            return ("heartbeat-lab/" + parent.fileName + suffix).toByteArray()
        }

        private fun wide(value: String) = Memory((value.length + 1L) * 2).apply {
            val bytes = (value + '\u0000').toByteArray(Charsets.UTF_16LE)
            write(0, bytes, 0, bytes.size)
        }
    }
}
