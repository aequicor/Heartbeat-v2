package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE

/**
 * Snapshot a regular file before an engine can open it. The filesystem owns the write barrier,
 * including writes by child processes, truncation and memory mapped I/O. Never use hard links.
 */
internal object RecoveryFileCopy {

    private const val CloneNoFollow = 1
    private const val LinuxNoFollow = 0x20000
    private const val LinuxExclusiveWrite = 0xC1 // O_WRONLY | O_CREAT | O_EXCL
    private const val OwnerReadWrite = 384 // 0600
    private const val FileClone = 0x40049409L // _IOW(0x94, 9, int)

    private interface Posix : Library {

        fun clonefile(source: String, target: String, flags: Int): Int
        fun open(path: String, flags: Int, mode: Int): Int
        fun ioctl(fd: Int, request: NativeLong, source: Int): Int
        fun close(fd: Int): Int
    }

    private val libc by lazy { Native.load(Platform.C_LIBRARY_NAME, Posix::class.java) }

    /** The destination must be new. If a volume cannot share blocks, finish an independent copy or fail. */
    fun copy(source: Path, target: Path) {
        check(Files.isRegularFile(source, NOFOLLOW_LINKS))
        if (!tryClone(source, target)) copyIndependent(source, target)
        check(Files.isRegularFile(target, NOFOLLOW_LINKS))
    }

    private fun copyIndependent(source: Path, target: Path) {
        if (Platform.isWindows()) {
            // Windows delegates eligible same-volume copies to ReFS block cloning.
            Files.copy(source, target, NOFOLLOW_LINKS)
        } else {
            Files.newInputStream(source, NOFOLLOW_LINKS).use { input ->
                Files.newOutputStream(target, CREATE_NEW, WRITE).use { input.copyTo(it) }
            }
        }
    }

    internal fun tryClone(source: Path, target: Path): Boolean = try {
        when {
            Platform.isMac() -> libc.clonefile(source.toString(), target.toString(), CloneNoFollow) == 0
            Platform.isLinux() && (Platform.isIntel() || Platform.isARM()) -> reflink(source, target)
            else -> false
        }
    } catch (_: LinkageError) {
        false
    }

    private fun reflink(source: Path, target: Path): Boolean {
        val input = libc.open(source.toString(), LinuxNoFollow, 0)
        if (input < 0) return false
        try {
            return cloneTo(input, target)
        } finally {
            libc.close(input)
        }
    }

    private fun cloneTo(input: Int, target: Path): Boolean {
        val output = libc.open(target.toString(), LinuxExclusiveWrite or LinuxNoFollow, OwnerReadWrite)
        if (output < 0) return false
        var cloned = false
        try {
            cloned = libc.ioctl(output, NativeLong(FileClone), input) == 0
            return cloned
        } finally {
            libc.close(output)
            if (!cloned) Files.delete(target)
        }
    }
}
