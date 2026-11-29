package io.github.aequicor.heartbeat.features.aistudio.component

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.aistudio.api.AiStudioRoutes
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStore
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStoreFactory
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsState
import io.github.aequicor.heartbeat.features.aistudio.presentation.contract.ProjectsSessionsStore
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.FeatureHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal class AiStudioFlushLifecycleTest {

    @Test
    fun leavingWaitsForPersistenceAndPropagatesFailure() = runBlocking {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val factory = Factory()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val entry = AiStudioFeatureEntry(factory, AppCoroutineScope(appScope), Dispatchers.Unconfined)
        val component = entry.create(AiStudioRoutes.main(), DefaultComponentContext(lifecycle), Host, Dispatchers.Unconfined) as AiStudioComponent
        val leave = async(start = CoroutineStart.UNDISPATCHED) { component.prepareToLeave() }
        assertFalse(leave.isCompleted)
        assertNotNull(factory.store.pending).completion.complete(false)
        assertFalse(leave.await())
        assertTrue(factory.scope.coroutineContext.job.isActive)
        appScope.cancel()
    }

    @Test
    fun destroyKeepsStoreAliveUntilFlushCompletes() = runBlocking {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val factory = Factory()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val entry = AiStudioFeatureEntry(factory, AppCoroutineScope(appScope), Dispatchers.Unconfined)
        entry.create(AiStudioRoutes.main(), DefaultComponentContext(lifecycle), Host, Dispatchers.Unconfined)
        lifecycle.destroy()
        assertTrue(factory.scope.coroutineContext.job.isActive)
        assertNotNull(factory.store.pending).completion.complete(true)
        assertFalse(factory.scope.coroutineContext.job.isActive)
        appScope.cancel()
    }

    @Test
    fun destroyRetriesBeforeReleasingUnsavedState() = runBlocking {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val factory = Factory()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val entry = AiStudioFeatureEntry(factory, AppCoroutineScope(appScope), Dispatchers.Unconfined)
        entry.create(AiStudioRoutes.main(), DefaultComponentContext(lifecycle), Host, Dispatchers.Unconfined)
        lifecycle.destroy()
        val first = assertNotNull(factory.store.pending)
        first.completion.complete(false)
        assertTrue(factory.scope.coroutineContext.job.isActive)
        withTimeout(6_000) {
            while (factory.store.pending === first) delay(10)
        }
        assertTrue(factory.scope.coroutineContext.job.isActive)
        assertNotNull(factory.store.pending).completion.complete(true)
        assertFalse(factory.scope.coroutineContext.job.isActive)
        appScope.cancel()
    }

    @Test
    fun newComponentReceivesPreviousCloseAsRestoreBarrier() = runBlocking {
        val firstLifecycle = LifecycleRegistry().apply { resume() }
        val factory = Factory()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val entry = AiStudioFeatureEntry(factory, AppCoroutineScope(appScope), Dispatchers.Unconfined)
        entry.create(AiStudioRoutes.main(), DefaultComponentContext(firstLifecycle), Host, Dispatchers.Unconfined)
        firstLifecycle.destroy()
        val flush = assertNotNull(factory.store.pending)
        val secondLifecycle = LifecycleRegistry().apply { resume() }
        entry.create(AiStudioRoutes.main(), DefaultComponentContext(secondLifecycle), Host, Dispatchers.Unconfined)
        val barrier = assertNotNull(factory.previousClose)
        assertFalse(barrier.isCompleted)
        flush.completion.complete(true)
        barrier.join()
        assertTrue(barrier.isCompleted)
        appScope.cancel()
    }

    private class Factory : AiStudioStoreFactory {

        val store = Store()
        lateinit var scope: CoroutineScope
        var previousClose: Job? = null

        override fun create(scope: CoroutineScope, previousClose: Job?): AiStudioStore {
            this.scope = scope
            this.previousClose = previousClose
            return store
        }
    }

    private class Store : AiStudioStore {

        var pending: AiStudioAction.FlushDraft? = null
        override val projectsSessionsStore: ProjectsSessionsStore = Sessions
        override val screenState: StateFlow<AiStudioScreenState> get() = error("Not read")
        override val draft: StateFlow<AiStudioScreenState.Draft> get() = error("Not read")
        override val liveText: StateFlow<AiStudioScreenState.LiveText> get() = error("Not read")

        override fun dispatch(action: AiStudioAction) {
            pending = action as AiStudioAction.FlushDraft
        }
    }

    private object Sessions : ProjectsSessionsStore {

        override val state: StateFlow<ProjectsSessionsState> get() = error("Not read")
        override suspend fun dispatch(action: ProjectsSessionsAction): Result<Unit> = Result.success(Unit)
    }

    private object Host : FeatureHost {

        override fun open(route: AppRoute) = Unit
        override fun back() = Unit
    }
}
