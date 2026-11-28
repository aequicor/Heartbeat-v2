package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Library
import com.sun.jna.Pointer

@Suppress("FunctionNaming") // GLib export names.
internal interface LinuxGlibApi : Library {

    fun g_hash_table_new(hash: Pointer, equality: Pointer): Pointer?

    fun g_hash_table_insert(table: Pointer, key: Pointer, value: Pointer): Int

    fun g_hash_table_unref(table: Pointer)

    fun g_error_free(error: Pointer)

    fun g_list_free_full(list: Pointer, destroy: Pointer)
}
