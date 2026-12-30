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

    fun prepareSettings(paths: Set<String>) {
        checkNotNull(provider).prepareSettings(paths)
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
        private const val IdentityLengthOffset = 1052L
        private const val IdentityOffset = 1056L
        private const val IdentityCapacity = 65_536L
        private val live = ConcurrentHashMap<Path, CloudFilesView>()

        // The Windows JDK reports even a hydrated Cloud Files placeholder as isOther.
        fun isPlaceholderFile(directory: Path, file: Path): Boolean {
            val view = live[directory] ?: return false
            return file.startsWith(directory) && file.toRealPath() == file &&
                CloudFilesIndex.isPlaceholderFile(view.api, file)
        }

        fun open(
            source: Path,
            owner: Path,
            excluded: Set<String> = setOf(),
            linked: Boolean = false,
        ): CloudFilesView {
            check(Files.getFileStore(owner).type().equals("NTFS", ignoreCase = true)) {
                "CfAPI требует временную папку на диске NTFS."
            }
            return connect(CloudFilesApi.load(), source, owner, excluded, linked)
        }

        @Suppress("TooGenericExceptionCaught") // Release the native registration on every startup failure.
        internal fun connect(
            api: CloudFilesApi,
            source: Path,
            owner: Path,
            excluded: Set<String> = setOf(),
            linked: Boolean = false,
        ): CloudFilesView {
            // Unregister traverses the whole tree. A repeat must never reuse a retiring sync root.
            val dir = Files.createTempDirectory(owner, "$Folder-")
            val provider = CloudFilesProvider(api, source, dir, excluded)
            val view = CloudFilesView(api, provider, dir)
            try {
                provider.prepareGit(linked)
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

        fun roots(owner: Path): List<Path> = Files.newDirectoryStream(owner).use { entries ->
            entries.filter { it.fileName.toString().let { name -> name == Folder || name.startsWith("$Folder-") } }
        }

        /** Validate the journal's root before releasing the lease. Windows may traverse the entire tree later. */
        fun prepareDetach(dir: Path): () -> Unit {
            check(Files.isDirectory(dir, NOFOLLOW_LINKS) && dir.toRealPath() == dir)
            val current = live[dir]
            if (current != null) {
                current.disconnect()
                return current::close
            }
            val api = CloudFilesApi.load()
            validateRegistration(api, dir)
            return {
                // The registration can change while cleanup is queued, even for the same NTFS directory.
                if (validateRegistration(api, dir)) {
                    api.CfUnregisterSyncRoot(WString(dir.toString())).checkCloudResult("Очистка прерванного исполнения")
                }
            }
        }

        private fun validateRegistration(api: CloudFilesApi, dir: Path): Boolean {
            if (!CloudFilesIndex.isSyncRoot(api, dir)) return false
            val root = WString(dir.toString())
            val expected = dir.identity()
            Memory(IdentityOffset + IdentityCapacity).use { info ->
                api.CfGetSyncRootInfoByPath(root, 1, info, info.size().toInt(), null)
                    .checkCloudResult("Проверка регистрации")
                val length = info.getInt(IdentityLengthOffset)
                check(length == expected.size && info.getByteArray(IdentityOffset, length).contentEquals(expected)) {
                    "Временная папка CfAPI принадлежит другому приложению."
                }
            }
            return true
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
