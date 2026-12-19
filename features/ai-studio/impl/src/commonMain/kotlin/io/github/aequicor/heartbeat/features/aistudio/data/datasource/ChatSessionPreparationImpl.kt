package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatSessionPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AcpPreferences
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.Outcome
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.Status
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.UnavailableReason
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.UnconfirmedReason
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class ChatSessionPreparationImpl : ChatSessionPreparation {

    @Throwable(CancellationException::class)
    override suspend fun prepareNew(session: Session, preferences: AcpPreferences): SessionSettingsPreparation =
        prepare(session, preferences, UnconfirmedReason.ChangedAfterApply)

    @Throwable(CancellationException::class)
    override suspend fun prepareExisting(session: Session, preferences: AcpPreferences): SessionSettingsPreparation =
        prepare(session, preferences, UnconfirmedReason.DifferentOnResume)

    private suspend fun prepare(
        session: Session,
        preferences: AcpPreferences,
        mismatch: UnconfirmedReason,
    ): SessionSettingsPreparation {
        val desired = fixedValues(preferences)
        val attempted = mutableMapOf<AcpSettingKey, UnconfirmedReason>()
        val names = mutableMapOf<AcpSettingKey, String>()
        while (true) {
            currentCoroutineContext().ensureActive()
            val settings = session.state.value.settings
            val advertised = availableOptions(settings)
            for (option in advertised) names[option.key] = option.name
            val (option, expected) = advertised.firstNotNullOfOrNull { option ->
                val expected = desired[option.key] ?: return@firstNotNullOfOrNull null
                (option to expected).takeIf {
                    option.key !in attempted && option.unavailable(expected) == null && !option.confirms(expected)
                }
            } ?: return inspect(settings, preferences, attempted, names, mismatch)
            attempted[option.key] = try {
                val response = session.selectSetting(option.id, expected)
                if (availableOptions(response).firstOrNull { it.key == option.key }?.confirms(expected) == true) {
                    UnconfirmedReason.ChangedAfterApply
                } else {
                    UnconfirmedReason.DifferentResponse
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                UnconfirmedReason.RequestFailed
            }
        }
    }

    override fun inspectExisting(settings: SessionSettings, preferences: AcpPreferences): SessionSettingsPreparation =
        inspect(settings, preferences, emptyMap(), emptyMap(), UnconfirmedReason.DifferentOnResume)

    override fun inspectPrepared(
        settings: SessionSettings,
        previous: SessionSettingsPreparation,
    ): SessionSettingsPreparation = inspect(
        settings,
        previous.preferences,
        previous.outcomes.mapNotNull { outcome ->
            (outcome.status as? Status.Unconfirmed)?.let { outcome.key to it.reason }
        }.toMap(),
        previous.outcomes.mapNotNull { outcome -> outcome.name?.let { outcome.key to it } }.toMap(),
        UnconfirmedReason.ChangedAfterApply,
    )

    private fun inspect(
        settings: SessionSettings,
        preferences: AcpPreferences,
        attempts: Map<AcpSettingKey, UnconfirmedReason>,
        names: Map<AcpSettingKey, String>,
        mismatch: UnconfirmedReason,
    ): SessionSettingsPreparation {
        val options = availableOptions(settings).associateBy { it.key }
        val outcomes = fixedValues(preferences).map { (key, expected) ->
            val option = options[key]
            val unavailable = if (option == null) UnavailableReason.MissingOption else option.unavailable(expected)
            val status = when {
                unavailable != null -> Status.Unavailable(unavailable)
                option?.confirms(expected) == true -> Status.Confirmed
                else -> Status.Unconfirmed(attempts[key] ?: mismatch)
            }
            Outcome(key, option?.name ?: names[key], expected, option?.current, status)
        }
        return SessionSettingsPreparation(settings, preferences, outcomes)
    }

    private fun fixedValues(preferences: AcpPreferences): Map<AcpSettingKey, Value> = buildMap {
        preferences.forEach { (key, preference) ->
            if (preference is AcpSettingPreference.Fixed) put(key, preference.value)
        }
    }

    private fun availableOptions(settings: SessionSettings): List<Option> {
        val options = settings.options.map {
            Option(AcpSettingKey.ConfigOption(it.id), it.id, it.name, it.current, it.choices, it.currentConfirmed)
        }
        val models = settings.options.mapIndexedNotNull { index, option ->
            options[index].takeIf { option.category == "model" }
        }
        val legacyModel = settings.model?.takeIf { selector -> settings.options.none { it.id == selector.id } }
        val legacyMode = settings.securityMode?.takeIf { selector -> settings.options.none { it.id == selector.id } }
        return buildList {
            addAll(models)
            legacyModel?.let { add(it.toOption(AcpSettingKey.LegacyModel, "Модель")) }
            addAll(options.filterNot { it in models })
            legacyMode?.let { add(it.toOption(AcpSettingKey.LegacyMode, "Режим агента")) }
        }
    }

    private fun SessionSettings.Selector.toOption(key: AcpSettingKey, name: String): Option =
        Option(key, id, name, Value.ChoiceId(current), choices, currentConfirmed)

    private data class Option(
        val key: AcpSettingKey,
        val id: String,
        val name: String,
        val current: Value,
        val choices: List<SessionSettings.Choice>,
        val confirmed: Boolean,
    ) {

        fun confirms(expected: Value): Boolean = confirmed && current == expected

        fun unavailable(expected: Value): UnavailableReason? = when (expected) {
            is Value.ChoiceId -> when {
                current !is Value.ChoiceId -> UnavailableReason.ChangedType
                choices.none { it.id == expected.id } -> UnavailableReason.MissingValue
                else -> null
            }
            is Value.Toggle -> if (current is Value.Toggle) null else UnavailableReason.ChangedType
        }
    }
}
