package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsProcessTokenApi : StdCallLibrary {

    fun GetTokenInformation(token: HANDLE, type: Int, data: Pointer?, length: Int, written: IntByReference): Boolean

    companion object {

        fun load(): WindowsProcessTokenApi = Native.load("advapi32", WindowsProcessTokenApi::class.java)
    }
}
