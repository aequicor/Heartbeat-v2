package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase.SECURITY_ATTRIBUTES
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT.HANDLEByReference
import com.sun.jna.platform.win32.WinNT.PSID
import com.sun.jna.platform.win32.WinNT.TOKEN_QUERY
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.nio.file.Path
import kotlin.Throws as Throwable

internal object WindowsPrivateArtifactDirectory {

    private const val persistentAcls = 0x8

    @Throwable(WindowsIsolationException::class)
    fun create(path: Path, profile: WindowsAppContainerProfile, executableFiles: Boolean = true) {
        val kernel = Kernel32.INSTANCE
        val root = checkNotNull(path.root)
        val volumeFlags = IntByReference()
        if (!kernel.GetVolumeInformation(root.toString(), null, 0, null, null, volumeFlags, null, 0) ||
            volumeFlags.value and persistentAcls == 0
        ) {
            throw WindowsIsolationException("Verify persistent artifact ACL support", Native.getLastError())
        }
        val owner = currentUserSid(kernel)
        val container = profile.withSid { Advapi32Util.convertSidToStringSid(PSID(it)) }
        val access = if (executableFiles) "(A;OICI;GRGX;;;$container)" else "(A;CI;GRGX;;;$container)(A;OIIO;GR;;;$container)"
        val sddl = "D:P(A;OICI;FA;;;SY)(A;OICI;FA;;;$owner)(A;OICI;RC;;;OW)$access"
        val descriptor = PointerByReference()
        if (!WindowsFileSecurityApi.load().ConvertStringSecurityDescriptorToSecurityDescriptorW(WString(sddl), 1, descriptor, null)) {
            throw WindowsIsolationException("Build private artifact DACL", Native.getLastError())
        }
        try {
            val attributes = SECURITY_ATTRIBUTES().apply {
                dwLength = DWORD(size().toLong())
                lpSecurityDescriptor = descriptor.value
            }
            if (!kernel.CreateDirectory(path.toString(), attributes)) {
                throw WindowsIsolationException("Create private artifact directory", Native.getLastError())
            }
        } finally {
            kernel.LocalFree(descriptor.value)
        }
    }

    private fun currentUserSid(kernel: Kernel32): String {
        val token = HANDLEByReference()
        if (!Advapi32.INSTANCE.OpenProcessToken(kernel.GetCurrentProcess(), TOKEN_QUERY, token)) {
            throw WindowsIsolationException("Open artifact owner token", Native.getLastError())
        }
        return WindowsOwnedHandle(kernel, token.value).use { Advapi32Util.getTokenAccount(it.value()).sidString }
    }
}
