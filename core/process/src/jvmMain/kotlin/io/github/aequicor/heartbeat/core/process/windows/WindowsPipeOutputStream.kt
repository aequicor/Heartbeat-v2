package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.ptr.IntByReference
import java.io.IOException
import java.io.OutputStream
import java.util.Objects
import kotlin.Throws as Throwable

internal class WindowsPipeOutputStream(
    private val kernel: Kernel32,
    private val handle: WindowsOwnedHandle,
) : OutputStream() {

    @Throwable(IOException::class)
    override fun write(value: Int) = write(byteArrayOf(value.toByte()))

    @Throwable(IOException::class)
    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        Objects.checkFromIndexSize(offset, length, bytes.size)
        if (length == 0) return
        handle.withOpenHandle { pipe ->
            val buffer = ByteArray(minOf(length, chunkBytes))
            val count = IntByReference()
            var position = offset
            val end = offset + length
            while (position < end) {
                val size = minOf(buffer.size, end - position)
                bytes.copyInto(buffer, endIndex = position + size, startIndex = position)
                if (!kernel.WriteFile(pipe, buffer, size, count, null)) {
                    throw IOException("WriteFile failed with Windows error ${Native.getLastError()}")
                }
                if (count.value != size) throw IOException("Windows pipe write was incomplete")
                position += size
            }
        }
    }

    @Throwable(IOException::class)
    override fun close() {
        try {
            handle.close()
        } catch (cause: WindowsIsolationException) {
            throw IOException("Could not close Windows output pipe", cause)
        }
    }

    private companion object {

        const val chunkBytes = 8192
    }
}
