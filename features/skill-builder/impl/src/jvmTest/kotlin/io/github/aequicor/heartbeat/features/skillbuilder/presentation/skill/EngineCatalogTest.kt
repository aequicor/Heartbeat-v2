package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.SkillBuilderProjectCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.CheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class EngineCatalogTest {

    private val testThreads = SkillTestDispatchers()

    @Test
    fun modelRoutesKeepTheirProviderEvenWhenDisplayNamesMatch() {
        val first = """["account","flash"]"""
        val second = """["gateway","flash"]"""
        val models = SessionSettings.Selector("model", second, listOf(
            SessionSettings.Choice(first, "Flash", group = "account", groupName = "Account"),
            SessionSettings.Choice(second, "Flash", group = "gateway", groupName = ""),
            SessionSettings.Choice("other", "Other"),
        ))
        val settings = AgentDataSource.Settings(SessionSettings(model = models), false)
        val choices = settings.choices(Experiment("project").executionProfile, bound = true)
        assertEquals(second, choices.profile.model)
        assertEquals(listOf(first, second, "other"), choices.models.keys.toList())
        assertEquals("Account · Flash", choices.modelLabel(first))
        assertEquals("gateway · Flash", choices.modelLabel(second))
        assertEquals("Other", choices.modelLabel("other"))
    }

    @Test
    fun addedEngineAppearsInAgentSettingsWithoutReloading() = runBlocking {
        val temp = Files.createTempDirectory("skill-engines-").toRealPath()
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(temp.toString()).create("engines.db", HeartbeatDatabase.Schema)
        }
        val scope = CoroutineScope(SupervisorJob() + testThreads.worker)
        try {
            val dao = ExperimentDao(connection, testThreads.io, ReportImageMapper::capture, { it })
            val catalog = MutableStateFlow(mapOf("kimi" to "Kimi ACP", "qwen" to "Qwen"))
            val prefs = Proxy.newProxyInstance(
                PreferencesStore::class.java.classLoader, arrayOf(PreferencesStore::class.java),
            ) { _, method, _ ->
                check(method.name == "observeString")
                flowOf("{}")
            } as PreferencesStore
            val io = testThreads.io
            val settings = ProjectSettingsDataSourceImpl(io)
            val workspace = WorkspaceDataSourceImpl(io, settings)
            val store = SkillStoreImpl(
                dao, { _, _, _, _ -> EngineAgent(catalog) }, scope, testThreads.worker,
                workspace, settings, SkillBuilderProjectCatalogImpl(connection, io),
                PromptLibrary(prefs, io), AgentWorkLayoutStore(prefs, io),
                CheckDataSource { _, _ -> CheckDataSource.Outcome(0, "") },
                ProjectCheckCatalogImpl(io), TaskCheckDataSourceImpl(io, workspace),
                dao::lastRunExperimentId,
            )
            store.dispatch(SkillAction.Load)
            assertEquals(mapOf("kimi" to "Kimi ACP", "qwen" to "Qwen"), store.state.value.engines)

            catalog.value = catalog.value + ("dsh" to "DeepSeek Harness")
            val updated = withTimeout(5_000) { store.state.first { "dsh" in it.engines }.engines }

            assertEquals(
                mapOf("kimi" to "Kimi ACP", "qwen" to "Qwen", "dsh" to "DeepSeek Harness"),
                updated,
            )
        } finally {
            scope.cancel()
            connection.driver.close()
            temp.toFile().deleteRecursively()
        }
    }

    private class EngineAgent(private val catalog: MutableStateFlow<Map<String, String>>) : AgentDataSource {
        override val engines get() = catalog.value
        override val engineCatalog = catalog
        override suspend fun legacyImage(experiment: String, execution: String): String? = null
        override suspend fun verifyRelease(snapshot: String) = Unit
        override suspend fun discover(input: Experiment, folder: String) =
            AgentDataSource.Settings(SessionSettings(), false)
        override suspend fun checkDelivery(experiment: String) = AgentDataSource.Delivery.NoOutstandingAnswer
        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) =
            error("Unexpected question")
        override suspend fun ask(
            input: Experiment,
            directory: String,
            phase: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
            onEdited: suspend (Set<String>) -> Unit,
            isolatedReview: Boolean,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): AgentDataSource.Reply = error("Unexpected request")
    }
}
