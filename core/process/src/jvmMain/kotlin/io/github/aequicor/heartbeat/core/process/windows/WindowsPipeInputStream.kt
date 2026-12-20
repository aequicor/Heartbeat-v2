package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinError.ERROR_BROKEN_PIPE
import com.sun.jna.ptr.IntByReference
import java.io.IOException
import java.io.InputStream
import java.util.Objects
import kotlin.Throws as Throwable

internal class WindowsPipeInputStream(
    private val kernel: Kernel32,
    private val handle: WindowsOwnedHandle,
) : InputStream() {

    @Throwable(IOException::class)
    override fun available(): Int = handle.withOpenHandle { pipe ->
        val count = IntByReference()
        if (kernel.PeekNamedPipe(pipe, null, 0, null, count, null)) return@withOpenHandle count.value
        val error = Native.getLastError()
        if (error == ERROR_BROKEN_PIPE) return@withOpenHandle 0
        throw IOException("PeekNamedPipe failed with Windows error $error")
    }

    @Throwable(IOException::class)
    override fun read(): Int {
        val byte = ByteArray(1)
        return if (read(byte) < 0) -1 else byte[0].toInt() and 0xff
    }

    @Throwable(IOException::class)
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        Objects.checkFromIndexSize(offset, length, bytes.size)
        if (length == 0) return 0
        return handle.withOpenHandle { pipe ->
            val buffer = ByteArray(minOf(length, chunkBytes))
            val count = IntByReference()
            do {
                if (!kernel.ReadFile(pipe, buffer, buffer.size, count, null)) {
                    val error = Native.getLastError()
                    if (error == ERROR_BROKEN_PIPE) return@withOpenHandle -1
                    throw IOException("ReadFile failed with Windows error $error")
                }
            } while (count.value == 0)
            buffer.copyInto(bytes, offset, endIndex = count.value)
            count.value
        }
    }

    @Throwable(IOException::class)
    override fun close() {
        try {
            handle.close()
        } catch (cause: WindowsIsolationException) {
            throw IOException("Could not close Windows input pipe", cause)
        }
    }

    private companion object {

        const val chunkBytes = 8192
    }
}
