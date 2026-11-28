package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsFileSecurityApi : StdCallLibrary {

    fun ConvertStringSecurityDescriptorToSecurityDescriptorW(
        sddl: WString, revision: Int, descriptor: PointerByReference, length: IntByReference?,
    ): Boolean

    companion object {

        fun load(): WindowsFileSecurityApi = Native.load("advapi32", WindowsFileSecurityApi::class.java)
    }
}
