package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming") // Win32 export names are fixed.
internal interface WindowsCredentialApi : StdCallLibrary {

    fun CredWriteW(credential: WindowsCredential, flags: Int): Boolean

    fun CredReadW(target: WString, type: Int, flags: Int, credential: PointerByReference): Boolean

    fun CredDeleteW(target: WString, type: Int, flags: Int): Boolean

    fun CredFree(credential: Pointer)
}
