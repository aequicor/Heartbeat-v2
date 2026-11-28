package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString

@Structure.FieldOrder(
    "flags", "type", "targetName", "comment", "lastWrittenLow", "lastWrittenHigh", "blobSize", "blob",
    "persist", "attributeCount", "attributes", "targetAlias", "userName",
)
internal class WindowsCredential(pointer: Pointer? = null) : Structure(pointer) {

    @JvmField var flags: Int = 0
    @JvmField var type: Int = 0
    @JvmField var targetName: WString? = null
    @JvmField var comment: WString? = null
    @JvmField var lastWrittenLow: Int = 0
    @JvmField var lastWrittenHigh: Int = 0
    @JvmField var blobSize: Int = 0
    @JvmField var blob: Pointer? = null
    @JvmField var persist: Int = 0
    @JvmField var attributeCount: Int = 0
    @JvmField var attributes: Pointer? = null
    @JvmField var targetAlias: WString? = null
    @JvmField var userName: WString? = null
}
