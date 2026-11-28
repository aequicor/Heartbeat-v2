package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Structure
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.WinNT.IO_COUNTERS

@Structure.FieldOrder(
    "basic", "ioCounters", "processMemoryLimit", "jobMemoryLimit", "peakProcessMemoryUsed", "peakJobMemoryUsed",
)
internal class WindowsJobExtendedLimits : Structure() {

    @JvmField var basic: WindowsJobBasicLimits = WindowsJobBasicLimits()
    @JvmField var ioCounters: IO_COUNTERS = IO_COUNTERS()
    @JvmField var processMemoryLimit: SIZE_T = SIZE_T()
    @JvmField var jobMemoryLimit: SIZE_T = SIZE_T()
    @JvmField var peakProcessMemoryUsed: SIZE_T = SIZE_T()
    @JvmField var peakJobMemoryUsed: SIZE_T = SIZE_T()
}
