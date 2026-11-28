package io.github.aequicor.heartbeat.core.process.windows

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import kotlin.Throws as Throwable

internal class WindowsAuthenticode(private val fileApi: WindowsArtifactFileApi) {

    private val api = WindowsTrustApi.load()

    @Throwable(WindowsIsolationException::class)
    fun verify(path: String, file: HANDLE): WindowsArtifactSignature {
        rewind(file)
        val subject = WindowsTrustFileInfo().apply {
            byteSize = size()
            this.path = WString(path)
            this.file = file
        }
        val embedded = verifyTrust(fileChoice, subject)
        if (embedded == 0) return WindowsArtifactSignature.Embedded
        if (embedded != trustNoSignature || hasCertificateTable(file)) {
            throw WindowsIsolationException("Verify embedded Authenticode signature", embedded)
        }
        if (verifyCatalog(path, file, "SHA256") || verifyCatalog(path, file, "SHA1")) {
            return WindowsArtifactSignature.Catalog
        }
        return WindowsArtifactSignature.Unsigned
    }

    private fun verifyCatalog(path: String, file: HANDLE, algorithm: String): Boolean {
        val acquired = PointerByReference()
        if (!api.CryptCATAdminAcquireContext2(acquired, null, WString(algorithm), null, 0)) {
            throw WindowsIsolationException("Open Authenticode catalog context", Native.getLastError())
        }
        val context = acquired.value
        try {
            val length = IntByReference()
            rewind(file)
            if (!api.CryptCATAdminCalcHashFromFileHandle2(context, file, length, null, 0) || length.value !in 1..64) {
                throw WindowsIsolationException("Size Authenticode catalog hash", Native.getLastError())
            }
            return Memory(length.value.toLong()).use { hash ->
                rewind(file)
                if (!api.CryptCATAdminCalcHashFromFileHandle2(context, file, length, hash, 0) || hash.size() != length.value.toLong()) {
                    throw WindowsIsolationException("Calculate Authenticode catalog hash", Native.getLastError())
                }
                verifyCatalogMember(path, file, context, hash)
            }
        } finally {
            api.CryptCATAdminReleaseContext(context, 0)
        }
    }

    private fun verifyCatalogMember(path: String, file: HANDLE, context: Pointer, hash: Memory): Boolean {
        Native.setLastError(0)
        val catalog = api.CryptCATAdminEnumCatalogFromHash(context, hash, hash.size().toInt(), 0, null)
        if (catalog == null) {
            val error = Native.getLastError()
            if (error == 0 || error == errorNotFound || error == cryptNotFound) return false
            throw WindowsIsolationException("Find Authenticode catalog", error)
        }
        try {
            return Memory(4 + 260 * 2L).use { info ->
                info.clear()
                info.setInt(0, info.size().toInt())
                if (!api.CryptCATCatalogInfoFromContext(catalog, info, 0)) {
                    throw WindowsIsolationException("Read Authenticode catalog path", Native.getLastError())
                }
                val subject = WindowsTrustCatalogInfo().apply {
                    byteSize = size()
                    catalogPath = WString(info.getWideString(4))
                    memberTag = WString(hash.getByteArray(0, hash.size().toInt()).toHexString(HexFormat.UpperCase))
                    memberPath = WString(path)
                    this.file = file
                    this.hash = hash
                    hashSize = hash.size().toInt()
                    adminContext = context
                }
                rewind(file)
                val status = verifyTrust(catalogChoice, subject)
                if (status != 0) throw WindowsIsolationException("Verify Authenticode catalog signature", status)
                true
            }
        } finally {
            api.CryptCATAdminReleaseCatalogContext(context, catalog, 0)
        }
    }

    private fun verifyTrust(choice: Int, subject: Structure): Int {
        subject.write()
        val action = GUID("{00AAC56B-CD44-11D0-8CC2-00C04FC295EE}")
        val data = WindowsTrustData().apply {
            byteSize = size()
            uiChoice = uiNone
            revocationChecks = revokeWholeChain
            unionChoice = choice
            this.subject = subject.pointer
            stateAction = verifyState
            providerFlags = cacheOnly or disableMd2Md4 or checkChainExceptRoot
        }
        try {
            return api.WinVerifyTrust(null, action, data)
        } finally {
            data.stateAction = closeState
            api.WinVerifyTrust(null, action, data)
            java.lang.ref.Reference.reachabilityFence(subject)
        }
    }

    private fun hasCertificateTable(file: HANDLE): Boolean = synchronized(imageHelpLock) {
        rewind(file)
        val count = IntByReference()
        if (!WindowsImageHelpApi.load().ImageEnumerateCertificates(file, 0xff, count, null, 0)) {
            throw WindowsIsolationException("Read PE certificate table", Native.getLastError())
        }
        count.value != 0
    }

    @Throwable(WindowsIsolationException::class)
    fun rewind(file: HANDLE) {
        if (fileApi.SetFilePointer(file, 0, null, 0) != 0) {
            throw WindowsIsolationException("Rewind launch artifact file", Native.getLastError())
        }
    }

    private companion object {

        val trustNoSignature = 0x800b0100u.toInt()
        val cryptNotFound = 0x80092004u.toInt()
        const val errorNotFound = 1168
        const val fileChoice = 1
        const val catalogChoice = 2
        const val uiNone = 2
        const val revokeWholeChain = 1
        const val verifyState = 1
        const val closeState = 2
        const val checkChainExceptRoot = 0x80
        const val cacheOnly = 0x1000
        const val disableMd2Md4 = 0x2000
        val imageHelpLock = Any()
    }
}
