package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase.PROCESS_INFORMATION
import com.sun.jna.platform.win32.WinBase.WAIT_OBJECT_0
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.platform.win32.WinNT.HANDLEByReference
import java.nio.file.Path
import kotlin.Throws as Throwable

/** The suspended helper owns the only inheritable copies of the pipe handles. */
internal class WindowsHandleSource private constructor(
    private val kernel: Kernel32,
    private val job: WindowsJobObject,
    private val process: WindowsOwnedHandle,
) : AutoCloseable {

    fun handle(): HANDLE = process.value()

    @Throwable(WindowsIsolationException::class)
    fun duplicate(handle: HANDLE): HANDLE {
        val copy = HANDLEByReference()
        if (!kernel.DuplicateHandle(kernel.GetCurrentProcess(), handle, process.value(), copy, 0, true, sameAccess)) {
            throw WindowsIsolationException("DuplicateHandle for stdio", Native.getLastError())
        }
        return copy.value
    }

    @Throwable(WindowsIsolationException::class)
    override fun close() {
        process.use {
            val handle = it.handleOrNull() ?: return
            job.close()
            if (kernel.WaitForSingleObject(handle, shutdownWaitMillis) != WAIT_OBJECT_0) {
                throw WindowsIsolationException("Wait for stdio handle source", 0)
            }
        }
    }

    companion object {

        private const val sameAccess = 2
        private const val createSuspended = 0x00000004
        private const val unicodeEnvironment = 0x00000400
        private const val extendedStartupInfo = 0x00080000
        private const val noWindow = 0x08000000
        private const val shutdownWaitMillis = 5000

        @Throwable(WindowsIsolationException::class)
        fun create(api: WindowsProcessApi, kernel: Kernel32): WindowsHandleSource {
            val systemDirectory = CharArray(260)
            val length = api.GetSystemDirectoryW(systemDirectory, systemDirectory.size)
            if (length <= 0 || length >= systemDirectory.size) {
                throw WindowsIsolationException("GetSystemDirectoryW", Native.getLastError())
            }
            val directory = Path.of(systemDirectory.concatToString(0, length))
            val executable = directory.resolve("sort.exe")
            val job = WindowsJobObject.createHandleSource()
            try {
                val info = PROCESS_INFORMATION()
                job.withHandle { handle ->
                    WindowsProcessAttributes.createHandleSource(handle).use { attributes ->
                        attributes.withPointer { list ->
                            Memory(4).use { environment ->
                                environment.clear()
                                val startup = WindowsStartupInfo().apply {
                                    startupInfo.cb = DWORD(size().toLong())
                                    attributeList = list
                                }
                                if (!api.CreateProcessW(
                                        WString(executable.toString()), null, null, null, false,
                                        createSuspended or unicodeEnvironment or extendedStartupInfo or noWindow,
                                        environment, WString(directory.toString()), startup, info,
                                    )
                                ) {
                                    throw WindowsIsolationException("CreateProcessW for stdio handle source", Native.getLastError())
                                }
                            }
                        }
                    }
                }
                val source = WindowsHandleSource(kernel, job, WindowsOwnedHandle(kernel, info.hProcess))
                try {
                    WindowsOwnedHandle(kernel, info.hThread).close()
                    return source
                } catch (failure: WindowsIsolationException) {
                    try {
                        source.close()
                    } catch (cleanup: WindowsIsolationException) {
                        failure.addSuppressed(cleanup)
                    }
                    throw failure
                }
            } catch (failure: Exception) {
                try {
                    job.close()
                } catch (cleanup: WindowsIsolationException) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }
    }
}
