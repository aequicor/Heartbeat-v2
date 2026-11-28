package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.platform.win32.WinNT.HANDLEByReference
import com.sun.jna.platform.win32.WinNT.PSID
import com.sun.jna.platform.win32.WinNT.TOKEN_QUERY
import com.sun.jna.ptr.IntByReference
import kotlin.Throws as Throwable

internal object WindowsChildToken {

    private const val tokenElevation = 20
    private const val tokenUiAccess = 26
    private const val tokenIsAppContainer = 29
    private const val tokenCapabilities = 30
    private const val tokenAppContainerSid = 31
    private const val errorInsufficientBuffer = 122

    @Throwable(WindowsIsolationException::class)
    fun verify(process: HANDLE, expectedSid: Pointer) {
        val security = Advapi32.INSTANCE
        val result = HANDLEByReference()
        if (!security.OpenProcessToken(process, TOKEN_QUERY, result)) {
            throw WindowsIsolationException("OpenProcessToken", Native.getLastError())
        }
        WindowsOwnedHandle(Kernel32.INSTANCE, result.value).use { token ->
            val api = WindowsProcessTokenApi.load()
            Memory(Int.SIZE_BYTES.toLong()).use { value ->
                if (information(api, token.value(), tokenIsAppContainer, value).getInt(0) == 0 ||
                    information(api, token.value(), tokenElevation, value).getInt(0) != 0 ||
                    information(api, token.value(), tokenUiAccess, value).getInt(0) != 0
                ) {
                    throw WindowsIsolationException("Verify child token flags", 0)
                }
            }
            sizedInformation(api, token.value(), tokenAppContainerSid).use { identity ->
                val sid = identity.getPointer(0)
                if (sid == null || !security.EqualSid(PSID(sid), PSID(expectedSid))) {
                    throw WindowsIsolationException("Verify child AppContainer SID", 0)
                }
            }
            sizedInformation(api, token.value(), tokenCapabilities).use { capabilities ->
                if (capabilities.getInt(0) != 0) throw WindowsIsolationException("Verify child capabilities", 0)
            }
        }
    }

    private fun sizedInformation(api: WindowsProcessTokenApi, token: HANDLE, type: Int): Memory {
        val written = IntByReference()
        val success = api.GetTokenInformation(token, type, null, 0, written)
        val error = Native.getLastError()
        if (success || error != errorInsufficientBuffer || written.value < Int.SIZE_BYTES) {
            throw WindowsIsolationException("Size child token information", error)
        }
        val buffer = Memory(written.value.toLong())
        try {
            return information(api, token, type, buffer)
        } catch (failure: WindowsIsolationException) {
            buffer.close()
            throw failure
        }
    }

    private fun information(api: WindowsProcessTokenApi, token: HANDLE, type: Int, buffer: Memory): Memory {
        if (!api.GetTokenInformation(token, type, buffer, buffer.size().toInt(), IntByReference())) {
            throw WindowsIsolationException("GetTokenInformation", Native.getLastError())
        }
        return buffer
    }
}
