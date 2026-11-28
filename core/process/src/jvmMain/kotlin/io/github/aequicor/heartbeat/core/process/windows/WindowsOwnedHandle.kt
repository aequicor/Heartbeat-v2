package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.platform.win32.WinNT.HANDLEByReference
import java.io.IOException
import kotlin.Throws as Throwable

internal class WindowsOwnedHandle(private val kernel: Kernel32, private var handle: HANDLE?) : AutoCloseable {

    @Synchronized
    fun value(): HANDLE = checkNotNull(handle)

    @Synchronized
    fun handleOrNull(): HANDLE? = handle

    @Synchronized
    @Throwable(IOException::class)
    fun <T> withOpenHandle(operation: (HANDLE) -> T): T =
        operation(handle ?: throw IOException("Windows pipe is closed"))

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    fun duplicateOrNull(): WindowsOwnedHandle? {
        val open = handle ?: return null
        val currentProcess = kernel.GetCurrentProcess()
        val duplicate = HANDLEByReference()
        if (!kernel.DuplicateHandle(currentProcess, open, currentProcess, duplicate, 0, false, duplicateSameAccess)) {
            throw WindowsIsolationException("DuplicateHandle for process wait", Native.getLastError())
        }
        return WindowsOwnedHandle(kernel, duplicate.value)
    }

    @Synchronized
    @Throwable(WindowsIsolationException::class)
    override fun close() {
        val open = handle ?: return
        if (!kernel.CloseHandle(open)) throw WindowsIsolationException("CloseHandle", Native.getLastError())
        handle = null
    }

    private companion object {

        const val duplicateSameAccess = 2
    }
}
