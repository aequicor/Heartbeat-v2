package io.github.aequicor.heartbeat.features.skillbuilder.data.view

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import java.nio.file.Files
import java.nio.file.Path

/** The 64-bit Windows SDK cfapi.h ABI. CF_CONNECTION_KEY is a single 64-bit value passed by value. */
@Suppress("FunctionNaming")
internal interface CloudFilesApi : Library {

    fun CfRegisterSyncRoot(path: WString, registration: Pointer, policies: Pointer, flags: Int): Int

    fun CfConnectSyncRoot(
        path: WString,
        callbacks: Pointer,
        context: Pointer?,
        flags: Int,
        key: LongByReference,
    ): Int

    fun CfExecute(info: Pointer, parameters: Pointer): Int

    fun CfCreatePlaceholders(
        directory: WString,
        entries: Pointer,
        count: Int,
        flags: Int,
        processed: IntByReference,
    ): Int

    fun CfDisconnectSyncRoot(key: Long): Int

    fun CfUnregisterSyncRoot(path: WString): Int

    fun CfGetSyncRootInfoByPath(path: WString, type: Int, info: Pointer, size: Int, returned: Pointer?): Int

    fun CfGetPlaceholderStateFromFindData(data: Pointer): Int

    companion object {

        fun load(): CloudFilesApi {
            check(Native.POINTER_SIZE == Long.SIZE_BYTES) { "Для CfAPI нужна 64-разрядная версия Heartbeat." }
            val dll = Path.of(System.getenv("SystemRoot"), "System32", "CldApi.dll")
            check(Files.isRegularFile(dll)) { "В этой версии Windows недоступен CfAPI (CldApi.dll)." }
            return try {
                Native.load(dll.toString(), CloudFilesApi::class.java)
            } catch (error: LinkageError) {
                throw IllegalStateException("Не удалось загрузить CfAPI в Windows.", error)
            }
        }
    }
}

private const val HexRadix = 16

internal fun Int.checkCloudResult(operation: String) {
    check(this >= 0) {
        "CfAPI · $operation (HRESULT 0x" + toUInt().toString(HexRadix).uppercase() +
            "). Проверьте доступ к временной папке на NTFS и службу Cloud Files."
    }
}
