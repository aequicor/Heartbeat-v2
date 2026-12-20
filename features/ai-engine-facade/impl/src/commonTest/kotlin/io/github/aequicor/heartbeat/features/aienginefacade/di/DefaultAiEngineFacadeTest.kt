package io.github.aequicor.heartbeat.features.aienginefacade.di

import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultAiEngineFacadeTest {

    private val acp = object : AiEngineKey by TestEngineKey("acp") {
        override val connection = AiEngineConnection.ACP
    }

    @Test
    fun isolatedRuntimesAreCallerOwnedAndDoNotPublishOrDisposeSharedSessions() = runTest {
        val provider = TestEngineProvider(acp)
        val facade = DefaultAiEngineFacade(setOf(provider), AppCoroutineScope(backgroundScope))
        val shared = facade.getEngine(acp)
        val original = assertNotNull(provider.latestRuntime)
        val session = SessionKey(acp, "unrelated")
        original.sessions.value = mapOf(session to SessionStatus.Running)
        original.state.value = AiEngineState.Ready

        val first = assertNotNull(facade.createIsolatedEngine(acp))
        val privateRuntime = assertNotNull(provider.latestRuntime)
        val second = assertNotNull(facade.createIsolatedEngine(acp))
        val anotherRuntime = assertNotNull(provider.latestRuntime)
        assertNotSame(original, privateRuntime)
        assertNotSame(privateRuntime, anotherRuntime)
        privateRuntime.state.value = AiEngineState.Failed("Temporary session")
        runCurrent()
        advanceTimeBy(STATE_WINDOW)
        runCurrent()
        assertEquals(AiEngineState.Ready, facade.engines.value[acp])

        first.dispose()
        assertEquals(1, privateRuntime.disposals)
        assertSame(shared, facade.acquireEngine(acp))
        assertEquals(SessionStatus.Running, shared.sessions.value[session])
        assertEquals(0, original.disposals)
        facade.dispose()
        assertEquals(1, original.disposals)
        assertEquals(0, anotherRuntime.disposals)
        assertFailsWith<IllegalStateException> { facade.createIsolatedEngine(acp) }
        assertEquals(3, provider.creations)
        second.dispose()
        assertEquals(1, anotherRuntime.disposals)
    }

    @Test
    fun isolatedEngineUsesLatestProviderWhileOldConfigurationHasAnActiveTurn() = runTest {
        val first = TestEngineProvider(acp, configurationVersion = "old")
        val catalog = MutableStateFlow(listOf(first))
        val facade = DefaultAiEngineFacade(setOf(), AppCoroutineScope(backgroundScope), setOf(catalog))
        runCurrent()
        val shared = facade.getEngine(acp)
        val active = assertNotNull(first.latestRuntime)
        active.sessions.value = mapOf(SessionKey(acp, "busy") to SessionStatus.Running)
        val latest = TestEngineProvider(acp, configurationVersion = "new")
        catalog.value = listOf(latest)
        runCurrent()

        val isolated = assertNotNull(facade.createIsolatedEngine(acp))
        assertTrue(latest.latestRuntime === isolated)
        assertSame(shared, facade.getEngine(acp))
        isolated.dispose()
        assertEquals(0, active.disposals)
        assertEquals(1, latest.latestRuntime?.disposals)
        facade.dispose()
    }

    @Test
    fun isolationSkipsEmbeddedEnginesAndRejectsUnknownIds() = runTest {
        val embedded = TestEngineProvider(TestEngineKey("embedded"))
        val facade = DefaultAiEngineFacade(setOf(embedded), AppCoroutineScope(backgroundScope))
        assertNull(facade.createIsolatedEngine(embedded.key))
        assertEquals(0, embedded.creations)
        assertFailsWith<IllegalArgumentException> { facade.createIsolatedEngine(acp) }
        facade.dispose()
    }

    @Test
    fun refusesToHandOutAnActiveSingletonAsCallerOwned() = runTest {
        val singleton = TestEngine(acp)
        val provider = TestEngineProvider(acp) { singleton }
        val facade = DefaultAiEngineFacade(setOf(provider), AppCoroutineScope(backgroundScope))
        val shared = facade.getEngine(acp)
        assertFailsWith<IllegalStateException> { facade.createIsolatedEngine(acp) }
        assertSame(shared, facade.getEngine(acp))
        assertEquals(0, singleton.disposals)
        facade.dispose()
    }

    @Test
    fun catalogIsLazyAndUsesEngineIds() = runTest {
        val provider = TestEngineProvider(TestEngineKey("test"))
        val scope = AppCoroutineScope(backgroundScope)
        val facade = DefaultAiEngineFacade(setOf(provider), scope)

        assertEquals(listOf(provider.key), facade.availableEngines.value)
        assertEquals(mapOf(provider.key to AiEngineState.NotInitialized), facade.engines.value)
        assertEquals(0, provider.creations)
        assertSame(facade.getEngine(provider.key), facade.getEngine(TestEngineKey("test", "Other name")))
        assertEquals(1, provider.creations)
        assertFailsWith<IllegalArgumentException> { facade.getEngine(TestEngineKey("unknown")) }
        assertFailsWith<IllegalArgumentException> {
            DefaultAiEngineFacade(setOf(provider, TestEngineProvider(TestEngineKey("test"))), scope)
        }
    }

    @Test
    fun aggregationPublishesTheLatestStateAtTheEndOfTheWindow() = runTest {
        val provider = TestEngineProvider(TestEngineKey("test"))
        val facade = DefaultAiEngineFacade(setOf(provider), AppCoroutineScope(backgroundScope))
        val engine = facade.getEngine(provider.key)
        val runtime = assertNotNull(provider.latestRuntime)

        runtime.state.value = AiEngineState.Connecting
        runCurrent()
        advanceTimeBy(STATE_WINDOW - 1)
        runtime.state.value = AiEngineState.Ready
        assertEquals(AiEngineState.Ready, engine.state.value)
        assertEquals(AiEngineState.NotInitialized, facade.engines.value[provider.key])

        advanceTimeBy(1)
        runCurrent()
        assertEquals(AiEngineState.Ready, facade.engines.value[provider.key])

        engine.dispose()
        runtime.state.value = AiEngineState.Failed("Stale instance")
        runCurrent()
        advanceTimeBy(STATE_WINDOW)
        runCurrent()
        assertEquals(AiEngineState.NotInitialized, facade.engines.value[provider.key])
    }

    @Test
    fun disposingAnEnginePreventsAccessUntilItCanBeRecreated() = runTest {
        val canDispose = CompletableDeferred<Unit>()
        val provider = TestEngineProvider(TestEngineKey("test")) { TestEngine(it) { canDispose.await() } }
        val facade = DefaultAiEngineFacade(setOf(provider), AppCoroutineScope(backgroundScope))
        val original = facade.getEngine(provider.key)
        val originalRuntime = assertNotNull(provider.latestRuntime)
        val disposing = launch { original.dispose() }
        runCurrent()

        assertFailsWith<IllegalStateException> { facade.getEngine(provider.key) }
        canDispose.complete(Unit)
        disposing.join()

        val replacement = facade.getEngine(provider.key)
        val replacementRuntime = assertNotNull(provider.latestRuntime)
        assertNotSame(original, replacement)
        original.dispose()
        assertSame(replacement, facade.getEngine(provider.key))
        assertEquals(1, originalRuntime.disposals)
        assertEquals(0, replacementRuntime.disposals)
        facade.dispose()
        assertEquals(1, replacementRuntime.disposals)
        assertFailsWith<IllegalStateException> { facade.getEngine(provider.key) }
    }

    @Test
    fun shutdownAttemptsEveryEngineAndCanRetryFailedCleanup() = runTest {
        var fail = true
        val first = TestEngineProvider(TestEngineKey("first")) {
            TestEngine(it) { check(!fail) { "Cleanup failed" } }
        }
        val second = TestEngineProvider(TestEngineKey("second"))
        val facade = DefaultAiEngineFacade(setOf(first, second), AppCoroutineScope(backgroundScope))
        facade.getEngine(first.key)
        facade.getEngine(second.key)
        val firstEngine = assertNotNull(first.latestRuntime)
        val secondEngine = assertNotNull(second.latestRuntime)

        assertFailsWith<IllegalStateException> { facade.dispose() }
        assertEquals(1, secondEngine.disposals)
        assertFailsWith<IllegalStateException> { facade.getEngine(second.key) }

        fail = false
        facade.dispose()
        assertEquals(2, firstEngine.disposals)
        assertEquals(1, secondEngine.disposals)
        assertEquals(setOf(AiEngineState.NotInitialized), facade.engines.value.values.toSet())
    }

    @Test
    fun configurationChangeRecreatesRuntimeOnlyAfterActiveTurnsFinish() = runTest {
        val provider = TestEngineProvider(TestEngineKey("test"), configurationVersion = "one")
        val catalog = MutableStateFlow(listOf(provider))
        val facade = DefaultAiEngineFacade(setOf(), AppCoroutineScope(backgroundScope), setOf(catalog))
        runCurrent()
        val original = facade.acquireEngine(provider.key)
        val runtime = assertNotNull(provider.latestRuntime)
        val session = SessionKey(provider.key, "session")
        runtime.sessions.value = mapOf(session to SessionStatus.Running)

        val updated = TestEngineProvider(provider.key, configurationVersion = "two")
        catalog.value = listOf(updated)
        runCurrent()
        assertEquals(0, runtime.disposals)
        val acquired = async { facade.acquireEngine(provider.key) }
        runCurrent()
        assertFalse(acquired.isCompleted)

        val finished = runtime.sessions.value + (session to SessionStatus.Idle)
        runtime.sessions.value = finished
        val replacement = acquired.await()
        assertNotSame(original, replacement)
        assertTrue(runtime.disposals >= 1)
        assertEquals(1, provider.creations)
        assertEquals(1, updated.creations)
        facade.dispose()
    }

    @Test
    fun configurationChangeWithoutActiveTurnsReplacesRuntimeImmediately() = runTest {
        val provider = TestEngineProvider(TestEngineKey("test"), configurationVersion = "one")
        val catalog = MutableStateFlow(listOf(provider))
        val facade = DefaultAiEngineFacade(setOf(), AppCoroutineScope(backgroundScope), setOf(catalog))
        runCurrent()
        val original = facade.acquireEngine(provider.key)
        val runtime = assertNotNull(provider.latestRuntime)

        val updated = TestEngineProvider(provider.key, configurationVersion = "two")
        catalog.value = listOf(updated)
        runCurrent()
        assertEquals(1, runtime.disposals)

        val replacement = facade.acquireEngine(provider.key)
        assertNotSame(original, replacement)
        assertEquals(1, provider.creations)
        assertEquals(1, updated.creations)
        facade.dispose()
    }

    private companion object {
        const val STATE_WINDOW = 500L
    }
}
