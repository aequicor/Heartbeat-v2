package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Library
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference

@Suppress("FunctionNaming", "LongParameterList") // libsecret export names and signatures.
internal interface LinuxSecretServiceApi : Library {

    fun secret_value_new(bytes: Pointer, length: NativeLong, contentType: String): Pointer?

    fun secret_value_get(value: Pointer, length: NativeLongByReference): Pointer?

    fun secret_value_unref(value: Pointer)

    fun secret_service_store_sync(
        service: Pointer?,
        schema: Pointer?,
        attributes: Pointer,
        collection: String?,
        label: String,
        value: Pointer,
        cancellable: Pointer,
        error: PointerByReference,
    ): Int

    fun secret_service_lookup_sync(
        service: Pointer?,
        schema: Pointer?,
        attributes: Pointer,
        cancellable: Pointer,
        error: PointerByReference,
    ): Pointer?

    fun secret_service_search_sync(
        service: Pointer?,
        schema: Pointer?,
        attributes: Pointer,
        flags: Int,
        cancellable: Pointer,
        error: PointerByReference,
    ): Pointer?

    fun secret_item_get_locked(item: Pointer): Int

    fun secret_item_delete_sync(item: Pointer, cancellable: Pointer, error: PointerByReference): Int
}
