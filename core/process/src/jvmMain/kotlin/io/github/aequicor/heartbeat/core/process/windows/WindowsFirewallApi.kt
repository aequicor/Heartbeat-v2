package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsFirewallApi : StdCallLibrary {

    fun NetworkIsolationGetAppContainerConfig(count: IntByReference, exemptions: PointerByReference): Int

    companion object {

        fun load(): WindowsFirewallApi = Native.load("FirewallAPI", WindowsFirewallApi::class.java)
    }
}
