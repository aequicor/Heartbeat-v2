package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.AcpCreatedSessionResponse
import com.agentclientprotocol.model.AcpMethod.AgentMethods.V1
import com.agentclientprotocol.model.ModelId
import com.agentclientprotocol.model.SessionConfigId
import com.agentclientprotocol.model.SessionConfigOption
import com.agentclientprotocol.model.SessionConfigOptionCategory
import com.agentclientprotocol.model.SessionConfigOptionValue
import com.agentclientprotocol.model.SessionConfigSelectOptions
import com.agentclientprotocol.model.SessionId
import com.agentclientprotocol.model.SessionModeId
import com.agentclientprotocol.model.SessionModeState
import com.agentclientprotocol.model.SessionModelState
import com.agentclientprotocol.model.SetSessionConfigOptionRequest
import com.agentclientprotocol.model.SetSessionModeRequest
import com.agentclientprotocol.model.SetSessionModelRequest
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.protocol.invoke
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(UnstableApi::class)
internal class AcpSessionSettings(
    private val sessionId: SessionId,
    private val protocol: Protocol,
    private val lock: Any,
    private val publish: () -> Unit,
) {

    private var options: List<SessionConfigOption>? = null
    private var legacyModels: SessionModelState? = null
    private var legacyModes: SessionModeState? = null
    private var notifiedModeId: SessionModeId? = null
    private var modeUpdateRevision = 0L
    private var legacyModeConfirmed = true
    private var legacyModelConfirmed = true
    private val selectionMutex = Mutex()
    private val unconfirmed = mutableSetOf<String>()
    var current = SessionSettings()
        private set

    fun initialize(response: AcpCreatedSessionResponse) = synchronized(lock) {
        if (options == null) options = response.configOptions
        legacyModels = response.models
        legacyModes = response.modes?.let { it.copy(currentModeId = notifiedModeId ?: it.currentModeId) }
        refresh()
    }

    fun update(values: List<SessionConfigOption>) = synchronized(lock) {
        val previousMode = configuredMode
        options = values
        val mode = configuredMode
        // A modern mode change can supersede the legacy snapshot.
        if (mode != null && mode.currentValue != previousMode?.currentValue &&
            mode.currentValue.value != legacyModes?.currentModeId?.value
        ) {
            legacyModeConfirmed = false
        }
        unconfirmed.clear()
        refresh()
    }

    fun updateMode(id: SessionModeId) = synchronized(lock) {
        notifiedModeId = id
        modeUpdateRevision++
        legacyModeConfirmed = true
        legacyModes = legacyModes?.copy(currentModeId = id)
        refresh()
    }

    suspend fun select(id: String, value: Value, checkAvailable: () -> Unit): SessionSettings = selectionMutex.withLock {
        val legacySelection = synchronized(lock) {
            checkAvailable()
            val option = current.options.firstOrNull { it.id == id }
            if (option != null) {
                when (value) {
                    is Value.ChoiceId -> require(option.current is Value.ChoiceId && option.choices.any { it.id == value.id }) {
                        "Unknown choice for configuration option $id"
                    }
                    is Value.Toggle -> require(option.current is Value.Toggle) { "Configuration option $id is not a toggle" }
                }
                if (option.current == value && option.currentConfirmed) return@withLock current
                return@synchronized null
            }
            val selector = requireNotNull(listOfNotNull(current.model, current.securityMode).firstOrNull { it.id == id }) {
                "Unknown configuration option $id"
            }
            require(value is Value.ChoiceId && selector.choices.any { it.id == value.id }) {
                "Unknown choice for configuration option $id"
            }
            val isLegacyMode = selector === current.securityMode
            if (selector.current == value.id && selector.currentConfirmed) return@withLock current
            val modeRevision = if (isLegacyMode) {
                legacyModeConfirmed = false
                refresh()
                modeUpdateRevision
            } else {
                null
            }
            value.id to modeRevision
        }
        val legacyModeRevision = legacySelection?.second
        if (legacySelection != null && legacyModeRevision != null) {
            val modeId = SessionModeId(legacySelection.first)
            withinRequestTimeout { V1.SessionSetMode(protocol, SetSessionModeRequest(sessionId, modeId)) }
            return@withLock synchronized(lock) {
                // The response has no mode ID. Give any intervening notification precedence.
                if (modeUpdateRevision == legacyModeRevision) {
                    legacyModes = legacyModes?.copy(currentModeId = modeId)
                    legacyModeConfirmed = true
                    refresh()
                }
                checkAvailable()
                current
            }
        }
        try {
            withinRequestTimeout {
                if (legacySelection != null) {
                    val modelId = ModelId(legacySelection.first)
                    V1.SessionSetModel(protocol, SetSessionModelRequest(sessionId, modelId))
                    synchronized(lock) {
                        legacyModels = legacyModels?.copy(currentModelId = modelId)
                        legacyModelConfirmed = true
                        refresh()
                    }
                } else {
                    val wireValue = when (value) {
                        is Value.ChoiceId -> SessionConfigOptionValue.StringValue(value.id)
                        is Value.Toggle -> SessionConfigOptionValue.BoolValue(value.enabled)
                    }
                    val request = SetSessionConfigOptionRequest(
                        sessionId, SessionConfigId(id), wireValue,
                    )
                    update(V1.SessionSetConfigOption(protocol, request).configOptions)
                }
            }
        } catch (failure: Exception) {
            // A failed request can leave the cached value behind the agent's setting.
            synchronized(lock) {
                if (legacySelection == null) {
                    unconfirmed.add(id)
                } else {
                    legacyModelConfirmed = false
                }
                refresh()
            }
            throw failure
        }
        synchronized(lock) {
            checkAvailable()
            current
        }
    }

    private val configuredMode: SessionConfigOption.Select?
        get() = options.orEmpty().filterIsInstance<SessionConfigOption.Select>()
            .firstOrNull { it.category == SessionConfigOptionCategory.MODE }

    private fun refresh() {
        val configOptions = options.orEmpty().map { it.toOption(currentConfirmed = it.id.value !in unconfirmed) }
        val model = configOptions.firstSelector(SessionConfigOptionCategory.MODEL)
        val reasoning = configOptions.firstSelector(SessionConfigOptionCategory.THOUGHT_LEVEL)
        val legacyModel = legacyModels?.let { state ->
            SessionSettings.Selector(
                legacySelectorId(LegacyModelSelector), state.currentModelId.value,
                state.availableModels.map { SessionSettings.Choice(it.modelId.value, it.name) },
                currentConfirmed = legacyModelConfirmed,
            )
        }
        val securityMode = configOptions.firstSelector(SessionConfigOptionCategory.MODE)
            ?: legacyModes?.takeIf { it.availableModes.isNotEmpty() }?.let { state ->
                SessionSettings.Selector(
                    legacySelectorId(LegacyModeSelector),
                    state.currentModeId.value,
                    state.availableModes.map { SessionSettings.Choice(it.id.value, it.name, it.description) },
                    currentConfirmed = legacyModeConfirmed,
                )
            }
        current = SessionSettings(
            model ?: legacyModel,
            reasoning,
            securityMode,
            configOptions,
        )
        publish()
    }

    private fun legacySelectorId(base: String): String =
        generateSequence(base) { "$it:" }.first { id -> options.orEmpty().none { it.id.value == id } }

    private companion object {

        const val LegacyModelSelector = "legacy:model"
        const val LegacyModeSelector = "legacy:mode"
    }
}

