package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsJobApi : StdCallLibrary {

    fun CreateJobObjectW(attributes: Pointer?, name: Pointer?): HANDLE?

    fun SetInformationJobObject(job: HANDLE, infoClass: Int, information: Pointer, length: Int): Boolean

    fun AssignProcessToJobObject(job: HANDLE, process: HANDLE): Boolean

    fun QueryInformationJobObject(
        job: HANDLE,
        infoClass: Int,
        information: Pointer,
        length: Int,
        returnLength: IntByReference?,
    ): Boolean

    fun CloseHandle(handle: HANDLE): Boolean

    companion object {

        fun load(): WindowsJobApi = Native.load("kernel32", WindowsJobApi::class.java)
    }
}
