package io.github.aequicor.heartbeat.features.aistudio.data.dao

import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

internal class NativeOwnerLockTest {

    @Test
    fun releasedOwnerCanBeRecoveredWhileUnknownOwnerCannot() {
        val root = "heartbeat-owner-${Uuid.random()}".toPath()
        FileSystem.SYSTEM.createDirectories(root)
        val database = (root / "history.db").toString()
        val owner = Uuid.random()
        val lock = assertNotNull(createNativeOwnerLock(database, owner))
        try {
            assertNull(createNativeOwnerLock(database, owner))
            assertFalse(nativeOwnerEnded(database, Uuid.random()))
        } finally {
            lock.release()
        }
        assertTrue(nativeOwnerEnded(database, owner))
        FileSystem.SYSTEM.delete("$database.chat-draft-owners/$owner".toPath())
        FileSystem.SYSTEM.delete("$database.chat-draft-owners".toPath())
        FileSystem.SYSTEM.delete(root)
    }
}