@OptIn(UnstableApi::class)
private fun SessionConfigOption.toOption(currentConfirmed: Boolean): SessionSettings.Option = when (this) {
    is SessionConfigOption.Select -> SessionSettings.Option(
        id = id.value,
        name = name,
        description = description,
        category = category?.value,
        current = Value.ChoiceId(currentValue.value),
        choices = options.toChoices(),
        currentConfirmed = currentConfirmed,
    )
    is SessionConfigOption.BooleanOption -> SessionSettings.Option(
        id = id.value,
        name = name,
        description = description,
        category = category?.value,
        current = Value.Toggle(currentValue),
        currentConfirmed = currentConfirmed,
    )
}

private fun List<SessionSettings.Option>.firstSelector(category: SessionConfigOptionCategory): SessionSettings.Selector? =
    firstNotNullOfOrNull { option ->
        val current = option.current
        if (option.category == category.value && current is Value.ChoiceId) {
            SessionSettings.Selector(option.id, current.id, option.choices, option.currentConfirmed)
        } else {
            null
        }
    }

private fun SessionConfigSelectOptions.toChoices(): List<SessionSettings.Choice> = when (this) {
    is SessionConfigSelectOptions.Flat -> options.map {
        SessionSettings.Choice(it.value.value, it.name.ifBlank { it.value.value }, it.description)
    }
    is SessionConfigSelectOptions.Grouped -> groups.flatMap { group ->
        group.options.map {
            SessionSettings.Choice(it.value.value, it.name.ifBlank { it.value.value }, it.description, group.group.value, group.name)
        }
    }
}
