package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class LinuxMcpSecretStoreImpl(private val ioDispatcher: CoroutineDispatcher) : McpSecretStore {

    private val secretService by lazy { Native.load("libsecret-1.so.0", LinuxSecretServiceApi::class.java) }
    private val glib by lazy { Native.load("libglib-2.0.so.0", LinuxGlibApi::class.java) }
    private val glibSymbols by lazy { NativeLibrary.getInstance("libglib-2.0.so.0") }
    private val gio by lazy { Native.load("libgio-2.0.so.0", LinuxGioApi::class.java) }
    private val unrefObject by lazy { NativeLibrary.getInstance("libgobject-2.0.so.0").getFunction("g_object_unref") }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun write(referenceId: String, value: ByteArray): Unit = access(referenceId) { attributes, cancellation ->
        if (value.size > maxSecretSize) throw McpSecretStoreException(IllegalArgumentException("MCP secret is too large"))
        Memory(maxOf(value.size, 1).toLong()).use { memory ->
            try {
                memory.write(0, value, 0, value.size)
                val secret = secretService.secret_value_new(
                    memory, NativeLong(value.size.toLong()), "application/octet-stream",
                ) ?: throw McpSecretStoreException()
                try {
                    val stored = withError { error ->
                        secretService.secret_service_store_sync(
                            null, null, attributes, null, "Heartbeat Lab MCP", secret, cancellation, error,
                        )
                    }
                    if (stored == 0) throw McpSecretStoreException()
                } finally {
                    secretService.secret_value_unref(secret)
                }
            } finally {
                memory.clear()
            }
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun read(referenceId: String): ByteArray? = access(referenceId) { attributes, cancellation ->
        val secret = withError { error ->
            secretService.secret_service_lookup_sync(null, null, attributes, cancellation, error)
        } ?: return@access null
        try {
            val length = NativeLongByReference()
            val bytes = secretService.secret_value_get(secret, length)
            val size = length.value.toLong()
            if (size == 0L) return@access ByteArray(0)
            if (bytes == null || size !in 1..maxSecretSize.toLong()) throw McpSecretStoreException()
            bytes.getByteArray(0, size.toInt())
        } finally {
            secretService.secret_value_unref(secret)
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun delete(referenceId: String): Unit = access(referenceId) { attributes, cancellation ->
        // clear_sync ignores locked items. Keep the ledger entry if a matching item could not be unlocked and deleted.
        val items = withError { error ->
            secretService.secret_service_search_sync(null, null, attributes, searchAll or searchUnlock, cancellation, error)
        } ?: return@access
        try {
            var node: Pointer? = items
            while (node != null) {
                val item = node.getPointer(0) ?: throw McpSecretStoreException()
                if (secretService.secret_item_get_locked(item) != 0) throw McpSecretStoreException()
                val deleted = withError { error -> secretService.secret_item_delete_sync(item, cancellation, error) }
                if (deleted == 0) throw McpSecretStoreException()
                node = node.getPointer(Native.POINTER_SIZE.toLong())
            }
        } finally {
            glib.g_list_free_full(items, unrefObject)
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    private suspend fun <T> access(referenceId: String, operation: (Pointer, Pointer) -> T): T =
        withContext(ioDispatcher) {
            try {
                val id = Uuid.parse(referenceId).toString()
                withNativeCancellation { cancellation ->
                    withAttributes(id) { attributes -> operation(attributes, cancellation) }
                }
            } catch (failure: IllegalArgumentException) {
                throw McpSecretStoreException(failure)
            } catch (_: UnsatisfiedLinkError) {
                throw McpSecretStoreException()
            }
        }

    private suspend fun <T> withNativeCancellation(operation: (Pointer) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val guard = Any()
            val cancellation = gio.g_cancellable_new() ?: throw McpSecretStoreException()
            var active = true
            continuation.invokeOnCancellation {
                synchronized(guard) {
                    if (active) gio.g_cancellable_cancel(cancellation)
                }
            }
            val result = try {
                runCatching { operation(cancellation) }
            } finally {
                synchronized(guard) {
                    active = false
                    unrefObject.invokeVoid(arrayOf(cancellation))
                }
            }
            continuation.resumeWith(result)
        }

    private inline fun <T> withError(operation: (PointerByReference) -> T): T {
        val error = PointerByReference()
        val result = operation(error)
        error.value?.let {
            glib.g_error_free(it)
            throw McpSecretStoreException()
        }
        return result
    }

    private inline fun <T> withAttributes(referenceId: String, operation: (Pointer) -> T): T {
        nativeString("application").use { applicationKey ->
            nativeString("io.github.aequicor.heartbeat.mcp").use { application ->
                nativeString("reference").use { referenceKey ->
                    nativeString(referenceId).use { reference ->
                        val attributes = glib.g_hash_table_new(
                            glibSymbols.getFunction("g_str_hash"), glibSymbols.getFunction("g_str_equal"),
                        ) ?: throw McpSecretStoreException()
                        try {
                            glib.g_hash_table_insert(attributes, applicationKey, application)
                            glib.g_hash_table_insert(attributes, referenceKey, reference)
                            return operation(attributes)
                        } finally {
                            glib.g_hash_table_unref(attributes)
                        }
                    }
                }
            }
        }
    }

    private fun nativeString(value: String): Memory {
        val bytes = Native.toByteArray(value, Charsets.UTF_8)
        return Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
    }

    private companion object {

        const val searchAll = 2
        const val searchUnlock = 4
        const val maxSecretSize = 64 * 1024
    }
}
