package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsAppContainerApi : StdCallLibrary {

    fun CreateAppContainerProfile(
        name: WString,
        displayName: WString,
        description: WString,
        capabilities: Pointer?,
        capabilityCount: Int,
        sid: PointerByReference,
    ): Int

    fun DeleteAppContainerProfile(name: WString): Int

    companion object {

        fun load(): WindowsAppContainerApi = Native.load("userenv", WindowsAppContainerApi::class.java)
    }
}
