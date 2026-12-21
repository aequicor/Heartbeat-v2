package io.github.aequicor.heartbeat.features.aienginefacade.data.datasource

import io.github.aequicor.heartbeat.features.acp.api.AcpProviderFactory
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineProvider
import io.github.aequicor.heartbeat.features.aienginefacade.data.dao.EngineSettingsDao
import io.github.aequicor.heartbeat.features.aienginefacade.db.Acp_connection
import io.github.aequicor.heartbeat.features.aienginefacade.db.Chat_engine
import io.github.aequicor.heartbeat.features.aienginefacade.db.SelectEngineCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

internal class SavedAcpEngineProviderDataSourceTest {

    @Test
    fun launchSettingsChangeTheProviderConfigurationVersion() = runBlocking {
        val dao = FakeDao(record(command = "first"))
        val source = SavedAcpEngineProviderDataSource(dao, UnusedFactory)

        val first = source.observe().first().single()
        dao.records.value = listOf(record(command = "second"))
        val second = source.observe().first().single()

        assertNotEquals(first.configurationVersion, second.configurationVersion)
    }

    @Test
    fun connectionNameDoesNotChangeTheProviderConfigurationVersion() = runBlocking {
        val dao = FakeDao(record(connectionName = "First connection"))
        val source = SavedAcpEngineProviderDataSource(dao, UnusedFactory)

        val first = source.observe().first().single()
        dao.records.value = listOf(record(connectionName = "Renamed connection"))
        val second = source.observe().first().single()

        assertEquals(first.configurationVersion, second.configurationVersion)
    }

    private fun record(command: String = "agent", connectionName: String = "Connection") = SelectEngineCatalog(
        id = "engine",
        name = "Engine",
        connection_name = connectionName,
        command = command,
        argument_text = "--acp",
        argument_separator = " ",
        environment_json = "{}",
    )

    private object UnusedFactory : AcpProviderFactory {

        override fun create(
            key: AiEngineKey,
            currentKey: () -> AiEngineKey,
            launch: suspend () -> AcpProviderFactory.Launch,
        ): AiEngineProvider = unusedProvider(key)

        private fun unusedProvider(engineKey: AiEngineKey): AiEngineProvider = object : AiEngineProvider {
            override val key = engineKey
            override fun create(): AiEngine = error("Unused")
        }
    }

    private class FakeDao(initial: SelectEngineCatalog) : EngineSettingsDao {

        val records = MutableStateFlow(listOf(initial))

        override fun observeCatalog(): Flow<List<SelectEngineCatalog>> = records

        override suspend fun load(): EngineSettingsDao.Records = error("Unused")
        override suspend fun connectionFor(engineId: String): Acp_connection = error("Unused")
        override suspend fun localSettingsFor(engineId: String): String? = error("Unused")
        override suspend fun create(connection: Acp_connection, engine: Chat_engine) = error("Unused")
        override suspend fun updateConnection(connection: Acp_connection) = error("Unused")
        override suspend fun updateLocalSettings(
            engineId: String,
            settingsJson: String,
            rules: String,
            updateAcpPreferences: Boolean,
        ) = error("Unused")

        override suspend fun copy(
            sourceId: String,
            newId: String,
            chooseName: (String, List<String>) -> String,
        ): Chat_engine = error("Unused")

        override suspend fun rename(engineId: String, name: String) = error("Unused")
        override suspend fun delete(engineId: String) = error("Unused")
    }
}
