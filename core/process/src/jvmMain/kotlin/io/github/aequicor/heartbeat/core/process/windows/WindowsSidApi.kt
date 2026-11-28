package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsSidApi : StdCallLibrary {

    fun IsValidSid(sid: Pointer): Boolean

    fun FreeSid(sid: Pointer): Pointer?

    companion object {

        fun load(): WindowsSidApi = Native.load("advapi32", WindowsSidApi::class.java)
    }
}
