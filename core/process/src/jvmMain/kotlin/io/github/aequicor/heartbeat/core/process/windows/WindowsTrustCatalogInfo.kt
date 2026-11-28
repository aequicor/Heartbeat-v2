package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.WinNT.HANDLE

@Structure.FieldOrder(
    "byteSize", "catalogVersion", "catalogPath", "memberTag", "memberPath", "file", "hash", "hashSize",
    "catalogContext", "adminContext",
)
internal class WindowsTrustCatalogInfo : Structure() {

    @JvmField var byteSize: Int = 0

    @JvmField var catalogVersion: Int = 0

    @JvmField var catalogPath: WString? = null

    @JvmField var memberTag: WString? = null

    @JvmField var memberPath: WString? = null

    @JvmField var file: HANDLE? = null

    @JvmField var hash: Pointer? = null

    @JvmField var hashSize: Int = 0

    @JvmField var catalogContext: Pointer? = null

    @JvmField var adminContext: Pointer? = null
}
