package io.github.aequicor.heartbeat.features.aistudio.data.dao

import app.cash.sqldelight.db.QueryResult
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalAtomicApi::class)
internal class NativeChatDraftOwnership(private val connection: DatabaseConnection) : ChatDraftOwnership {

    private val database: String? by lazy {
        connection.driver.executeQuery(null, "PRAGMA database_list", { cursor ->
            var main: String? = null
            while (cursor.next().value) {
                if (cursor.getString(1) == "main") {
                    main = cursor.getString(2)
                    break
                }
            }
            QueryResult.Value(main?.takeIf(String::isNotEmpty))
        }, 0).value
    }

    override fun claim(): Uuid? {
        val path = database ?: return null
        owners.load()[path]?.let { return it.id }
        val id = Uuid.random()
        val lock = createNativeOwnerLock(path, id) ?: return null
        while (true) {
            val current = owners.load()
            val existing = current[path]
            if (existing != null) {
                lock.release()
                return existing.id
            }
            if (owners.compareAndSet(current, current + (path to Owner(id, lock)))) return id
        }
    }

    override fun ended(owner: Uuid): Boolean {
        val path = database ?: return false
        if (owners.load().values.any { it.id == owner }) return false
        return nativeOwnerEnded(path, owner)
    }

    private data class Owner(val id: Uuid, val lock: NativeOwnerLock)

    private companion object {

        val owners = AtomicReference<Map<String, Owner>>(emptyMap())
    }
}
