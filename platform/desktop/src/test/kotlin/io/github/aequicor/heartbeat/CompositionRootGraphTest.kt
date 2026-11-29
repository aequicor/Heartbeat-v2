package io.github.aequicor.heartbeat

import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.core.database.SqlDriverFactory
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStoreFactory
import io.github.aequicor.heartbeat.core.preferences.datastore.DataStorePreferencesStoreFactory
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.AiStudioSettings
import io.github.aequicor.heartbeat.features.editor.api.EditorStoreFactory
import io.github.aequicor.heartbeat.features.editor.component.EditorComponentFactory
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnectionState
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.settings.api.SettingsRegistry
import io.github.aequicor.heartbeat.features.settings.component.SettingsComponentFactory
import io.github.aequicor.heartbeat.navigation.compose.ComposeFeatureRenderer
import io.github.aequicor.heartbeat.navigation.compose.ComposeSettingsPageProvider
import io.github.aequicor.heartbeat.navigation.decompose.DecomposeFeatureEntry
import io.github.aequicor.heartbeat.shell.ShellComponentFactory
import io.github.aequicor.heartbeat.storage.database.DatabaseInitializer
import java.nio.file.Files
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Compile-time integration test of the composition root (HB-ARCH-014).
 *
 * The graph requests the feature entry points contributed by different modules: the store
 * factory comes from `features:editor:impl`, the Decompose adapter from
 * `features:editor:presentation:decompose`, and the navigation sets from the feature modules
 * themselves. Metro resolves everything while compiling this test, so a missing or conflicting
 * binding fails the build instead of the platform entry point.
 */
@DependencyGraph(AppScope::class)
internal interface DesktopCompositionRootGraph {
    val editorStoreFactory: EditorStoreFactory
    val editorComponentFactory: EditorComponentFactory
    val shellComponentFactory: ShellComponentFactory
    val settingsRegistry: SettingsRegistry
    val settingsComponentFactory: SettingsComponentFactory
    val settingsPageProviders: Set<ComposeSettingsPageProvider>
    val aiStudioSettings: AiStudioSettings
    val featureEntries: Set<DecomposeFeatureEntry>
    val featureRenderers: Set<ComposeFeatureRenderer>
    val delegatedServerSources: Set<McpDelegatedServerSource>
    val databaseConnection: DatabaseConnection
    val databaseInitializer: DatabaseInitializer

    @Provides
    @SingleIn(AppScope::class)
    fun provideDataDirectory(): String = Files.createTempDirectory("heartbeat-graph").toString()

    @Provides
    @SingleIn(AppScope::class)
    @Suppress("InjectDispatcher") // The test graph mirrors the production composition root.
    fun provideAppCoroutineScope(): AppCoroutineScope =
        AppCoroutineScope(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Provides
    fun provideSqlDriverFactory(dataDirectory: String): SqlDriverFactory =
        JvmSqlDriverFactory(dataDirectory)

    @Provides
    fun providePreferencesStoreFactory(
        dataDirectory: String,
        appCoroutineScope: AppCoroutineScope,
    ): PreferencesStoreFactory =
        DataStorePreferencesStoreFactory(dataDirectory, appCoroutineScope)
}

class CompositionRootGraphTest {

    @Test
    fun graphResolvesFeatureEntryPoints() {
        val graph = newGraph()

        assertNotNull(graph.editorStoreFactory)
        assertNotNull(graph.editorComponentFactory)
        assertNotNull(graph.shellComponentFactory)
        assertNotNull(graph.settingsRegistry)
        assertNotNull(graph.settingsComponentFactory)
        assertNotNull(graph.aiStudioSettings)
    }

    @Test
    fun navigationSetsAreAggregatedFromFeatureModules() {
        val graph = newGraph()

        assertTrue(graph.featureEntries.any { it.featureId == "ai-studio" })
        assertTrue(graph.featureEntries.any { it.featureId == "settings" })
        assertTrue(graph.featureRenderers.any { it.featureId == "ai-studio" })
        assertTrue(graph.featureRenderers.any { it.featureId == "settings" })
        assertTrue(graph.delegatedServerSources.isNotEmpty())
    }

    @Test
    fun settingsRegistryAggregatesFeaturePages() {
        val graph = newGraph()

        assertTrue(graph.settingsRegistry.pages.any { it.id.value == "ai-studio" })
        assertTrue(graph.settingsPageProviders.any { "ai-studio" in it.pageIds })
    }

    @Test
    fun delegatesMcpStatusChangesFromSharedStorage() = runBlocking {
        val graph = newGraph()
        val source = graph.delegatedServerSources.single()
        val connectionId = "computer-use"
        val engineId = "test-engine"
        try {
            graph.databaseConnection.driver.execute(
                null,
                """
                INSERT INTO mcp_connection (id, name, transport, parameters_json, duration_seconds, access_enabled)
                VALUES (
                    'computer-use', 'Computer use', 'agent',
                    '{"prefix":"NpxYes","target":"test-mcp","arguments":[],"engineIds":["test-engine"],"environmentNames":[]}',
                    NULL, 1
                )
                """.trimIndent(),
                0,
            )
            source.recordState(engineId, setOf(connectionId), McpDelegatedConnectionState.Disconnected)
            assertEquals(McpDelegatedConnectionState.Disconnected, source.approvedFor(engineId).single().state)

            val updated = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) {
                    source.changes.drop(1).first()
                    source.approvedFor(engineId).single().state
                }
            }
            source.recordState(engineId, setOf(connectionId), McpDelegatedConnectionState.Connected)
            assertEquals(McpDelegatedConnectionState.Connected, updated.await())
        } finally {
            graph.databaseInitializer.close()
        }
    }

    /**
     * Production initializes the database before it creates the shell. The test does the same so
     * the repository chain resolves against a real aggregated schema.
     */
    private fun newGraph(): DesktopCompositionRootGraph =
        createGraph<DesktopCompositionRootGraph>().also { graph ->
            graph.databaseInitializer.initialize()
        }
}
