package io.github.aequicor.heartbeat.core.database

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import java.io.File
import java.util.Properties

/** JVM driver for the desktop application; the directory is supplied by the entry point. */
public class JvmSqlDriverFactory(
    private val directory: String,
) : SqlDriverFactory {

    @Suppress("TooGenericExceptionCaught") // Release the connection after any schema failure.
    override fun create(
        databaseName: String,
        schema: SqlSchema<QueryResult.Value<Unit>>,
    ): SqlDriver {
        val databaseFile = File(directory, databaseName)
        databaseFile.parentFile?.mkdirs()
        val driver = SerializedSqliteDriver(
            "jdbc:sqlite:${databaseFile.absolutePath}",
            Properties().apply {
                setProperty("foreign_keys", "true")
                setProperty("busy_timeout", "30000")
            },
        )
        try {
            initializeSchema(driver, schema)
        } catch (failure: Throwable) {
            try {
                driver.close()
            } catch (closeFailure: Throwable) {
                failure.addSuppressed(closeFailure)
            }
            throw failure
        }
        return driver
    }

    private fun initializeSchema(driver: SqlDriver, schema: SqlSchema<QueryResult.Value<Unit>>) {
        val transacter = object : TransacterImpl(driver) {}
        transacter.transaction {
            val version = driver.userVersion()
            when {
                version == 0L -> {
                    schema.create(driver).value
                    driver.setUserVersion(schema.version)
                }
                version < schema.version -> {
                    schema.migrate(driver, version, schema.version).value
                    driver.setUserVersion(schema.version)
                }
            }
        }
    }

    private fun SqlDriver.userVersion(): Long = executeQuery(
        null,
        "PRAGMA user_version",
        { cursor: SqlCursor ->
            QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null)
        },
        0,
        null,
    ).value ?: 0L

    private fun SqlDriver.setUserVersion(version: Long) {
        execute(null, "PRAGMA user_version = $version", 0, null)
    }
}
