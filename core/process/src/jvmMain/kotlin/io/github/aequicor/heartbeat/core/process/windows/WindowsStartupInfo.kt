package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.WinBase.STARTUPINFO

@Structure.FieldOrder("startupInfo", "attributeList")
internal class WindowsStartupInfo : Structure() {

    @JvmField var startupInfo: STARTUPINFO = STARTUPINFO()

    @JvmField var attributeList: Pointer? = null
}
