package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase.SECURITY_ATTRIBUTES
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT.HANDLEByReference
import java.io.InputStream
import java.io.OutputStream
import kotlin.Throws as Throwable

internal class WindowsStdioPipes private constructor(
    kernel: Kernel32,
    private val handles: List<WindowsOwnedHandle>,
) : AutoCloseable {

    val parentInput: WindowsOwnedHandle get() = handles[1]

    val parentOutput: WindowsOwnedHandle get() = handles[2]

    val parentError: WindowsOwnedHandle get() = handles[4]

    val childInput: WindowsOwnedHandle get() = handles[0]

    val childOutput: WindowsOwnedHandle get() = handles[3]

    val childError: WindowsOwnedHandle get() = handles[5]

    val stdin: OutputStream = WindowsPipeOutputStream(kernel, parentInput)

    val stdout: InputStream = WindowsPipeInputStream(kernel, parentOutput)

    val stderr: InputStream = WindowsPipeInputStream(kernel, parentError)

    @Throwable(WindowsIsolationException::class)
    fun closeChildEnds() = closeHandles(listOf(childInput, childOutput, childError))

    @Throwable(WindowsIsolationException::class)
    override fun close() = closeHandles(handles)

    companion object {

        @Throwable(WindowsIsolationException::class)
        fun create(kernel: Kernel32): WindowsStdioPipes {
            val handles = mutableListOf<WindowsOwnedHandle>()
            try {
                repeat(3) {
                    val reader = HANDLEByReference()
                    val writer = HANDLEByReference()
                    val security = SECURITY_ATTRIBUTES().apply { dwLength = DWORD(size().toLong()) }
                    if (!kernel.CreatePipe(reader, writer, security, 0)) {
                        throw WindowsIsolationException("CreatePipe", Native.getLastError())
                    }
                    handles.add(WindowsOwnedHandle(kernel, reader.value))
                    handles.add(WindowsOwnedHandle(kernel, writer.value))
                }
                return WindowsStdioPipes(kernel, handles)
            } catch (failure: Exception) {
                try {
                    closeHandles(handles)
                } catch (cleanup: WindowsIsolationException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        private fun closeHandles(handles: List<WindowsOwnedHandle>) {
            var failure: WindowsIsolationException? = null
            for (handle in handles) {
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
