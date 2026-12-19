package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.Status
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

internal class ChatSessionPreparationImplTest {

    @Test
    fun applyEngineSettingsUpdatesAnExistingSessionFromTheRegistry() = runTest {
        val session = SettingsSession("a")
        val preferences = mapOf<AcpSettingKey, AcpSettingPreference>(
            AcpSettingKey.ConfigOption("mode") to AcpSettingPreference.Fixed(SessionSettings.Value.ChoiceId("b")),
        )

        val result = ChatSessionPreparationImpl().prepareExisting(session, preferences)

        assertEquals(
            listOf<Pair<String, SessionSettings.Value>>("mode" to SessionSettings.Value.ChoiceId("b")),
            session.changes,
        )
        assertEquals("b", session.currentMode())
        assertEquals(Status.Confirmed, result.outcomes.single().status)
    }

    @Test
    fun applyEngineSettingsLeavesChatOwnedOptionsAlone() = runTest {
        val session = SettingsSession("a")
        val preferences = mapOf<AcpSettingKey, AcpSettingPreference>(
            AcpSettingKey.ConfigOption("mode") to AcpSettingPreference.InChat,
        )

        val result = ChatSessionPreparationImpl().prepareExisting(session, preferences)

        assertEquals(listOf<Pair<String, SessionSettings.Value>>(), session.changes)
        assertEquals("a", session.currentMode())
        assertEquals(0, result.outcomes.size)
    }

    private class SettingsSession(initial: String) : Session {

        override val key = SessionKey(
            object : AiEngineKey {
                override val id = "engine"
                override val name = "Engine"
                override val description = name
                override val connection = AiEngineConnection.ACP
            },
            "session",
        )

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
}
