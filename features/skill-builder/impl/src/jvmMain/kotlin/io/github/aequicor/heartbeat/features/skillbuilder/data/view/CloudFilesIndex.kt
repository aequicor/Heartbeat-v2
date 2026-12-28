package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinError
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** Inspect only folders already requested from CfAPI. Never hydrate an untouched file to compute a diff. */
internal class CloudFilesIndex(private val root: Path) {

    private class Listing(val names: Set<String>, val complete: Boolean)

    private val listed = ConcurrentHashMap<Path, Listing>()
    private val renamed = ConcurrentHashMap.newKeySet<Path>()

    fun populated(directory: Path, names: Set<String>) {
        listed[directory] = Listing(names, complete = true)
    }

    // A cancelled request can leave writable placeholders behind. Keep them visible to capture,
    // but let the next FETCH_PLACEHOLDERS finish the directory. A concurrent full listing wins.
    fun partiallyPopulated(directory: Path, names: Set<String>) {
        if (names.isEmpty()) return
        listed.compute(directory) { _, previous ->
            when {
                previous == null -> Listing(names, complete = false)
                previous.complete -> previous
                else -> Listing(previous.names + names, complete = false)
            }
        }
    }

    fun isPopulated(directory: Path): Boolean = listed[directory]?.complete == true

    fun renamed(relative: Path) {
        renamed.add(relative)
    }

    internal fun changes(
        includeDirectory: (Path) -> Boolean = { true },
        list: (Path) -> Map<String, Int>,
    ): Set<Path> = buildSet {
        addAll(renamed)
        for ((relative, before) in listed.entries.toList()) {
            val folder = root.resolve(relative)
            if (!includeDirectory(relative) || !Files.isDirectory(folder, NOFOLLOW_LINKS)) continue
            check(folder.toRealPath().startsWith(root))
            val entries = list(folder)
            // Listing a partial folder can itself trigger a retry. Only files published before
            // the scan can be missing, but newly published placeholders are not user additions.
            val original = if (before.complete) before.names else listed.getValue(relative).names
            for (name in before.names) if (name !in entries) add(relative.resolve(name))
            for ((name, state) in entries) {
                check(state != -1) { "CfAPI не удалось прочитать состояние файла." }
                if (name !in original || state and InSync == 0 && state and Directory == 0) {
                    add(relative.resolve(name))
                }
            }
        }
    }

    companion object {

        private const val Placeholder = 1
        private const val InSync = 8
        private const val SyncRoot = 2
        private const val Directory = 0x10000
        private const val DirectoryAttribute = 0x10
        private const val FileNameOffset = 44L // WIN32_FIND_DATAW.cFileName

        // Use the extended Win32 namespace even if longPathAware is absent from the JVM manifest.
        internal fun nativePath(path: String): String = when {
            path.startsWith("\\\\?\\") -> path
            path.startsWith("\\\\") -> "\\\\?\\UNC\\" + path.drop(2)
            else -> "\\\\?\\$path"
        }

        internal fun listingError(relative: Path, code: Int): IllegalStateException {
            val folder = relative.toString().ifEmpty { "." }
            return IllegalStateException("CfAPI не удалось получить список файлов (Win32 $code). Папка «$folder».")
        }

        fun isSyncRoot(api: CloudFilesApi, dir: Path): Boolean = state(api, dir) and SyncRoot != 0

        fun isPlaceholderFile(api: CloudFilesApi, file: Path): Boolean {
            val flags = state(api, file)
            return flags and Placeholder != 0 && flags and Directory == 0
        }

        private fun state(api: CloudFilesApi, path: Path): Int {
            val data = WinBase.WIN32_FIND_DATA()
            val handle = Kernel32.INSTANCE.FindFirstFile(nativePath(path.toString()), data.pointer)
            check(handle != WinBase.INVALID_HANDLE_VALUE) { "CfAPI не удалось проверить временную папку." }
            return try {
                val state = api.CfGetPlaceholderStateFromFindData(data.pointer)
                check(state != -1)
                if (data.pointer.getInt(0) and DirectoryAttribute != 0) state or Directory else state
            } finally {
                Kernel32.INSTANCE.FindClose(handle)
            }
        }

        fun entries(api: CloudFilesApi, root: Path, dir: Path): Map<String, Int> = buildMap {
            val kernel = Kernel32.INSTANCE
            val data = WinBase.WIN32_FIND_DATA()
            val handle = kernel.FindFirstFile(nativePath(dir.toString()) + "\\*", data.pointer)
            if (handle == WinBase.INVALID_HANDLE_VALUE) {
                val code = Native.getLastError()
                if (code == WinError.ERROR_FILE_NOT_FOUND) return@buildMap
                throw listingError(root.relativize(dir), code)
            }
            try {
                do {
                    // Read just cFileName and dwFileAttributes from WIN32_FIND_DATAW, not all timestamps.
                    val name = data.pointer.getWideString(FileNameOffset)
                    if (name == "." || name == "..") continue
                    val state = api.CfGetPlaceholderStateFromFindData(data.pointer)
                    val folder = data.pointer.getInt(0) and 0x10 != 0
                    put(name, if (folder) state or Directory else state)
                } while (kernel.FindNextFile(handle, data.pointer))
                val code = Native.getLastError()
                if (code != WinError.ERROR_NO_MORE_FILES) throw listingError(root.relativize(dir), code)
            } finally {
                kernel.FindClose(handle)
            }
        }
    }
}
