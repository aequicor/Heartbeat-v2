package io.github.aequicor.heartbeat.features.aistudio.component

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.childContext
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStore
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.settings.api.SettingsRoutes
import io.github.aequicor.heartbeat.features.aienginefacade.api.EngineSettingsRoutes
import io.github.aequicor.heartbeat.navigation.decompose.FeatureHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class DefaultAiStudioComponent(
    componentContext: ComponentContext,
    private val host: FeatureHost,
    private val store: AiStudioStore,
    private val scope: CoroutineScope,
) : AiStudioComponent, AiStudioStore by store, ComponentContext by componentContext {
    override val projectsSessions: ProjectsSessionsComponent =
        DefaultProjectsSessionsComponent(
            childContext(key = "projects-sessions"),
            requireNotNull(store.projectsSessionsStore),
            scope,
        )

    @Throwable(CancellationException::class)
    override suspend fun prepareToLeave(): Boolean {
        val completion = CompletableDeferred<Boolean>()
        val cancellation = scope.coroutineContext.job.invokeOnCompletion { completion.complete(false) }
        return try {
            store.dispatch(AiStudioAction.FlushDraft(completion))
            completion.await()
        } finally {
            cancellation.dispose()
        }
    }

    override fun openSettings() {
        scope.launch { if (prepareToLeave()) host.open(SettingsRoutes.main()) }
    }

    override fun dispatch(action: AiStudioAction) {
        if (action is AiStudioAction.OpenEngineAcpSettings) {
            scope.launch { if (prepareToLeave()) host.open(EngineSettingsRoutes.acpSessionSettings(action.engineId)) }
        } else store.dispatch(action)
    }
}
