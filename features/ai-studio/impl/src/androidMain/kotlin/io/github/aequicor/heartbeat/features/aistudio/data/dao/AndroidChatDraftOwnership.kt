package io.github.aequicor.heartbeat.features.aistudio.data.dao

import app.cash.sqldelight.db.QueryResult
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import kotlin.uuid.Uuid

/** Keeps a process-wide lock so another process can recognize interrupted draft writes. */
internal class AndroidChatDraftOwnership(private val connection: DatabaseConnection) : ChatDraftOwnership {

    private val directory: File? by lazy {
        val path = connection.driver.executeQuery(null, "PRAGMA database_list", { cursor ->
            var main: String? = null
            while (cursor.next().value) {
                if (cursor.getString(1) == "main") {
                    main = cursor.getString(2)
                    break
                }
            }
            QueryResult.Value(main)
        }, 0).value
        try {
            path?.takeIf(String::isNotEmpty)?.let { database ->
                File(File(database).canonicalPath + ".chat-draft-owners")
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    override fun claim(): Uuid? {
        val directory = directory ?: return null
        return try {
            synchronized(owners) {
                owners[directory]?.id ?: lockOwner(directory).also { owners[directory] = it }.id
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    override fun ended(owner: Uuid): Boolean {
        val directory = directory ?: return false
        if (synchronized(owners) { owners[directory]?.id == owner }) return false
        return try {
            val file = File(directory, owner.toString())
            if (!file.isFile) return false
            RandomAccessFile(file, "rw").use { handle ->
                handle.channel.tryLock()?.use { true } ?: false
            }
        } catch (_: OverlappingFileLockException) {
            false
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private data class LockedOwner(val id: Uuid, val handle: RandomAccessFile, val lock: FileLock)

    private companion object {

        val owners = mutableMapOf<File, LockedOwner>()

        fun lockOwner(directory: File): LockedOwner {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Could not create draft owner directory")
            }
            val id = Uuid.random()
            val file = File(directory, id.toString())
            if (!file.createNewFile()) throw IOException("Draft owner already exists")
            val handle = RandomAccessFile(file, "rw")
            return try {
                LockedOwner(id, handle, handle.channel.lock())
            } catch (failure: Exception) {
                runCatching { handle.close() }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
        }
    }
}
