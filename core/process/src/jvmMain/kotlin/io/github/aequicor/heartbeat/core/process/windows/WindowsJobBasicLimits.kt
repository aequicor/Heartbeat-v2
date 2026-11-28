package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Structure
import com.sun.jna.platform.win32.BaseTSD.SIZE_T
import com.sun.jna.platform.win32.BaseTSD.ULONG_PTR

@Structure.FieldOrder(
    "perProcessUserTimeLimit", "perJobUserTimeLimit", "limitFlags", "minimumWorkingSetSize",
    "maximumWorkingSetSize", "activeProcessLimit", "affinity", "priorityClass", "schedulingClass",
)
internal class WindowsJobBasicLimits : Structure() {

    @JvmField var perProcessUserTimeLimit: Long = 0
    @JvmField var perJobUserTimeLimit: Long = 0
    @JvmField var limitFlags: Int = 0
    @JvmField var minimumWorkingSetSize: SIZE_T = SIZE_T()
    @JvmField var maximumWorkingSetSize: SIZE_T = SIZE_T()
    @JvmField var activeProcessLimit: Int = 0
    @JvmField var affinity: ULONG_PTR = ULONG_PTR()
    @JvmField var priorityClass: Int = 0
    @JvmField var schedulingClass: Int = 0
}
