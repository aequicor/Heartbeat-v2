package io.github.aequicor.heartbeat.features.aienginefacade.di

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineProvider
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultAiEngineFacade(
    providers: Set<AiEngineProvider>,
    private val appScope: AppCoroutineScope,
    catalogs: Set<Flow<List<AiEngineProvider>>> = setOf(),
) : AiEngineFacade {

    private var providersById = index(providers)
    private val keys = MutableStateFlow(providersById.values.map(AiEngineProvider::key))
    private val engineStates = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(
        keys.value.associateWith { AiEngineState.NotInitialized },
    )

    override val availableEngines: StateFlow<List<AiEngineKey>> = keys.asStateFlow()
    override val engines: StateFlow<Map<AiEngineKey, AiEngineState>> =
        engineStates.asStateFlow()

    private val registryLock = reentrantLock()
    private val disposalLock = Mutex()
    private val active = mutableMapOf<String, ActiveEngine>()
    private var closed = false

    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val publisher = appScope.launch {
        while (changes.receiveCatching().isSuccess) {
            delay(STATE_WINDOW_MILLIS)
            changes.tryReceive()
            // Read current states so a removed instance cannot publish a stale update.
            registryLock.withLock {
                engineStates.value = snapshot()
            }
        }
    }

    private val catalogObserver = appScope.launch {
        if (catalogs.isEmpty()) return@launch
        combine(catalogs) { lists -> index(providers + lists.flatMap { it }) }.collect { latest ->
            var refreshes = listOf<ActiveEngine>()
            disposalLock.withLock {
                val removed = mutableListOf<ActiveEngine>()
                val stale = mutableListOf<ActiveEngine>()
                registryLock.withLock {
                    if (closed) return@collect
                    providersById = latest
                    keys.value = latest.values.map(AiEngineProvider::key)
                    engineStates.value = snapshot()
                    for (entry in active.values) {
                        val provider = latest[entry.id]
                        if (provider == null) {
                            removed += entry
                        } else {
                            entry.catalogKey = provider.key
                            if (entry.configurationVersion != provider.configurationVersion) {
                                stale += entry
                            } else {
                                entry.refreshJob?.cancel()
                                entry.refreshJob = null
                            }
                        }
                    }
                }
                withContext(NonCancellable) {
                    for (entry in removed) entry.release()
                }
                val settled = stale.filter { !it.runtime.sessions.value.hasActiveTurns() }
                withContext(NonCancellable) {
                    for (entry in settled) entry.release()
                }
                refreshes = stale.filter { it.runtime.sessions.value.hasActiveTurns() }
            }
            for (entry in refreshes) scheduleRefresh(entry)
        }
    }

    private fun snapshot(): Map<AiEngineKey, AiEngineState> =
        keys.value.associateWith { active[it.id]?.state?.value ?: AiEngineState.NotInitialized }

    private fun index(candidates: Iterable<AiEngineProvider>): Map<String, AiEngineProvider> = buildMap {
        for (provider in candidates) {
            val id = provider.key.id
            require(put(id, provider) == null) { "Duplicate AI engine ID: $id" }
        }
    }

    override fun getEngine(key: AiEngineKey): AiEngine = registryLock.withLock {
        check(!closed) { "AI engine facade is closed" }
        val id = key.id
        val provider = requireNotNull(providersById[id]) { "Unknown AI engine ID: $id" }
        val entry = active.getOrPut(id) { newActiveEngine(provider) }
        check(!entry.disposing) { "AI engine $id is pending disposal" }
        entry
    }

    override fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String?): AiEngine? = registryLock.withLock {
        check(!closed) { "AI engine facade is closed" }
        val provider = requireNotNull(providersById[key.id]) { "Unknown AI engine ID: ${key.id}" }
        if (provider.key.connection != AiEngineConnection.ACP) return@withLock null
        // A temporary directory must outlive its own process, without waiting for unrelated shared turns.
        val runtime = if (analysisDirectory == null) provider.create()
        else provider.createForAnalysis(analysisDirectory)
        check(active.values.none { it === runtime || it.runtime === runtime }) {
            "The provider reused a shared AI engine for an isolated workspace"
        }
        runtime
    }

    override suspend fun acquireEngine(key: AiEngineKey): AiEngine {
        val id = key.id
        while (true) {
            when (val decision = registryLock.withLock { decideAcquisition(id) }) {
                is Acquisition.Ready -> return decision.entry
                is Acquisition.Wait -> decision.entry.runtime.sessions.first { !it.hasActiveTurns() }
                is Acquisition.Create, is Acquisition.Replace -> {
                    val acquired = disposalLock.withLock {
                        when (val latest = registryLock.withLock { decideAcquisition(id) }) {
                            is Acquisition.Ready -> latest.entry
                            is Acquisition.Wait -> null
                            is Acquisition.Create -> createActiveEngineLocked(latest.provider)
                            is Acquisition.Replace -> {
                                latest.entry.release()
                                createActiveEngineLocked(latest.provider)
                            }
                        }
                    }
                    if (acquired != null) return acquired
                }
            }
        }
    }

    private fun decideAcquisition(id: String): Acquisition {
        check(!closed) { "AI engine facade is closed" }
        val provider = requireNotNull(providersById[id]) { "Unknown AI engine ID: $id" }
        val entry = active[id] ?: return Acquisition.Create(provider)
        check(!entry.disposing) { "AI engine $id is pending disposal" }
        return when {
            entry.configurationVersion == provider.configurationVersion -> Acquisition.Ready(entry)
            entry.runtime.sessions.value.hasActiveTurns() -> Acquisition.Wait(entry)
            else -> Acquisition.Replace(entry, provider)
        }
    }

    private fun createActiveEngineLocked(provider: AiEngineProvider): ActiveEngine {
        val entry = newActiveEngine(provider)
        registryLock.withLock {
            check(!closed) { "AI engine facade is closed" }
            val id = provider.key.id
            check(active[id] == null) { "AI engine $id is already active" }
            active[id] = entry
        }
        return entry
    }

    private fun newActiveEngine(provider: AiEngineProvider): ActiveEngine {
        val runtime = provider.create()
        val observer = appScope.launch { runtime.state.collect { changes.trySend(Unit) } }
        changes.trySend(Unit)
        return ActiveEngine(provider.key.id, provider.key, provider.configurationVersion, runtime, observer)
    }

    private fun scheduleRefresh(entry: ActiveEngine) {
        if (entry.refreshJob?.isActive == true) return
        val job = appScope.launch {
            try {
                entry.runtime.sessions.first { !it.hasActiveTurns() }
                disposalLock.withLock {
                    val release = registryLock.withLock {
                        if (closed) return@withLock false
                        val current = active[entry.id]
                        val provider = providersById[entry.id]
                        current === entry && provider != null &&
                            entry.configurationVersion != provider.configurationVersion
                    }
                    if (release) entry.release()
                }
            } finally {
                registryLock.withLock {
                    if (entry.refreshJob === coroutineContext[Job]) entry.refreshJob = null
                }
            }
        }
        registryLock.withLock {
            if (entry.refreshJob?.isActive == true) job.cancel() else entry.refreshJob = job
        }
    }

    override suspend fun dispose() {
        catalogObserver.cancelAndJoin()
        disposalLock.withLock {
            withContext(NonCancellable) {
                val entries = registryLock.withLock {
                    closed = true
                    active.values.toList()
                }
                val failures = entries.mapNotNull { entry -> runCatching { entry.release() }.exceptionOrNull() }
                failures.firstOrNull()?.let { first ->
                    failures.drop(1).filter { it !== first }.forEach(first::addSuppressed)
                    throw first
                }
                publisher.cancelAndJoin()
                changes.close()
                engineStates.value = keys.value.associateWith { AiEngineState.NotInitialized }
            }
        }
    }

    private sealed interface Acquisition {

        data class Ready(val entry: ActiveEngine) : Acquisition

        data class Wait(val entry: ActiveEngine) : Acquisition

        data class Create(val provider: AiEngineProvider) : Acquisition

        data class Replace(val entry: ActiveEngine, val provider: AiEngineProvider) : Acquisition
    }

    private inner class ActiveEngine(
        val id: String,
        var catalogKey: AiEngineKey,
        val configurationVersion: String,
        val runtime: AiEngine,
        private val observer: Job,
    ) : AiEngine by runtime {
        var disposing = false
        var refreshJob: Job? = null
        override val key: AiEngineKey get() = registryLock.withLock { catalogKey }

        override suspend fun dispose() {
            disposalLock.withLock {
                withContext(NonCancellable) { release() }
            }
        }

        suspend fun release() {
            registryLock.withLock {
                if (active[id] !== this) return
                disposing = true
            }
            val refresh = registryLock.withLock { refreshJob.also { refreshJob = null } }
            if (refresh != null && refresh !== currentCoroutineContext()[Job]) refresh.cancel()
            runtime.dispose()
            observer.cancel()
            registryLock.withLock {
                if (active[id] === this) active.remove(id)
                refreshJob = null
            }
            changes.trySend(Unit)
        }
    }

    private companion object {
        const val STATE_WINDOW_MILLIS = 500L
    }
}

private fun Map<SessionKey, SessionStatus>.hasActiveTurns(): Boolean =
    values.any { it == SessionStatus.Running || it is SessionStatus.AwaitingPermission }
