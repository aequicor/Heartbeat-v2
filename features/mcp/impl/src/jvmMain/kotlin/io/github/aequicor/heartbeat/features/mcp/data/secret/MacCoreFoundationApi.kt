package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Library
import com.sun.jna.NativeLong
import com.sun.jna.Pointer

@Suppress("FunctionNaming") // CoreFoundation export names.
internal interface MacCoreFoundationApi : Library {

    fun CFDictionaryCreateMutable(allocator: Pointer?, capacity: NativeLong, keys: Pointer, values: Pointer): Pointer?

    fun CFDictionarySetValue(dictionary: Pointer, key: Pointer, value: Pointer)

    fun CFStringCreateWithCString(allocator: Pointer?, value: String, encoding: Int): Pointer?

    fun CFDataCreate(allocator: Pointer?, bytes: Pointer, length: NativeLong): Pointer?

    fun CFDataGetLength(data: Pointer): NativeLong

    fun CFDataGetBytePtr(data: Pointer): Pointer?

    fun CFGetTypeID(value: Pointer): NativeLong

    fun CFDataGetTypeID(): NativeLong

    fun CFRelease(value: Pointer)
}
