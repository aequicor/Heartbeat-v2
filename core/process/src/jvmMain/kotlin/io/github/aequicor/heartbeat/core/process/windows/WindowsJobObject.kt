package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.WinNT.HANDLE

internal class WindowsJobObject private constructor(
    private val api: WindowsJobApi,
    private var handle: HANDLE?,
) : AutoCloseable {

    @Synchronized
    fun <T> withHandle(action: (HANDLE) -> T): T = action(checkNotNull(handle))

    @Synchronized
    @Throws(WindowsIsolationException::class)
    fun limits(): Limits {
        val job = checkNotNull(handle)
        val extended = WindowsJobExtendedLimits()
        query(job, extendedLimitInformation, extended.pointer, extended.size())
        extended.read()
        return Memory(8).use { cpu ->
            Memory(4).use { desktop ->
                query(job, cpuRateInformation, cpu, 8)
                query(job, basicUiRestrictions, desktop, 4)
                Limits(
                    extended.basic.limitFlags, extended.basic.activeProcessLimit,
                    extended.jobMemoryLimit.toLong(), cpu.getInt(0), cpu.getInt(4), desktop.getInt(0),
                )
            }
        }
    }

    @Synchronized
    @Throws(WindowsIsolationException::class)
    override fun close() {
        val job = handle ?: return
        if (!api.CloseHandle(job)) throw WindowsIsolationException("CloseHandle", Native.getLastError())
        handle = null
    }

    private fun query(job: HANDLE, type: Int, value: Pointer, size: Int) {
        if (!api.QueryInformationJobObject(job, type, value, size, null)) {
            throw WindowsIsolationException("QueryInformationJobObject", Native.getLastError())
        }
    }

    data class Limits(
        val flags: Int,
        val processCount: Int,
        val memoryBytes: Long,
        val cpuFlags: Int,
        val cpuRate: Int,
        val desktopRestrictions: Int,
    )

    companion object {

        private const val extendedLimitInformation = 9
        private const val basicUiRestrictions = 4
        private const val cpuRateInformation = 15
        private const val activeProcessLimit = 0x8
        private const val jobMemoryLimit = 0x200
        private const val silentBreakaway = 0x1000
        private const val killOnClose = 0x2000
        private const val cpuRateEnable = 0x1
        private const val cpuHardCap = 0x4
        private const val allUiRestrictions = 0xff
        val sandboxLimits = Limits(activeProcessLimit or jobMemoryLimit or killOnClose, 1,
            512L * 1024 * 1024, cpuRateEnable or cpuHardCap, 2500, allUiRestrictions)

        @Throws(WindowsIsolationException::class)
        fun create(api: WindowsJobApi = WindowsJobApi.load()): WindowsJobObject = create(api, sandboxLimits)

        @Throws(WindowsIsolationException::class)
        fun createHandleSource(): WindowsJobObject = create(
            WindowsJobApi.load(), Limits(activeProcessLimit or silentBreakaway or killOnClose, 1, 0, 0, 0, 0),
        )

        private fun create(api: WindowsJobApi, limits: Limits): WindowsJobObject {
            val handle = api.CreateJobObjectW(null, null)
                ?: throw WindowsIsolationException("CreateJobObjectW", Native.getLastError())
            val job = WindowsJobObject(api, handle)
            try {
                val extended = WindowsJobExtendedLimits().apply {
                    basic.activeProcessLimit = limits.processCount
                    basic.limitFlags = limits.flags
                    jobMemoryLimit = SIZE_T(limits.memoryBytes)
                    write()
                }
                set(api, handle, extendedLimitInformation, extended.pointer, extended.size())
                if (limits.cpuFlags != 0) {
                    Memory(8).use { cpu ->
                        cpu.setInt(0, limits.cpuFlags)
                        cpu.setInt(4, limits.cpuRate)
                        set(api, handle, cpuRateInformation, cpu, 8)
                    }
                }
                if (limits.desktopRestrictions != 0) {
                    Memory(4).use { desktop ->
                        desktop.setInt(0, limits.desktopRestrictions)
                        set(api, handle, basicUiRestrictions, desktop, 4)
                    }
                }
                if (job.limits() != limits) throw WindowsIsolationException("Verify job limits", 0)
                return job
            } catch (failure: Exception) {
                try {
                    job.close()
                } catch (cleanup: WindowsIsolationException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        private fun set(api: WindowsJobApi, job: HANDLE, type: Int, value: Pointer, size: Int) {
            if (!api.SetInformationJobObject(job, type, value, size)) {
                throw WindowsIsolationException("SetInformationJobObject", Native.getLastError())
            }
        }
    }
}
