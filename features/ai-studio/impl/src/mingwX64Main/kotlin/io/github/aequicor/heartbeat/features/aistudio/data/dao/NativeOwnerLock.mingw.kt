@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.aequicor.heartbeat.features.aistudio.data.dao

import platform.windows.CREATE_NEW
import platform.windows.CloseHandle
import platform.windows.CreateDirectoryW
import platform.windows.CreateFileW
import platform.windows.FILE_ATTRIBUTE_NORMAL
import platform.windows.GENERIC_WRITE
import platform.windows.HANDLE
import platform.windows.INVALID_HANDLE_VALUE
import platform.windows.OPEN_EXISTING
import kotlin.uuid.Uuid

internal actual fun createNativeOwnerLock(database: String, owner: Uuid): NativeOwnerLock? {
    CreateDirectoryW(ownerDirectory(database), null)
    val handle = CreateFileW(ownerPath(database, owner), GENERIC_WRITE.toUInt(), 0u, null, CREATE_NEW.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)
    return if (handle == INVALID_HANDLE_VALUE || handle == null) null else WindowsOwnerLock(handle)
}

internal actual fun nativeOwnerEnded(database: String, owner: Uuid): Boolean {
    val handle = CreateFileW(ownerPath(database, owner), GENERIC_WRITE.toUInt(), 0u, null, OPEN_EXISTING.toUInt(), FILE_ATTRIBUTE_NORMAL.toUInt(), null)
    if (handle == INVALID_HANDLE_VALUE || handle == null) return false
    CloseHandle(handle)
    return true
}

private fun ownerDirectory(database: String): String = "$database.chat-draft-owners"

private fun ownerPath(database: String, owner: Uuid): String = "${ownerDirectory(database)}\\$owner"

private class WindowsOwnerLock(private val handle: HANDLE) : NativeOwnerLock {

    override fun release() {
        CloseHandle(handle)
    }
}
