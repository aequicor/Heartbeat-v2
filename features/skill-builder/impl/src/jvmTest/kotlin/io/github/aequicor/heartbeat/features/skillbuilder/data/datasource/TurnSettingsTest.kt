package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineConnection
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.HistorySyncStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindow
import io.github.aequicor.heartbeat.features.aiengine.api.session.MessageWindowCursor
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionEvent
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionKey
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Choice
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Selector
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionState
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionStatus
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

class TurnSettingsTest {

    @Test
    fun configuresProfileWithoutSecurityMode() = runBlocking {
        val session = FakeSession(settings())

        val result = session.configureProfile(
            EngineProfile("dsh", model = "model-2", effort = "high"),
            preview = false,
        )

        assertEquals("model-2", result.model?.current)
        assertEquals("high", result.reasoning?.current)
        assertNull(result.securityMode)
        assertFalse(supportsProjectWrite(result))
    }

    @Test
    fun isolatedBuildReviewerUsesReadOnlyOrStandardModeAndNeverFullAccess() = runBlocking {
        val choices = listOf(Choice("danger-full-access", "Full"), Choice("default", "Default"))
        val mode = Selector("mode", "danger-full-access", choices)
        val reviewer = EngineProfile("acp")
        val session = FakeSession(settings(mode))
        assertFailsWith<IllegalStateException> { session.configureProfile(reviewer, preview = false) }
        val standard = session.configureProfile(reviewer, preview = false, isolatedReview = true)
        assertEquals("default", standard.securityMode?.current)
        val mixed = FakeSession(settings(mode.copy(choices = choices + readOnly.choices)))
        val restricted = mixed.configureProfile(reviewer, preview = false, isolatedReview = true)
        assertEquals("read-only", restricted.securityMode?.current)
        val privileged = FakeSession(settings(mode.copy(choices = choices.take(1))))
        assertFailsWith<IllegalStateException> {
            privileged.configureProfile(reviewer, preview = false, isolatedReview = true)
        }
        Unit
    }

    @Test
    fun previewSwitchesToTheReadOnlyModeAnyAgentAdvertises() = runBlocking {
        // An agent starts in its first mode and offers the others.
        fun session(vararg modes: String) = FakeSession(
            settings(Selector("mode", modes.first(), modes.map { Choice(it, it) })),
        )

        val plan = session("yolo", "build", "plan").configureProfile(EngineProfile("acp"), preview = true)

        assertEquals("plan", plan.securityMode?.current)
        assertTrue(plan.securityMode?.currentConfirmed == true)
        assertTrue(supportsProjectWrite(plan))
        val ask = session("code", "ask").configureProfile(EngineProfile("acp"), preview = true)
        assertEquals("ask", ask.securityMode?.current)
    }

    @Test
    fun previewIgnoresModeFromPreviousEngineWhenNewEngineOffersNone() = runBlocking {
        val session = FakeSession(settings())

        val result = session.configureProfile(
            EngineProfile("dsh", model = "model-2", mode = "workspace-write"),
            preview = true,
        )

        assertEquals("model-2", result.model?.current)
        assertNull(result.securityMode)
    }

    @Test
    fun executionRejectsRequestedModeWhenEngineOffersNone() {
        val failure = assertFailsWith<IllegalStateException> {
            runBlocking {
                FakeSession(settings()).configureProfile(
                    EngineProfile("dsh", mode = "workspace-write"),
                    preview = false,
                )
            }
        }

        assertEquals("Движок не поддерживает выбранный режим доступа. Выберите настройки агента.", failure.message)
    }

    @Test
    fun previewShowsOnlyAdvertisedOptionsButExecutionRejectsUnknownValues() = runBlocking {
        val profile = EngineProfile("acp", options = mapOf("removed-option" to "true"))
        val session = FakeSession(settings())
        val offered = session.configureProfile(profile, preview = true)
        assertTrue(offered.options.isEmpty())
        assertFailsWith<IllegalStateException> { session.configureProfile(profile, preview = false) }
        Unit
    }

