package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Library
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference

@Suppress("FunctionNaming") // Security.framework export names.
internal interface MacKeychainApi : Library {

    fun SecItemAdd(attributes: Pointer, result: PointerByReference?): Int

    fun SecItemCopyMatching(query: Pointer, result: PointerByReference): Int

    fun SecItemDelete(query: Pointer): Int
}
