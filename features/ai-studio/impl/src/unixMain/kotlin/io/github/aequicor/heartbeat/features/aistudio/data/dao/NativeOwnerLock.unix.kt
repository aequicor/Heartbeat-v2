@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.aequicor.heartbeat.features.aistudio.data.dao

import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.F_SETLK
import platform.posix.F_WRLCK
import platform.posix.O_CREAT
import platform.posix.O_EXCL
import platform.posix.O_RDWR
import platform.posix.SEEK_SET
import platform.posix.close
import platform.posix.fcntl
import platform.posix.flock
import platform.posix.mkdir
import platform.posix.open
import kotlin.uuid.Uuid

internal actual fun createNativeOwnerLock(database: String, owner: Uuid): NativeOwnerLock? {
    mkdir(ownerDirectory(database), OwnerDirectoryPermissions.convert())
    val descriptor = open(ownerPath(database, owner), O_CREAT or O_EXCL or O_RDWR, OwnerFilePermissions)
    if (descriptor < 0) return null
    if (!lock(descriptor)) {
        close(descriptor)
        return null
    }
    return PosixOwnerLock(descriptor)
}

internal actual fun nativeOwnerEnded(database: String, owner: Uuid): Boolean {
    val descriptor = open(ownerPath(database, owner), O_RDWR)
    if (descriptor < 0) return false
    return try {
        lock(descriptor)
    } finally {
        close(descriptor)
    }
}

private fun ownerDirectory(database: String): String = "$database.chat-draft-owners"

private fun ownerPath(database: String, owner: Uuid): String = "${ownerDirectory(database)}/$owner"

private const val OwnerDirectoryPermissions = 448 // 0700
private const val OwnerFilePermissions = 384 // 0600

private fun lock(descriptor: Int): Boolean = memScoped {
    val request = alloc<flock>()
    request.l_type = F_WRLCK.convert()
    request.l_whence = SEEK_SET.convert()
    request.l_start = 0
    request.l_len = 0
    fcntl(descriptor, F_SETLK, request.ptr) == 0
}

private class PosixOwnerLock(private val descriptor: Int) : NativeOwnerLock {

    override fun release() {
        close(descriptor)
    }
}
