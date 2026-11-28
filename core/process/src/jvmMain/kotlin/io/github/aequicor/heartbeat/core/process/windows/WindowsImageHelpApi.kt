package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsImageHelpApi : StdCallLibrary {

    fun ImageEnumerateCertificates(file: HANDLE, filter: Short, count: IntByReference, indices: Pointer?, length: Int): Boolean

    companion object {

        fun load(): WindowsImageHelpApi = Native.load("imagehlp", WindowsImageHelpApi::class.java)
    }
}
