package io.github.aequicor.heartbeat.features.aienginefacade.data.datasource

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineProvider
import io.github.aequicor.heartbeat.features.aienginefacade.data.dao.EngineSettingsDao
import io.github.aequicor.heartbeat.features.aienginefacade.data.entity.toDomain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.HexFormat

@Inject
internal class SavedAcpEngineProviderDataSource(
    private val dao: EngineSettingsDao,
    private val factory: AcpProviderFactory,
) {

    fun observe(): Flow<List<AiEngineProvider>> = flow {
        var currentKeys = mapOf<String, MutableStateFlow<Key>>()
        dao.observeCatalog().map { records ->
            records.map { record ->
                CatalogEntry(
                    Key(record.id, record.name, record.connection_name),
                    launchVersion(
                        record.command, record.argument_text, record.argument_separator, record.environment_json,
                    ),
                )
            }
        }.distinctUntilChanged().collect { entries ->
            val keys = entries.map(CatalogEntry::key)
            currentKeys = keys.associate { key ->
                val current = currentKeys[key.id] ?: MutableStateFlow(key)
                current.value = key
                key.id to current
            }
            emit(entries.map { entry ->
                val current = currentKeys.getValue(entry.key.id)
                ConfiguredEngineProvider(
                    factory.create(entry.key, currentKey = { current.value }) {
                        val connection = dao.connectionFor(entry.key.id).toDomain()
                        val arguments = requireNotNull(connection.launchArguments()) {
                            "Некорректные параметры запуска ACP"
                        }
                        AcpProviderFactory.Launch(listOf(connection.command) + arguments, connection.environment)
                    },
                    entry.configurationVersion,
                )
            })
        }
    }

    private fun launchVersion(command: String, arguments: String, separator: String, environment: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(command, arguments, separator, environment).forEach { part ->
            digest.update(part.encodeToByteArray())
            digest.update(0.toByte())
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    private data class CatalogEntry(
        val key: Key,
        val configurationVersion: String,
    )

    private data class Key(
        override val id: String,
        override val name: String,
        override val description: String,
    ) : AiEngineKey {

        override val connection = AiEngineConnection.ACP
    }

    private class ConfiguredEngineProvider(
        private val delegate: AiEngineProvider,
        override val configurationVersion: String,
    ) : AiEngineProvider by delegate
}
