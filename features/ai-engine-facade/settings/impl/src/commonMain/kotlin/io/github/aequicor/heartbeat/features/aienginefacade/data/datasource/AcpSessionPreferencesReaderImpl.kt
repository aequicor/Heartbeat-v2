package io.github.aequicor.heartbeat.features.aienginefacade.data.datasource

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReadException
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReader
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aienginefacade.data.dao.EngineSettingsDao
import io.github.aequicor.heartbeat.features.aienginefacade.data.entity.AcpSessionPreferencesKey
import io.github.aequicor.heartbeat.features.aienginefacade.data.entity.decodeAcpPreferences
import kotlinx.serialization.json.Json
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AcpSessionPreferencesReaderImpl(private val dao: EngineSettingsDao) : AcpSessionPreferencesReader {

    @Throwable(CancellationException::class)
    override suspend fun read(engineId: String): Result<Map<AcpSettingKey, AcpSettingPreference>> = try {
        val preferences = dao.localSettingsFor(engineId)
            ?.let { Json.decodeFromString<Map<String, String>>(it)[AcpSessionPreferencesKey] }
            ?.let(::decodeAcpPreferences)
        Result.success(preferences.orEmpty())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(AcpSessionPreferencesReadException(failure))
    }
}
