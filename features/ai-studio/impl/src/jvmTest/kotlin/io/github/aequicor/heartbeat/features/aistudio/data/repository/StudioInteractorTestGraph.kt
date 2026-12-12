package io.github.aequicor.heartbeat.features.aistudio.data.repository

import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.SessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ProjectsSessionsInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.SessionBootstrapInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.repository.ProjectsSessionsRepository
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ObserveProjectsSessionsUseCase

@DependencyGraph(AppScope::class)
internal interface StudioInteractorTestGraph {
    @Provides
    @Named("io")
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.Unconfined

    @Provides
    fun appScope(): AppCoroutineScope = AppCoroutineScope(CoroutineScope(Dispatchers.Unconfined))

    @Provides
    fun dataDirectory(): String = System.getProperty("java.io.tmpdir")

    @Provides
    fun engineFacade(): AiEngineFacade = object : AiEngineFacade {
        override val availableEngines = MutableStateFlow<List<AiEngineKey>>(listOf(object : AiEngineKey {
            override val id = "fixture-acp"
            override val name = "Fixture ACP"
            override val description = "Local session fixture"
            override val connection = AiEngineConnection.ACP
        }))
        override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(emptyMap())
        override fun getEngine(key: AiEngineKey): AiEngine = error("No engine in repository fixture")
        override suspend fun dispose() = Unit
    }

    val chatTurns: ChatTurnInteractor
    val catalog: ProjectsSessionsInteractor
    val projectDataSource: ProjectDataSource
    val sessionsDataSource: SessionsDataSource
    val chatEngineDataSource: ChatEngineDataSource
    val chatConversationDataSource: ChatConversationDataSource
    val observeProjectsSessions: ObserveProjectsSessionsUseCase
    val sessionBootstrap: SessionBootstrapInteractor
    val repository: ProjectsSessionsRepository

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides connection: DatabaseConnection): StudioInteractorTestGraph
    }
}
