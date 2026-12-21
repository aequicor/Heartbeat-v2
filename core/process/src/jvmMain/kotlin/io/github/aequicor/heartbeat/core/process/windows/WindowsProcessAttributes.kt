package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR
import com.sun.jna.platform.win32.WinNT.HANDLE

internal class WindowsProcessAttributes private constructor(
    private val api: WindowsProcessAttributeApi,
    private val list: Memory,
) : AutoCloseable {

    private var closed = false

    private val values = mutableListOf<Memory>()

    @Synchronized
    fun <T> withPointer(action: (Pointer) -> T): T {
        check(!closed)
        return action(list)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        api.DeleteProcThreadAttributeList(list)
        values.forEach(Memory::close)
        list.close()
    }

    private fun add(attribute: Long, bytes: Long, write: (Memory) -> Unit) {
        val value = Memory(bytes)
        values.add(value)
        value.clear()
        write(value)
        if (!api.UpdateProcThreadAttribute(list, 0, ULONG_PTR(attribute), value, SIZE_T(bytes), null, null)) {
            throw WindowsIsolationException("Update process attributes", Native.getLastError())
        }
    }

    private fun addHandles(attribute: Long, vararg handles: HANDLE) {
        add(attribute, Native.POINTER_SIZE.toLong() * handles.size) { value ->
            handles.forEachIndexed { index, handle -> value.setPointer(index.toLong() * Native.POINTER_SIZE, handle.pointer) }
        }
    }

    companion object {

        private const val securityCapabilities = 0x00020009L
        private const val jobList = 0x0002000dL
        private const val handleList = 0x00020002L
        private const val parentProcess = 0x00020000L
        private const val mitigationPolicy = 0x00020007L
        private const val disableWin32k = 1L shl 28
        private const val commandAttributeCount = 3
        private const val errorInsufficientBuffer = 122

        /** The profile, job and handle source must remain open during creation of the child. */
        @Throws(WindowsIsolationException::class)
        fun create(
            sid: Pointer,
            job: HANDLE,
            source: HANDLE,
            stdin: HANDLE,
            stdout: HANDLE,
            stderr: HANDLE,
            api: WindowsProcessAttributeApi = WindowsProcessAttributeApi.load(),
        ): WindowsProcessAttributes = create(api, 5) {
            add(securityCapabilities, (Native.POINTER_SIZE * 2 + 8).toLong()) { it.setPointer(0, sid) }
            addHandles(jobList, job)
            addHandles(parentProcess, source)
            addHandles(handleList, stdin, stdout, stderr)
            add(mitigationPolicy, Long.SIZE_BYTES.toLong()) { it.setLong(0, disableWin32k) }
        }

        @Throws(WindowsIsolationException::class)
        fun forCommand(job: HANDLE, source: HANDLE, input: HANDLE, output: HANDLE): WindowsProcessAttributes =
            create(WindowsProcessAttributeApi.load(), commandAttributeCount) {
                addHandles(jobList, job)
                addHandles(parentProcess, source)
                addHandles(handleList, input, output)
            }

        @Throws(WindowsIsolationException::class)
        fun createHandleSource(job: HANDLE, api: WindowsProcessAttributeApi = WindowsProcessAttributeApi.load()):
            WindowsProcessAttributes = create(api, 1) { addHandles(jobList, job) }

        private fun create(
            api: WindowsProcessAttributeApi,
            count: Int,
            configure: WindowsProcessAttributes.() -> Unit,
        ): WindowsProcessAttributes {
            val attributes = WindowsProcessAttributes(api, initialize(api, count))
            try {
                attributes.configure()
                return attributes
            } catch (failure: Exception) {
                attributes.close()
                throw failure
            }
        }

        private fun initialize(api: WindowsProcessAttributeApi, attributeCount: Int): Memory = Memory(Native.SIZE_T_SIZE.toLong()).use { size ->
            size.clear()
            val success = api.InitializeProcThreadAttributeList(null, attributeCount, 0, size)
            val status = Native.getLastError()
            if (success || status != errorInsufficientBuffer) throw WindowsIsolationException("Size process attributes", status)
            val bytes = if (Native.SIZE_T_SIZE == 8) size.getLong(0) else size.getInt(0).toLong()
            if (bytes <= 0) throw WindowsIsolationException("Size process attributes", 0)
            val storage = Memory(bytes)
            if (!api.InitializeProcThreadAttributeList(storage, attributeCount, 0, size)) {
                val failure = WindowsIsolationException("Initialize process attributes", Native.getLastError())
                storage.close()
                throw failure
            }
            storage
        }
    }
}
