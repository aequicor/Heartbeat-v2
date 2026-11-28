package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase.FILE_STANDARD_INFO
import com.sun.jna.platform.win32.WinBase.INVALID_HANDLE_VALUE
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT.GENERIC_READ
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Collections
import kotlin.Throws as Throwable

internal class WindowsLaunchArtifacts private constructor(
    private val handles: List<WindowsOwnedHandle>,
    private val files: Map<Path, HANDLE>,
    private val executablePath: String,
    private val executableNativePath: String,
    val fingerprint: Map<Path, WindowsArtifactFingerprint>,
) : AutoCloseable {

    private var closed = false

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    fun <T> withVerifiedExecutable(expected: Map<Path, WindowsArtifactFingerprint>, action: (String, String) -> T): T {
        check(!closed)
        if (fingerprint != expected) throw WindowsIsolationException("Verify launch artifact fingerprint", 0)
        return action(executablePath, executableNativePath)
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class, IOException::class)
    fun copyFile(source: Path, destination: Path) {
        check(!closed)
        val file = files.getValue(source)
        if (WindowsArtifactFileApi.load().SetFilePointer(file, 0, null, 0) != 0) {
            throw WindowsIsolationException("Rewind source artifact", Native.getLastError())
        }
        val output = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        try {
            output.use { readArtifact(Kernel32.INSTANCE, file) { buffer, size -> it.write(buffer, 0, size) } }
        } catch (failure: Exception) {
            try {
                Files.deleteIfExists(destination)
            } catch (cleanup: IOException) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    override fun close() {
        closed = true
        closeHandles(handles)
    }

    companion object {

        private const val fixedDrive = 3
        private const val fileShareRead = 0x1
        private const val openExisting = 3
        private const val backupSemantics = 0x02000000
        private const val openReparsePoint = 0x00200000
        private const val directoryAttribute = 0x10
        private const val reparsePointAttribute = 0x400
        private const val fileAttributeTagInfo = 9
        private const val fileStandardInfo = 1
        private const val fileCaseSensitiveInfo = 23
        private const val volumeNameDos = 0
        private const val volumeNameGuid = 0x1
        private const val volumeNameNt = 0x2
        private const val errorHandleEof = 38
        private val driveRoot = Regex("[A-Za-z]:\\\\")
        private val volumeRoot = Regex("""[0-9A-Fa-f]{8}(-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}""")

        /** The dependency list must include the entire non-system executable dependency set. */
        @Throwable(WindowsIsolationException::class)
        fun open(executable: Path, dependencies: Set<Path>): WindowsLaunchArtifacts {
            require(executable.fileName?.toString()?.endsWith(".exe", ignoreCase = true) == true)
            val kernel = Kernel32.INSTANCE
            val fileApi = WindowsArtifactFileApi.load()
            val authenticode = WindowsAuthenticode(fileApi)
            val handles = mutableListOf<WindowsOwnedHandle>()
            val files = mutableMapOf<Path, HANDLE>()
            val directories = mutableMapOf<Path, String>()
            val fingerprint = mutableMapOf<Path, WindowsArtifactFingerprint>()
            var executablePath: String? = null
            var executableNativePath: String? = null
            try {
                for (path in setOf(executable) + dependencies) {
                    val root = path.root ?: throw WindowsIsolationException("Verify artifact drive", 0)
                    require(driveRoot.matches(root.toString()) && path == path.normalize() && path.nameCount > 0)
                    require(path.none { segment -> segment.toString().let { it.endsWith('.') || it.endsWith(' ') || ':' in it } })
                    var current = root
                    var canonical = directories.getOrPut(root) { canonicalRoot(kernel, fileApi, root, handles) }
                    for (index in 0 until path.nameCount - 1) {
                        val segment = path.getName(index)
                        current = current.resolve(segment)
                        val parent = canonical
                        canonical = directories.getOrPut(current) {
                            val handle = openHandle(kernel, childPath(parent, segment.toString()), true, handles)
                            canonicalChild(fileApi, handle, parent)
                        }
                    }
                    val file = openHandle(kernel, childPath(canonical, path.fileName.toString()), false, handles)
                    files[path] = file
                    canonicalChild(fileApi, file, canonical)
                    val dosPath = canonicalPath(fileApi, file, volumeNameDos).removePrefix("\\\\?\\")
                    if (dosPath.length < 4 || !driveRoot.matches(dosPath.substring(0, 3))) {
                        throw WindowsIsolationException("Verify launch image path", 0)
                    }
                    val signature = authenticode.verify(dosPath, file)
                    authenticode.rewind(file)
                    fingerprint[path] = WindowsArtifactFingerprint(sha256(kernel, file), signature)
                    if (path == executable) {
                        executablePath = dosPath
                        executableNativePath = canonicalPath(fileApi, file, volumeNameNt)
                    }
                }
                return WindowsLaunchArtifacts(
                    handles, files, checkNotNull(executablePath), checkNotNull(executableNativePath),
                    Collections.unmodifiableMap(fingerprint),
                )
            } catch (failure: Exception) {
                try {
                    closeHandles(handles)
                } catch (cleanup: Exception) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        @Throwable(WindowsIsolationException::class, IOException::class)
        fun copyProjectFile(source: Path, destination: Path, remainingBytes: Long): Long {
            val root = source.root ?: throw WindowsIsolationException("Verify project file drive", 0)
            require(driveRoot.matches(root.toString()) && source == source.normalize() && source.nameCount > 0)
            require(source.none { segment -> segment.toString().let { it.endsWith('.') || it.endsWith(' ') || ':' in it } })
            val kernel = Kernel32.INSTANCE
            val api = WindowsArtifactFileApi.load()
            val handles = mutableListOf<WindowsOwnedHandle>()
            return AutoCloseable { closeHandles(handles) }.use {
                var parent = canonicalRoot(kernel, api, root, handles)
                for (index in 0 until source.nameCount - 1) {
                    val directory = openHandle(kernel, childPath(parent, source.getName(index).toString()), true, handles)
                    parent = canonicalChild(api, directory, parent)
                }
                val file = openHandle(kernel, childPath(parent, source.fileName.toString()), false, handles)
                canonicalChild(api, file, parent)
                val information = FILE_STANDARD_INFO()
                if (!kernel.GetFileInformationByHandleEx(file, fileStandardInfo, information.pointer, DWORD(information.size().toLong()))) {
                    throw WindowsIsolationException("Read project file metadata", Native.getLastError())
                }
                information.read()
                if (information.NumberOfLinks != 1) throw WindowsIsolationException("Verify project file has one hard link", 0)
                val length = information.EndOfFile.value
                if (length !in 0..remainingBytes) throw IOException("Windows project file snapshot limit exceeded")
                copyPinnedProjectFile(kernel, file, destination, length)
                length
            }
        }

        private fun copyPinnedProjectFile(kernel: Kernel32, file: HANDLE, destination: Path, expectedBytes: Long) {
            val output = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
            try {
                var remaining = expectedBytes
                output.use {
                    readArtifact(kernel, file) { buffer, size ->
                        remaining -= size
                        if (remaining < 0) throw IOException("Windows project file changed before copying")
                        it.write(buffer, 0, size)
                    }
                }
                if (remaining != 0L) throw IOException("Windows project file changed before copying")
            } catch (failure: Exception) {
                try {
                    Files.deleteIfExists(destination)
                } catch (cleanup: IOException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        private fun canonicalRoot(
            kernel: Kernel32, fileApi: WindowsArtifactFileApi, root: Path, handles: MutableList<WindowsOwnedHandle>,
        ): String {
            if (kernel.GetDriveType(root.toString()) != fixedDrive) {
                throw WindowsIsolationException("Verify file drive", 0)
            }
            val rootHandle = openHandle(kernel, root.toString(), true, handles)
            return canonicalPath(fileApi, rootHandle).also {
                val prefix = "\\\\?\\Volume{"
                if (!it.startsWith(prefix) || !it.endsWith("}\\") ||
                    !volumeRoot.matches(it.substring(prefix.length, it.length - 2))
                ) {
                    throw WindowsIsolationException("Verify file volume root", 0)
                }
            }
        }

        private fun childPath(parent: String, name: String): String = parent.trimEnd('\\') + "\\" + name

        private fun openHandle(kernel: Kernel32, path: String, directory: Boolean, handles: MutableList<WindowsOwnedHandle>): HANDLE {
            val flags = openReparsePoint or if (directory) backupSemantics else 0
            val handle = kernel.CreateFile(path, GENERIC_READ, fileShareRead, null, openExisting, flags, null)
            if (handle == null || handle == INVALID_HANDLE_VALUE) {
                throw WindowsIsolationException("Open launch artifact", Native.getLastError())
            }
            handles.add(WindowsOwnedHandle(kernel, handle))
            Memory(8).use { information ->
                if (!kernel.GetFileInformationByHandleEx(handle, fileAttributeTagInfo, information, DWORD(information.size()))) {
                    throw WindowsIsolationException("Read launch artifact attributes", Native.getLastError())
                }
                val attributes = information.getInt(0)
                if (attributes and reparsePointAttribute != 0 || (attributes and directoryAttribute != 0) != directory) {
                    throw WindowsIsolationException("Verify launch artifact attributes", 0)
                }
                if (directory) {
                    if (!kernel.GetFileInformationByHandleEx(handle, fileCaseSensitiveInfo, information, DWORD(4L))) {
                        throw WindowsIsolationException("Read artifact directory case policy", Native.getLastError())
                    }
                    if (information.getInt(0) != 0) throw WindowsIsolationException("Verify artifact directory case policy", 0)
                }
            }
            return handle
        }

        private fun canonicalChild(api: WindowsArtifactFileApi, handle: HANDLE, parent: String): String {
            val path = canonicalPath(api, handle)
            if (path.substringBeforeLast('\\') != parent.trimEnd('\\')) {
                throw WindowsIsolationException("Verify launch artifact parent", 0)
            }
            return path
        }

        private fun canonicalPath(api: WindowsArtifactFileApi, handle: HANDLE, volumeFormat: Int = volumeNameGuid): String {
            val path = CharArray(32_768)
            val length = api.GetFinalPathNameByHandleW(handle, path, path.size, volumeFormat)
            if (length <= 0 || length >= path.size) throw WindowsIsolationException("Resolve launch artifact", Native.getLastError())
            return path.concatToString(0, length)
        }

        private fun sha256(kernel: Kernel32, handle: HANDLE): String {
            val digest = MessageDigest.getInstance("SHA-256")
            readArtifact(kernel, handle) { buffer, size -> digest.update(buffer, 0, size) }
            return digest.digest().toHexString()
        }

        private fun readArtifact(kernel: Kernel32, handle: HANDLE, consume: (ByteArray, Int) -> Unit) {
            val buffer = ByteArray(64 * 1024)
            val read = IntByReference()
            while (true) {
                if (!kernel.ReadFile(handle, buffer, buffer.size, read, null)) {
                    val error = Native.getLastError()
                    if (error == errorHandleEof) break
                    throw WindowsIsolationException("Read launch artifact", error)
                }
                if (read.value == 0) break
                consume(buffer, read.value)
            }
        }

        private fun closeHandles(handles: List<WindowsOwnedHandle>) {
            var failure: WindowsIsolationException? = null
            for (handle in handles.asReversed()) {
                try {
                    handle.close()
                } catch (cleanup: WindowsIsolationException) {
                    if (failure == null) failure = cleanup else failure.addSuppressed(cleanup)
                }
            }
            failure?.let { throw it }
        }
    }
}
