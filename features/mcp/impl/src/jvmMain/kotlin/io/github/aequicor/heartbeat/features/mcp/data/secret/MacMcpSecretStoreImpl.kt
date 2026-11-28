package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class MacMcpSecretStoreImpl(private val ioDispatcher: CoroutineDispatcher) : McpSecretStore {

    private val security by lazy { Native.load(securityPath, MacKeychainApi::class.java) }
    private val securitySymbols by lazy { NativeLibrary.getInstance(securityPath) }
    private val foundation by lazy { Native.load(foundationPath, MacCoreFoundationApi::class.java) }
    private val foundationSymbols by lazy { NativeLibrary.getInstance(foundationPath) }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun write(referenceId: String, value: ByteArray): Unit = access(referenceId) { query ->
        if (value.size > maxSecretSize) throw McpSecretStoreException(IllegalArgumentException("MCP secret is too large"))
        Memory(maxOf(value.size, 1).toLong()).use { memory ->
            try {
                memory.write(0, value, 0, value.size)
                val data = foundation.CFDataCreate(null, memory, NativeLong(value.size.toLong())) ?: invalidResult()
                try {
                    set(query, "kSecValueData", data)
                    checkStatus(security.SecItemAdd(query, null))
                } finally {
                    foundation.CFRelease(data)
                }
            } finally {
                memory.clear()
            }
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun read(referenceId: String): ByteArray? = access(referenceId) { query ->
        set(query, "kSecReturnData", foundationSymbols.getGlobalVariableAddress("kCFBooleanTrue").getPointer(0))
        set(query, "kSecMatchLimit", securityConstant("kSecMatchLimitOne"))
        val result = PointerByReference()
        val status = security.SecItemCopyMatching(query, result)
        if (status == itemNotFound) return@access null
        checkStatus(status)
        val data = result.value ?: invalidResult()
        try {
            if (foundation.CFGetTypeID(data) != foundation.CFDataGetTypeID()) invalidResult()
            val length = foundation.CFDataGetLength(data).toLong()
            if (length !in 0..maxSecretSize.toLong()) invalidResult()
            if (length == 0L) return@access ByteArray(0)
            val bytes = foundation.CFDataGetBytePtr(data) ?: invalidResult()
            bytes.getByteArray(0, length.toInt())
        } finally {
            foundation.CFRelease(data)
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun delete(referenceId: String): Unit = access(referenceId) { query ->
        val status = security.SecItemDelete(query)
        if (status != itemNotFound) checkStatus(status)
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    private suspend fun <T> access(referenceId: String, operation: (Pointer) -> T): T = withContext(ioDispatcher) {
        try {
            val account = Uuid.parse(referenceId).toString()
            val keys = foundationSymbols.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks")
            val values = foundationSymbols.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks")
            val query = foundation.CFDictionaryCreateMutable(null, NativeLong(0), keys, values) ?: invalidResult()
            try {
                set(query, "kSecClass", securityConstant("kSecClassGenericPassword"))
                setString(query, "kSecAttrService", "io.github.aequicor.heartbeat.mcp")
                setString(query, "kSecAttrAccount", account)
                operation(query)
            } finally {
                foundation.CFRelease(query)
            }
        } catch (failure: IllegalArgumentException) {
            throw McpSecretStoreException(failure)
        } catch (_: UnsatisfiedLinkError) {
            throw McpSecretStoreException()
        }
    }

    private fun setString(query: Pointer, key: String, value: String) {
        val string = foundation.CFStringCreateWithCString(null, value, utf8Encoding) ?: invalidResult()
        try {
            set(query, key, string)
        } finally {
            foundation.CFRelease(string)
        }
    }

    private fun set(query: Pointer, key: String, value: Pointer) =
        foundation.CFDictionarySetValue(query, securityConstant(key), value)

    private fun securityConstant(name: String): Pointer =
        securitySymbols.getGlobalVariableAddress(name).getPointer(0) ?: invalidResult()

    private fun checkStatus(status: Int) {
        if (status != 0) throw McpSecretStoreException(IllegalStateException("macOS Keychain status $status"))
    }

    private fun invalidResult(): Nothing =
        throw McpSecretStoreException(IllegalStateException("Invalid macOS Keychain result"))

    private companion object {

        const val securityPath = "/System/Library/Frameworks/Security.framework/Security"
        const val foundationPath = "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation"
        const val utf8Encoding = 0x08000100
        const val itemNotFound = -25300
        const val maxSecretSize = 64 * 1024
    }
}
