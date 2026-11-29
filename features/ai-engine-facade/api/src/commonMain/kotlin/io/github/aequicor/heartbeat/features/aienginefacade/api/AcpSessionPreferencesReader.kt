package io.github.aequicor.heartbeat.features.aienginefacade.api

import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public fun interface AcpSessionPreferencesReader {

    /** Reads the saved engine instance. Absence of preferences is a successful empty map. */
    @Throwable(CancellationException::class)
    public suspend fun read(engineId: String): Result<Map<AcpSettingKey, AcpSettingPreference>>
}
