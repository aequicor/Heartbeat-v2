package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.ContextWindowUsage
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSubagents
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReader
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReadException
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDao
import io.github.aequicor.heartbeat.features.aistudio.data.exception.DaoException
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatConversationRecord
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatSessionPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AcpPreferences
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatEngineOptions
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.PreparedChatSession
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ProjectId
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSecurityMode
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.Throws as Throwable
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpServer
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionMcpConnectionState
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnectionState
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ReadSubagentHistoryUseCase.Subagent
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@Inject
@SingleIn(AppScope::class)
internal class ChatEngineDataSourceImpl(
    private val facade: AiEngineFacade,
    private val attachments: ChatAttachmentDataSource,
    private val conversations: ChatConversationDao,
    private val appScope: AppCoroutineScope,
    private val delegatedServers: Set<McpDelegatedServerSource>,
    private val preferenceReaders: Set<AcpSessionPreferencesReader>,
    private val preparation: ChatSessionPreparation,
) : ChatEngineDataSource {

    private val observerLock = Mutex()
    private val observers = mutableMapOf<String, UsageObserver>()
    private val mutableMcpServers = MutableStateFlow<Map<String, List<SessionMcpServer>>>(emptyMap())
    override val mcpServers = mutableMcpServers.asStateFlow()

    override val configuredMcpChanges: Flow<Unit> =
        if (delegatedServers.isEmpty()) flowOf(Unit) else delegatedServers.map { it.changes }.merge()

    private data class UsageObserver(
        val session: Session,
        val job: Job,
        val securityModeLock: Mutex = Mutex(),
        val prepared: SessionSettingsPreparation? = null,
        val preferences: AcpPreferences = emptyMap(),
        val preferencesUnreadable: Boolean = false,
    )

    override val engines = facade.availableEngines.map { keys -> keys.map { ChatEngineOptions.Choice(it.id, it.name) } }

    override suspend fun configuredMcpServers(engineId: String): List<SessionMcpServer> =
        delegatedServers.flatMap { it.approvedFor(engineId) }.map {
            SessionMcpServer(it.id, it.name, it.state.toSession())
        }

    override suspend fun open(projectId: ProjectId, engineId: String, directory: String?): PreparedChatSession {
        val preferences = readPreferences(engineId).getOrThrow()
        val engine = connect(engineId)
        val session = engine.getOrCreateSession(SessionConfig(directory, projectId.takeUnless { it == ProjectId.Ungrouped }?.value?.toString()))
        val initial = try {
            preparation.prepareNew(session, preferences)
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                try {
                    engine.closeSession(session.key)
                } catch (closeFailure: Exception) {
                    if (closeFailure !== failure) failure.addSuppressed(closeFailure)
                }
            }
            throw failure
        }
        return object : PreparedChatSession {
            private val report = MutableStateFlow(initial)
            private val selectionLock = Mutex()

            override val projectId = projectId
            override val engineId = engine.key.id
            override val sessionId = session.key.id
            override val isAvailable get() = facade.availableEngines.value.any { it.id == engineId } &&
                session.state.value.status == SessionStatus.Idle
            override val settings get() = session.state.value.settings.toDomain()
            override val settingsPreparation get() = preparation.inspectPrepared(session.state.value.settings, report.value)
            override val settingsUpdates = session.state.map { it.settings }.distinctUntilChanged().map { it.toDomain() }

            override suspend fun trackContextUsage(chatSessionId: String) =
                observeUsage(
                    chatSessionId,
                    session,
                    prepared = report.value,
                    preferences = readPreferences(engineId).getOrDefault(mapOf()),
                )

            override suspend fun select(selector: String, value: String): ChatEngineOptions = selectionLock.withLock {
                val before = settingsPreparation
                if (before.manages(selector)) throw ChatTurnException("Настройка задана в движке")
                val after = session.selectSetting(selector, value)
                val current = readPreferences(engineId).getOrDefault(mapOf())
                if (before.settings != after && current.isNotEmpty()) {
                    report.value = preparation.prepareNew(session, current)
                }
                settings
            }

            override suspend fun setAgentSetting(key: AcpSettingKey, value: SessionSettings.Value) {
                selectionLock.withLock {
                    val id = settingsPreparation.additionalSettingId(key, value)
                    val after = session.selectSetting(id, value)
                    after.confirmAdditionalSetting(id, value)
                }
            }

            override suspend fun close() = engine.closeSession(session.key)
        }
    }

    override suspend fun bind(chatSessionId: String, session: PreparedChatSession): Boolean {
        val bound = conversations.bindEngineSession(chatSessionId, session.engineId, session.sessionId)
        if (bound) session.trackContextUsage(chatSessionId)
        return bound
    }

    override suspend fun rebind(chatSessionId: String, session: PreparedChatSession): Boolean {
        val bound = conversations.rebindEngineSession(chatSessionId, session.engineId, session.sessionId)
        if (bound) session.trackContextUsage(chatSessionId)
        return bound
    }

    override suspend fun resume(
        chatSessionId: String,
        engineId: String,
        sessionId: String,
        directory: String?,
        applyEngineSettings: Boolean,
    ): ChatEngineConversationDataSource {
        val engine = connect(engineId)
        val key = SessionKey(engine.key, sessionId, workingDirectory = directory)
        val chat = conversations.find(chatSessionId)
        val session = engine.getOrCreateSession(sessionConfig(chat, engineId, sessionId, directory), existing = key)
        check(session.key == key) { "The engine returned another session" }
        val read = readPreferences(engineId)
        val preferences = read.getOrDefault(emptyMap())
        val readFailure = read.exceptionOrNull()?.let {
            it as? AcpSessionPreferencesReadException ?: AcpSessionPreferencesReadException(it)
        }
        observeUsage(chatSessionId, session, preferences = preferences, preferencesUnreadable = readFailure != null)
        val prepared = if (readFailure == null && applyEngineSettings) {
            preparation.prepareExisting(session, preferences).also { updated ->
                observeUsage(chatSessionId, session, prepared = updated, preferences = preferences)
            }
        } else {
            observerLock.withLock {
                observers[chatSessionId]?.takeIf { it.session === session }?.prepared
                    ?.takeIf { readFailure == null && it.preferences == preferences }
            }
        }
        return ChatEngineConversationDataSourceImpl(
            session, attachments, validateSecurityMode = { validateSecurityMode(chatSessionId, session) },
            inspectSettings = {
                val settings = session.state.value.settings
                if (prepared != null) preparation.inspectPrepared(settings, prepared)
                else preparation.inspectExisting(settings, preferences).copy(readFailure = readFailure)
            },
        ) { engine.closeSession(session.key) }
    }

    @Throwable(Exception::class, CancellationException::class)
    internal suspend fun observeSubagents(
        chatId: String, engineId: String, parentId: String, directory: String?,
    ): Flow<List<Subagent>> {
        val key = facade.availableEngines.value.firstOrNull { it.id == engineId } ?: return emptyFlow()
        if (key.connection != AiEngineConnection.ACP) return emptyFlow()
        val engine = connect(engineId)
        val chat = conversations.find(chatId)
        val parent = engine.getOrCreateSession(
            sessionConfig(chat, engineId, parentId, directory),
            SessionKey(key, parentId, workingDirectory = directory),
        )
        val source = parent as? SessionSubagents ?: return emptyFlow()
        return source.subagents.combine(parent.state) { children, state -> children to state.status }
            .takeWhile { (_, status) -> status != SessionStatus.Closed && status != SessionStatus.Unavailable }
            .map { (children, _) -> children.map(SessionSubagents.Subagent::toChatSubagent) }
            .distinctUntilChanged()
    }

    override fun observeAgentSettings(chatId: String, directory: String?): Flow<ChatAgentSettings?> = channelFlow {
        val bindings = conversations.observe(chatId)
            .map { record -> record?.sessionId?.let { id -> record.engineId?.let { it to id } } }
        combine(bindings, facade.availableEngines) { binding, engines ->
            binding?.takeIf { (engineId, _) -> engines.any { it.id == engineId && it.connection == AiEngineConnection.ACP } }
        }.distinctUntilChanged()
            .collectLatest { binding ->
                if (binding == null) {
                    send(null)
                } else {
                    resume(chatId, binding.first, binding.second, directory).agentSettingsUpdates.collect { send(it) }
                }
            }
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun setAgentSetting(
        chatId: String, sessionId: String, key: AcpSettingKey, value: SessionSettings.Value, directory: String?,
    ) {
        val chat = conversations.find(chatId)
        val engineId = chat?.engineId?.takeIf { chat.sessionId == sessionId }
            ?: throw ChatTurnException("Сессия движка изменилась")
        resume(chatId, engineId, sessionId, directory).setAgentSetting(key, value)
    }

    @Throwable(Exception::class, CancellationException::class)
    override suspend fun selectSecurityMode(
        chatId: String, value: String?, directory: String?, expectedSessionId: String?, expectedKey: AcpSettingKey?,
    ) {
        val chat = conversations.find(chatId) ?: throw ChatTurnException("Чат недоступен")
        val engineId = chat.engineId ?: throw ChatTurnException("Движок недоступен")
        val sessionId = chat.sessionId ?: throw ChatTurnException("Сессия движка недоступна")
        if (expectedSessionId != null && expectedSessionId != sessionId) throw ChatTurnException("Сессия движка изменилась")
        var session = observerLock.withLock { observers[chatId]?.session }?.takeIf {
            it.key.id == sessionId && it.key.engine.id == engineId &&
                it.state.value.status != SessionStatus.Closed && it.state.value.status != SessionStatus.Unavailable
        }
        if (expectedKey != null) {
            val current = session?.state?.value?.settings
            val selector = current?.securityMode
            if (current == null || selector == null ||
                preparation.inspectExisting(current, emptyMap()).keyFor(selector.id) != expectedKey
            ) throw ChatTurnException("Список режимов изменился")
        }
        val status = session?.state?.value?.status
        if (status != null && status != SessionStatus.Idle && status !is SessionStatus.Failed) {
            throw ChatTurnException("Дождитесь завершения ответа")
        }
        if (value != null) {
            val preferences = readPreferences(engineId).getOrThrow()
            val currentSettings = session?.state?.value?.settings ?: SessionSettings()
            val selectorId = currentSettings.securityMode?.id ?: chat.securityModeJson
                ?.let { Json.decodeFromString<ChatSecurityMode>(it).configId }
            if (selectorId != null && managesSecurityMode(currentSettings, preferences, selectorId)) {
                throw ChatTurnException("Режим агента задан в движке")
            }
            val saved = conversations.updateSecurityMode(chatId, engineId, sessionId) { current ->
                if (current?.options?.any { it.id == value } == true) current.choose(value) else current
            }
            if (saved?.pendingValue != value) throw ChatTurnException("Список режимов изменился")
            if (session == null) return
            observeUsage(chatId, session, preferences = preferences)
        } else {
            val engine = connect(engineId)
            if (session != null && session.state.value.settings.securityMode?.choices.isNullOrEmpty()) {
                engine.closeSession(session.key)
                session = null
            }
            if (session == null) {
                session = engine.getOrCreateSession(
                    sessionConfig(chat, engineId, sessionId, directory),
                    SessionKey(engine.key, sessionId, workingDirectory = directory),
                )
                val preferences = readPreferences(engineId)
                observeUsage(
                    chatId, session, preferences = preferences.getOrDefault(emptyMap()), preferencesUnreadable = preferences.isFailure,
                )
            }
        }
        validateSecurityMode(chatId, checkNotNull(session))
    }

    private fun sessionConfig(
        chat: ChatConversationRecord?,
        engineId: String,
        sessionId: String,
        directory: String?,
    ): SessionConfig {
        val project = chat?.takeIf { it.engineId == engineId && it.sessionId == sessionId }
            ?.projectId?.let(Uuid::parseOrNull)?.takeUnless { it == Uuid.NIL }
        return SessionConfig(directory, project?.toString())
    }

    private suspend fun validateSecurityMode(chatId: String, session: Session): SessionSettings {
        val observer = observerLock.withLock { observers[chatId] }?.takeIf { it.session === session }
            ?: throw ChatTurnException("Сессия движка недоступна", notDispatched = true)
        return observer.securityModeLock.withLock {
            if (!observer.preferencesUnreadable) return@withLock applyPendingSecurityMode(chatId, session, observer.preferences)
            val settings = session.state.value.settings
            val actual = ChatSecurityMode.reconcile(null, settings.securityMode?.toDomain())
            if (actual?.requiresUserChoice == true) {
                throw ChatTurnException("Режим агента не подтверждён", notDispatched = true)
            }
            settings
        }
    }

    private suspend fun applyPendingSecurityMode(chatId: String, session: Session, preferences: AcpPreferences): SessionSettings {
        val snapshot = session.state.value.settings
        val securityMode = reconcile(chatId, session, snapshot, preferences)
        if (securityMode?.requiresUserChoice == true) throw ChatTurnException("Выберите доступный режим агента", notDispatched = true)
        val pending = securityMode?.pendingValue ?: return snapshot
        val applied = session.selectSetting(securityMode.configId, pending)
        val updated = reconcile(chatId, session, applied, preferences)
        if (updated?.confirmedValue != pending || updated.pendingValue != null || updated.requiresUserChoice) {
            throw ChatTurnException("Агент не подтвердил выбранный режим", notDispatched = true)
        }
        return applied
    }

    private suspend fun reconcile(
        chatId: String,
        session: Session,
        settings: SessionSettings,
        preferences: AcpPreferences,
    ): ChatSecurityMode? {
        val securityMode = settings.securityMode?.toDomain()
        return conversations.updateSecurityMode(chatId, session.key.engine.id, session.key.id) { previous ->
            val id = securityMode?.id ?: previous?.configId
            val fixed = id != null && managesSecurityMode(settings, preferences, id)
            ChatSecurityMode.reconcile(previous.takeUnless { fixed && securityMode != null }, securityMode)
                ?.let { if (fixed) it.copy(pendingValue = null) else it }
        }
    }

    private suspend fun observeUsage(
        chatId: String,
        session: Session,
        prepared: SessionSettingsPreparation? = null,
        preferences: AcpPreferences = emptyMap(),
        preferencesUnreadable: Boolean = false,
    ): Unit = observerLock.withLock {
        val previous = observers[chatId]
        if (previous?.session === session) {
            observers[chatId] = previous.copy(
                prepared = prepared ?: previous.prepared, preferences = preferences, preferencesUnreadable = preferencesUnreadable,
            )
            return@withLock
        }
        previous?.job?.cancel()
        mutableMcpServers.update { it + (chatId to session.state.value.mcpServers) }
        val job = appScope.launch {
            var savedSettings: SessionSettings? = null
            var saved: ContextWindowUsage? = null
            session.state.onEach { state ->
                observerLock.withLock {
                    if (observers[chatId]?.session === session) mutableMcpServers.update { it + (chatId to state.mcpServers) }
                }
                if (state.settings != savedSettings && state.status != SessionStatus.Closed && state.status != SessionStatus.Unavailable) {
                    val observer = observerLock.withLock { observers[chatId] }
                    if (observer?.session === session && !observer.preferencesUnreadable) observer.securityModeLock.withLock {
                        val latest = session.state.value.settings
                        reconcile(chatId, session, latest, observer.preferences)
                        savedSettings = latest
                    }
                }
                val usage = state.contextWindowUsage
                if (usage != null && usage != saved) observerLock.withLock {
                    if (observers[chatId]?.session === session) {
                        conversations.saveContextUsage(chatId, session.key, usage)
                        saved = usage
                    }
                }
            }.retryWhen { failure, _ ->
                if (failure !is DaoException) return@retryWhen false
                delay(1.seconds)
                true
            }.first { it.status == SessionStatus.Closed || it.status == SessionStatus.Unavailable }
            observerLock.withLock {
                if (observers[chatId]?.session === session) {
                    observers.remove(chatId)
                    mutableMcpServers.update { it - chatId }
                }
            }
        }
        observers[chatId] = UsageObserver(
            session, job, prepared = prepared, preferences = preferences, preferencesUnreadable = preferencesUnreadable,
        )
    }

    private suspend fun readPreferences(engineId: String): Result<AcpPreferences> {
        if (facade.availableEngines.value.none { it.id == engineId && it.connection == AiEngineConnection.ACP }) {
            return Result.success(emptyMap())
        }
        for (reader in preferenceReaders) {
            val result = reader.read(engineId)
            if (result.isFailure || result.getOrThrow().isNotEmpty()) return result
        }
        return Result.success(emptyMap())
    }

    private fun managesSecurityMode(settings: SessionSettings, preferences: AcpPreferences, selectorId: String): Boolean {
        if (preferences[AcpSettingKey.ConfigOption(selectorId)] is AcpSettingPreference.Fixed) return true
        return settings.options.none { it.id == selectorId } && selectorId.trimEnd(':') == "legacy:mode" &&
            preferences[AcpSettingKey.LegacyMode] is AcpSettingPreference.Fixed
    }

    private suspend fun connect(engineId: String): AiEngine {
        val key = facade.availableEngines.value.first { it.id == engineId }
        val engine = facade.acquireEngine(key)
        if (engine.state.value != AiEngineState.Ready) {
            engine.dispatch(AiEngineEvent.Connect)
            val state = withTimeoutOrNull(20.seconds) {
                engine.state.first { it != AiEngineState.Connecting && it != AiEngineState.NotInitialized }
            }
            check(state == AiEngineState.Ready) { "Engine did not connect" }
        }
        return engine
    }
}

internal fun SessionSettings.toDomain() = ChatEngineOptions(
    model?.toDomain(),
    reasoning?.takeIf { it.choices.isNotEmpty() }?.toDomain(),
    securityMode?.toDomain(),
)

private fun SessionSettings.Selector.toDomain() = ChatEngineOptions.Selector(
    id, current, choices.map { ChatEngineOptions.Choice(it.id, it.name, it.description, it.group, it.groupName) }, currentConfirmed,
)

private fun McpDelegatedConnectionState.toSession(): SessionMcpConnectionState = when (this) {
    McpDelegatedConnectionState.Unknown -> SessionMcpConnectionState.Unknown
    McpDelegatedConnectionState.Connected -> SessionMcpConnectionState.Connected
    McpDelegatedConnectionState.Disconnected -> SessionMcpConnectionState.Disconnected
}
