package io.github.aequicor.heartbeat.features.aistudio.domain.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.Session
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.AcpPreferences
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface ChatSessionPreparation {

    @Throwable(CancellationException::class)
    suspend fun prepareNew(session: Session, preferences: AcpPreferences): SessionSettingsPreparation

    @Throwable(CancellationException::class)
    suspend fun prepareExisting(session: Session, preferences: AcpPreferences): SessionSettingsPreparation

    fun inspectExisting(settings: SessionSettings, preferences: AcpPreferences): SessionSettingsPreparation

    fun inspectPrepared(settings: SessionSettings, previous: SessionSettingsPreparation): SessionSettingsPreparation
}
