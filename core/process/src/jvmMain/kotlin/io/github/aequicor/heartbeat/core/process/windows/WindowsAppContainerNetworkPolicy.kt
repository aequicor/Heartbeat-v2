package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.WinNT.PSID
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import kotlin.Throws as Throwable

internal object WindowsAppContainerNetworkPolicy {

    @Throwable(WindowsIsolationException::class)
    fun verify(expected: Pointer, kernel: WindowsProcessApi) {
        val heap = kernel.GetProcessHeap() ?: throw WindowsIsolationException("GetProcessHeap", Native.getLastError())
        val count = IntByReference()
        val exemptions = PointerByReference()
        val status = try {
            WindowsFirewallApi.load().NetworkIsolationGetAppContainerConfig(count, exemptions)
        } catch (_: LinkageError) {
            throw WindowsIsolationException("Load AppContainer network policy", 0)
        }
        val entries = exemptions.value
        var exempt = false
        var valid = true
        try {
            if (status != 0) throw WindowsIsolationException("Read AppContainer loopback exemptions", status)
            if (count.value < 0 || (count.value != 0 && entries == null)) {
                throw WindowsIsolationException("Verify AppContainer loopback exemptions", 0)
            }
            if (entries != null) {
                val stride = Native.POINTER_SIZE * 2L
                for (index in 0 until count.value) {
                    val sid = entries.getPointer(stride * index)
                    if (sid == null) {
                        valid = false
                    } else {
                        exempt = Advapi32.INSTANCE.EqualSid(PSID(sid), PSID(expected)) || exempt
                    }
                }
            }
        } finally {
            if (entries != null) {
                val stride = Native.POINTER_SIZE * 2L
                for (index in 0 until count.value) {
                    entries.getPointer(stride * index)?.let { kernel.HeapFree(heap, 0, it) }
                }
                kernel.HeapFree(heap, 0, entries)
            }
        }
        if (exempt || !valid) throw WindowsIsolationException("Verify AppContainer loopback exemptions", 0)
    }
}
