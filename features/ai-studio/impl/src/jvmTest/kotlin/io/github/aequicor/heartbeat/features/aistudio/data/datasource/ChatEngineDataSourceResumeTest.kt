package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineEvent
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionListConfig
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionPage
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReader
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDao
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatConversationRecord
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatEntryRecord
import io.github.aequicor.heartbeat.features.aistudio.data.model.ChatTurnMessageRecord
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatAttachmentDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentCopyTarget
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentFile
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AttachmentLocation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatImage
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.Status
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatSecurityMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatEngineDataSourceResumeTest {

    @Test
    fun resumeReadsTheRegistryAndAppliesFixedSettingsToTheExistingSession() = runTest {
        val session = SettingsSession("a")
        var preferences: Map<AcpSettingKey, AcpSettingPreference> = mapOf()
        val reader = AcpSessionPreferencesReader { Result.success(preferences) }
        val source = ChatEngineDataSourceImpl(
            facade = SingleEngineFacade(session),
            attachments = UnusedAttachments,
            conversations = UnusedConversations,
            appScope = AppCoroutineScope(backgroundScope),
            delegatedServers = setOf(),
            preferenceReaders = setOf(reader),
            preparation = ChatSessionPreparationImpl(),
        )

        source.resume("chat", ENGINE_ID, session.key.id, "/work", applyEngineSettings = false)
        assertEquals(listOf<Pair<String, SessionSettings.Value>>(), session.changes)
        assertEquals("a", session.currentMode())

        preferences = mapOf(
            AcpSettingKey.ConfigOption("mode") to AcpSettingPreference.Fixed(SessionSettings.Value.ChoiceId("b")),
        )
        val updated = source.resume("chat", ENGINE_ID, session.key.id, "/work", applyEngineSettings = true)

        assertEquals(
            listOf<Pair<String, SessionSettings.Value>>("mode" to SessionSettings.Value.ChoiceId("b")),
            session.changes,
        )
        assertEquals("b", session.currentMode())
        assertEquals(Status.Confirmed, updated.settingsPreparation?.outcomes?.single()?.status)
    }

    private class SingleEngineFacade(private val session: SettingsSession) : AiEngineFacade {

        override val availableEngines = MutableStateFlow(listOf(EngineKey))
        override val engines = MutableStateFlow<Map<AiEngineKey, AiEngineState>>(
            mapOf(EngineKey to AiEngineState.Ready),
        )
        override fun getEngine(key: AiEngineKey): AiEngine = Engine(session)
        override suspend fun dispose() = Unit
    }

    private object EngineKey : AiEngineKey {
        override val id = ENGINE_ID
        override val name = "Engine"
        override val description = name
        override val connection = AiEngineConnection.ACP
    }

    private companion object {
        const val ENGINE_ID = "engine"
    }

    private class Engine(private val session: SettingsSession) : AiEngine {

        override val key = EngineKey
        override val state = MutableStateFlow<AiEngineState>(AiEngineState.Ready)
        override val sessions = MutableStateFlow<Map<SessionKey, SessionStatus>>(mapOf())

        override fun dispatch(event: AiEngineEvent) = Unit

        override suspend fun getListSessions(config: SessionListConfig): SessionPage = error("Unused")

        override suspend fun getOrCreateSession(config: SessionConfig, existing: SessionKey?): Session = session

        override suspend fun closeSession(key: SessionKey) = Unit

        override suspend fun dispose() = Unit
    }

    private class SettingsSession(initial: String) : Session {

        override val key = SessionKey(EngineKey, "session")

        val changes = mutableListOf<Pair<String, SessionSettings.Value>>()

        override val state = MutableStateFlow(
            SessionState(
                SessionStatus.Idle,
                MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY),
                settings = settings(initial, confirmed = true),
            ),
        )

        override fun dispatch(event: SessionEvent) = Unit

        override suspend fun selectSetting(id: String, value: SessionSettings.Value): SessionSettings {
            changes += id to value
            val next = settings((value as SessionSettings.Value.ChoiceId).id, confirmed = true)
            state.value = state.value.copy(settings = next)
            return next
        }

        fun currentMode(): String = (state.value.settings.options.single().current as SessionSettings.Value.ChoiceId).id

        private fun settings(mode: String, confirmed: Boolean) = SessionSettings(
            options = listOf(
                SessionSettings.Option(
                    id = "mode",
                    name = "Mode",
                    description = null,
                    category = null,
                    current = SessionSettings.Value.ChoiceId(mode),
                    choices = listOf(SessionSettings.Choice("a", "A"), SessionSettings.Choice("b", "B")),
                    currentConfirmed = confirmed,
                ),
            ),
        )
    }

    private object UnusedAttachments : ChatAttachmentDataSource {

        override suspend fun inspect(reference: String): AttachmentFile = error("Unused")

        override suspend fun copyClipboard(reference: String, target: AttachmentCopyTarget): AttachmentFile =
            error("Unused")

        override suspend fun reference(location: AttachmentLocation): String = error("Unused")

        override suspend fun copyToSession(
            location: AttachmentLocation.ManagedCopy,
            target: AttachmentCopyTarget,
        ): AttachmentLocation.ManagedCopy = error("Unused")

        override suspend fun discardCopy(location: AttachmentLocation.ManagedCopy) = error("Unused")

        override suspend fun read(reference: String, maxBytes: Int): Pair<String, ByteArray> = error("Unused")

        override suspend fun imageThumbnail(
            bytes: ByteArray, format: ChatImage, longestSide: Int,
        ): ByteArray? = error("Unused")
    }

    private object UnusedConversations : ChatConversationDao {

        override suspend fun find(sessionId: String): ChatConversationRecord? = null
        override fun observe(sessionId: String): Flow<ChatConversationRecord?> = error("Unused")
        override suspend fun bindEngineSession(chatId: String, engineId: String, sessionId: String): Boolean =
            error("Unused")

        override suspend fun rebindEngineSession(chatId: String, engineId: String, sessionId: String): Boolean =
            error("Unused")
        override suspend fun updateSecurityMode(
            chatId: String,
            engineId: String,
            engineSessionId: String?,
            transform: (ChatSecurityMode?) -> ChatSecurityMode?,
        ): ChatSecurityMode? = error("Unused")

        override suspend fun saveContextUsage(
            chatSessionId: String,
            engineSession: SessionKey,
            usage: io.github.aequicor.heartbeat.features.aiengine.api.session.ContextWindowUsage,
        ) = error("Unused")

        override suspend fun updateConfiguration(
            sessionId: String,
            expected: ChatConversationRecord,
            configuration: io.github.aequicor.heartbeat.features.aistudio.data.model.ChatConfigRecord,
        ): Boolean = error("Unused")

        override suspend fun save(sessionId: String, messages: List<ChatTurnMessageRecord>) = error("Unused")
        override suspend fun commitUserPrompt(
            sessionId: String,
            message: ChatTurnMessageRecord,
            expectedDraftRevision: String,
        ): ChatEntryRecord? = error("Unused")

        override suspend fun reserveRetry(
            sessionId: String, messageId: String, expectedFailedRevisionId: Long,
        ): ChatEntryRecord? = error("Unused")
        override suspend fun commitEditedRetry(
            sessionId: String,
            message: ChatTurnMessageRecord,
            expectedEditRevision: String,
        ): ChatEntryRecord? = error("Unused")
    }
}
