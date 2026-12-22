package io.github.aequicor.heartbeat.core.database

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.ConnectionManager.Transaction
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties
import java.util.concurrent.locks.ReentrantLock

/**
 * JDBC SQLite driver that serializes every statement and transaction on one shared connection.
 *
 * SQLDelight's file-backed `JdbcSqliteDriver` opens a separate connection per thread. Concurrent
 * read-then-write transactions from those connections collide on SQLite's file lock and fail with
 * `SQLITE_BUSY` after a short timeout. The application shares one database across many coroutines,
 * so this driver keeps one connection and lets a single caller use it at a time.
 */
internal class SerializedSqliteDriver(
    url: String,
    properties: Properties,
) : JdbcDriver() {

    private val lock = ReentrantLock()

    private val connection: Connection = DriverManager.getConnection(url, properties)

    private val listeners = linkedMapOf<String, MutableSet<Query.Listener>>()

    override fun getConnection(): Connection {
        lock.lock()
        return connection
    }

    override fun closeConnection(connection: Connection) {
        check(connection === this.connection)
        lock.unlock()
    }

    override fun Connection.beginTransaction() {
        execute("BEGIN IMMEDIATE")
    }

    override fun Connection.endTransaction() {
        try {
            execute("COMMIT")
        } finally {
            closeConnection(this)
        }
    }

    override fun Connection.rollbackTransaction() {
        try {
            execute("ROLLBACK")
        } finally {
            closeConnection(this)
        }
    }

    @Suppress("TooGenericExceptionCaught") // Release the lock and transaction state if BEGIN fails.
    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val enclosing = transaction
        val connection = enclosing?.connection ?: getConnection()
        val created = Transaction(enclosing, this, connection)
        transaction = created
        if (enclosing == null) {
            try {
                connection.beginTransaction()
            } catch (failure: Throwable) {
                transaction = null
                closeConnection(connection)
                throw failure
            }
        }
        return QueryResult.Value(created)
    }

    override fun close() {
        lock.lock()
        try {
            connection.close()
        } finally {
            lock.unlock()
        }
    }

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) {
        synchronized(listeners) {
            queryKeys.forEach { listeners.getOrPut(it) { linkedSetOf() }.add(listener) }
        }
    }

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) {
        synchronized(listeners) {
            queryKeys.forEach { listeners[it]?.remove(listener) }
        }
    }

    override fun notifyListeners(vararg queryKeys: String) {
        val listenersToNotify = linkedSetOf<Query.Listener>()
        synchronized(listeners) {
            queryKeys.forEach { listeners[it]?.let(listenersToNotify::addAll) }
        }
        listenersToNotify.forEach(Query.Listener::queryResultsChanged)
    }

    private fun Connection.execute(sql: String) {
        prepareStatement(sql).use { statement -> statement.execute() }
    }
}
