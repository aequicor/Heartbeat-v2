package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.WinBase.PROCESS_INFORMATION
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsProcessApi : StdCallLibrary {

    fun CreateProcessW(
        applicationName: WString,
        commandLine: CharArray?,
        processAttributes: Pointer?,
        threadAttributes: Pointer?,
        inheritHandles: Boolean,
        creationFlags: Int,
        environment: Pointer,
        currentDirectory: WString,
        startupInfo: WindowsStartupInfo,
        processInformation: PROCESS_INFORMATION,
    ): Boolean

    fun IsProcessInJob(process: HANDLE, job: HANDLE, result: IntByReference): Boolean

    fun ResumeThread(thread: HANDLE): Int

    fun GetSystemDirectoryW(path: CharArray, capacity: Int): Int

    fun GetProcessMitigationPolicy(process: HANDLE, policy: Int, buffer: Pointer, length: SIZE_T): Boolean

    fun QueryFullProcessImageNameW(process: HANDLE, flags: Int, path: CharArray, length: IntByReference): Boolean

    fun GetProcessHeap(): Pointer?

    fun HeapFree(heap: Pointer, flags: Int, allocation: Pointer): Boolean

    companion object {

        fun load(): WindowsProcessApi = Native.load("kernel32", WindowsProcessApi::class.java)
    }
}
