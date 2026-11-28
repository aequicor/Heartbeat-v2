package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsArtifactFileApi : StdCallLibrary {

    fun GetFinalPathNameByHandleW(file: HANDLE, path: CharArray, capacity: Int, flags: Int): Int

    fun SetFilePointer(file: HANDLE, distance: Int, high: IntByReference?, method: Int): Int

    companion object {

        fun load(): WindowsArtifactFileApi = Native.load("kernel32", WindowsArtifactFileApi::class.java)
    }
}
