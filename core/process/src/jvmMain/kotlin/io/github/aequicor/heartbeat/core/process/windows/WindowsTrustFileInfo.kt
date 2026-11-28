package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.WinNT.HANDLE

@Structure.FieldOrder("byteSize", "path", "file", "knownSubject")
internal class WindowsTrustFileInfo : Structure() {

    @JvmField var byteSize: Int = 0

    @JvmField var path: WString? = null

    @JvmField var file: HANDLE? = null

    @JvmField var knownSubject: Pointer? = null
}
