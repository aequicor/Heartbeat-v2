package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsProcessAttributeApi : StdCallLibrary {

    fun InitializeProcThreadAttributeList(list: Pointer?, count: Int, flags: Int, size: Pointer): Boolean

    fun UpdateProcThreadAttribute(
        list: Pointer,
        flags: Int,
        attribute: ULONG_PTR,
        value: Pointer,
        size: SIZE_T,
        previous: Pointer?,
        returnSize: Pointer?,
    ): Boolean

    fun DeleteProcThreadAttributeList(list: Pointer)

    companion object {

        fun load(): WindowsProcessAttributeApi = Native.load("kernel32", WindowsProcessAttributeApi::class.java)
    }
}
