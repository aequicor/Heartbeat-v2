package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

@Suppress("FunctionNaming")
internal interface WindowsTrustApi : StdCallLibrary {

    fun WinVerifyTrust(window: Pointer?, action: GUID, data: WindowsTrustData): Int

    fun CryptCATAdminAcquireContext2(
        context: PointerByReference, subsystem: GUID?, algorithm: WString, policy: Pointer?, flags: Int,
    ): Boolean

    fun CryptCATAdminCalcHashFromFileHandle2(
        context: Pointer, file: HANDLE, length: IntByReference, hash: Pointer?, flags: Int,
    ): Boolean

    fun CryptCATAdminEnumCatalogFromHash(context: Pointer, hash: Pointer, length: Int, flags: Int, previous: Pointer?): Pointer?

    fun CryptCATCatalogInfoFromContext(catalog: Pointer, info: Pointer, flags: Int): Boolean

    fun CryptCATAdminReleaseCatalogContext(context: Pointer, catalog: Pointer, flags: Int): Boolean

    fun CryptCATAdminReleaseContext(context: Pointer, flags: Int): Boolean

    companion object {

        fun load(): WindowsTrustApi = Native.load("wintrust", WindowsTrustApi::class.java)
    }
}
