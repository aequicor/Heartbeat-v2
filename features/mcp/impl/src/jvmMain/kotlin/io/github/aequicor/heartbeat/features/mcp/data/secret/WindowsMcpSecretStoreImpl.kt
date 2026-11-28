package io.github.aequicor.heartbeat.features.mcp.data.secret

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import io.github.aequicor.heartbeat.features.mcp.data.exception.McpSecretStoreException
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

internal class WindowsMcpSecretStoreImpl(private val ioDispatcher: CoroutineDispatcher) : McpSecretStore {

    private val api: WindowsCredentialApi by lazy { loadCredentialApi() }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun write(referenceId: String, value: ByteArray): Unit = withContext(ioDispatcher) {
        val target = targetName(referenceId)
        if (value.size > maxSecretSize) throw McpSecretStoreException(IllegalArgumentException("MCP secret is too large"))
        val firstSize = minOf(value.size, firstPartSize)
        val first = ByteBuffer.allocate(Int.SIZE_BYTES + firstSize).putInt(value.size).put(value, 0, firstSize).array()
        // Write the size first so orphan recovery knows how many parts to delete after an interrupted write.
        try {
            writeEntry(target, first, 0, first.size)
        } finally {
            first.fill(0)
        }
        forEachAdditionalPart(value.size) { part, offset, size ->
            writeEntry("$target/$part", value, offset, size)
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun read(referenceId: String): ByteArray? = withContext(ioDispatcher) {
        val target = targetName(referenceId)
        val first = readEntry(target) ?: return@withContext null
        try {
            val size = secretSize(first)
            val value = ByteArray(size)
            try {
                first.copyInto(value, startIndex = Int.SIZE_BYTES)
                forEachAdditionalPart(size) { part, offset, expectedSize ->
                    val entry = readEntry("$target/$part") ?: invalidCredential()
                    try {
                        if (entry.size != expectedSize) invalidCredential()
                        entry.copyInto(value, offset)
                    } finally {
                        entry.fill(0)
                    }
                }
                value
            } catch (failure: McpSecretStoreException) {
                value.fill(0)
                throw failure
            }
        } finally {
            first.fill(0)
        }
    }

    @Throwable(McpSecretStoreException::class, CancellationException::class)
    override suspend fun delete(referenceId: String): Unit = withContext(ioDispatcher) {
        val target = targetName(referenceId)
        val first = readEntry(target) ?: return@withContext
        try {
            forEachAdditionalPart(secretSize(first)) { part, _, _ -> deleteEntry("$target/$part") }
            // Keep the first part until the rest are gone so cleanup can be safely retried.
            deleteEntry(target)
        } finally {
            first.fill(0)
        }
    }

    private fun targetName(referenceId: String): String {
        val id = try {
            Uuid.parse(referenceId)
        } catch (_: IllegalArgumentException) {
            invalidCredential()
        }
        return "HeartbeatLab/MCP/$id"
    }

    private fun secretSize(first: ByteArray): Int {
        if (first.size < Int.SIZE_BYTES) invalidCredential()
        val size = ByteBuffer.wrap(first).int
        if (size !in 0..maxSecretSize || first.size != Int.SIZE_BYTES + minOf(size, firstPartSize)) {
            invalidCredential()
        }
        return size
    }

    private inline fun forEachAdditionalPart(totalSize: Int, action: (part: Int, offset: Int, size: Int) -> Unit) {
        var offset = firstPartSize
        var part = 1
        while (offset < totalSize) {
            val size = minOf(totalSize - offset, blobLimit)
            action(part, offset, size)
            offset += size
            part++
        }
    }

    private fun writeEntry(target: String, bytes: ByteArray, offset: Int, size: Int) {
        Memory(size.toLong()).use { memory ->
            try {
                memory.write(0, bytes, offset, size)
                val credential = WindowsCredential().apply {
                    type = genericCredential
                    targetName = WString(target)
                    userName = WString("Heartbeat Lab")
                    persist = persistLocalMachine
                    blobSize = size
                    blob = memory
                }
                if (!api.CredWriteW(credential, 0)) throw credentialFailure(Native.getLastError())
            } finally {
                memory.clear()
            }
        }
    }

    private fun readEntry(target: String): ByteArray? {
        val result = PointerByReference()
        if (!api.CredReadW(WString(target), genericCredential, 0, result)) {
            val errorCode = Native.getLastError()
            if (errorCode == errorNotFound) return null
            throw credentialFailure(errorCode)
        }
        val pointer = result.value ?: invalidCredential()
        try {
            val credential = WindowsCredential(pointer).apply { read() }
            val blob = credential.blob ?: invalidCredential()
            if (credential.blobSize !in 1..blobLimit) invalidCredential()
            return blob.getByteArray(0, credential.blobSize)
        } finally {
            api.CredFree(pointer)
        }
    }

    private fun deleteEntry(target: String) {
        if (!api.CredDeleteW(WString(target), genericCredential, 0)) {
            val errorCode = Native.getLastError()
            if (errorCode != errorNotFound) throw credentialFailure(errorCode)
        }
    }

    private fun loadCredentialApi(): WindowsCredentialApi = try {
        Native.load("Advapi32", WindowsCredentialApi::class.java)
    } catch (_: UnsatisfiedLinkError) {
        throw McpSecretStoreException()
    }

    private fun credentialFailure(errorCode: Int): McpSecretStoreException =
        McpSecretStoreException(IllegalStateException("Windows Credential Manager error $errorCode"))

    private fun invalidCredential(): Nothing =
        throw McpSecretStoreException(IllegalStateException("Invalid MCP credential entry"))

    private companion object {

        const val genericCredential = 1
        const val persistLocalMachine = 2
        const val errorNotFound = 1168
        const val blobLimit = 2560
        const val firstPartSize = blobLimit - Int.SIZE_BYTES
        const val maxSecretSize = 64 * 1024
    }
}