    @Test
    fun configuresExplicitModeAndKeepsItConfirmed() = runBlocking {
        val session = FakeSession(settings(mode = readOnly))

        val result = session.configureProfile(
            EngineProfile("acp", model = "model-2", mode = "workspace-write"),
            preview = false,
        )

        assertEquals("workspace-write", result.securityMode?.current)
        assertTrue(result.securityMode?.currentConfirmed == true)
        assertTrue(supportsProjectWrite(result))
    }

    @Test
    fun turnVerificationAcceptsEngineWithoutSecurityMode() {
        verifyTurnSettings(sessionState(settings()), settings())
    }

    @Test
    fun turnVerificationStopsWhenModeAppearsAfterEngineOfferedNone() {
        val failure = assertFailsWith<IllegalStateException> {
            verifyTurnSettings(sessionState(settings(mode = readOnly)), settings())
        }

        assertEquals("Движок изменил режим доступа. Исполнение остановлено.", failure.message)
    }

    @Test
    fun turnVerificationStopsWhenConfirmedModeIsMissing() {
        val failure = assertFailsWith<IllegalStateException> {
            verifyTurnSettings(sessionState(settings()), settings(mode = readOnly))
        }

        assertEquals("Движок перестал подтверждать режим.", failure.message)
    }

    @Test
    fun turnVerificationAcceptsUnchangedMode() {
        verifyTurnSettings(sessionState(settings(mode = readOnly)), settings(mode = readOnly))
    }

    @Test
    fun turnVerificationStopsWhenModeChanges() {
        val actual = settings(mode = readOnly).withSelected("mode", Value.ChoiceId("workspace-write"))

        val failure = assertFailsWith<IllegalStateException> {
            verifyTurnSettings(sessionState(actual), settings(mode = readOnly))
        }

        assertEquals("Режим изменился. Исполнение остановлено.", failure.message)
    }

    @Test
    fun projectWriteRequiresWritableModeChoice() {
        assertFalse(supportsProjectWrite(settings()))
        assertTrue(supportsProjectWrite(settings(mode = readOnly)))
    }

    private class FakeSession(initial: SessionSettings) : Session {

        private val mutable = MutableStateFlow(sessionState(initial))

        override val key = SessionKey(EngineKey, "session")

        override val state = mutable.asStateFlow()

        override fun dispatch(event: SessionEvent) = Unit

        override suspend fun selectSetting(id: String, value: String): SessionSettings =
            selectSetting(id, Value.ChoiceId(value))

        override suspend fun selectSetting(id: String, value: Value): SessionSettings {
            val next = mutable.value.settings.withSelected(id, value)
            mutable.value = mutable.value.copy(settings = next)
            return next
        }
    }

    private object EngineKey : AiEngineKey {

        override val id = "fake"

        override val name = "Fake"

        override val description = "Fake engine"

        override val connection = AiEngineConnection.ACP
    }

}

private val readOnly = Selector(
    "mode",
    "read-only",
    listOf(
        Choice("read-only", "Только чтение"),
        Choice("workspace-write", "Запись в рабочей области"),
    ),
)

private fun settings(mode: Selector? = null): SessionSettings = SessionSettings(
    model = Selector(
        "model",
        "model-1",
        listOf(Choice("model-1", "Model 1"), Choice("model-2", "Model 2")),
    ),
    reasoning = Selector(
        "reasoning",
        "low",
        listOf(Choice("low", "Low"), Choice("high", "High")),
    ),
    securityMode = mode,
)

private fun sessionState(settings: SessionSettings): SessionState = SessionState(
    SessionStatus.Idle,
    MessageWindow(listOf(), MessageWindowCursor(), HistorySyncStatus.LOCAL_ONLY),
    settings,
)

private fun SessionSettings.withSelected(id: String, value: Value): SessionSettings = copy(
    model = selected(model, id, value),
    reasoning = selected(reasoning, id, value),
    securityMode = selected(securityMode, id, value),
    options = options.map { option ->
        if (option.id == id) option.copy(current = value, currentConfirmed = true) else option
    },
)

private fun selected(selector: Selector?, id: String, value: Value): Selector? {
    if (selector == null || selector.id != id) return selector
    check(value is Value.ChoiceId)
    return selector.copy(current = value.id, currentConfirmed = true)
}
