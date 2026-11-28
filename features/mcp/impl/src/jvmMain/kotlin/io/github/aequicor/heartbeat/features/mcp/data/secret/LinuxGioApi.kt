package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Library
import com.sun.jna.Pointer

@Suppress("FunctionNaming") // GIO export names.
internal interface LinuxGioApi : Library {

    fun g_cancellable_new(): Pointer?

    fun g_cancellable_cancel(cancellable: Pointer)
}
