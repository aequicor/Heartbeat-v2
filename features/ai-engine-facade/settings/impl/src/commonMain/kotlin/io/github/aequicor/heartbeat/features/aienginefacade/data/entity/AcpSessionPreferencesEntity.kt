package io.github.aequicor.heartbeat.features.aienginefacade.data.entity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean

internal const val AcpSessionPreferencesKey = "acpSessionPreferences"
internal const val ResponseFormatKey = "responseFormat"

@Serializable
internal data class AcpSessionPreferencesEntity(
    val version: Int,
    val settings: Map<String, Preference>,
) {

    @Serializable
    data class Preference(val type: String, val value: JsonPrimitive? = null)
}

internal fun decodeAcpPreferences(json: String): Map<AcpSettingKey, AcpSettingPreference> {
    val entity = Json.decodeFromString<AcpSessionPreferencesEntity>(json)
    require(entity.version == 1) { "Unsupported ACP preferences version" }
    return entity.settings.entries.associate { (id, preference) ->
        val key = when {
            id == "legacy:mode" -> AcpSettingKey.LegacyMode
            id == "legacy:model" -> AcpSettingKey.LegacyModel
            id.startsWith("option:") -> AcpSettingKey.ConfigOption(id.removePrefix("option:"))
            else -> error("Unknown ACP preference key")
        }
        val value = when (preference.type) {
            "chat" -> AcpSettingPreference.InChat
            "select" -> {
                val selected = requireNotNull(preference.value)
                require(selected.isString)
                AcpSettingPreference.Fixed(Value.ChoiceId(selected.content))
            }
            "boolean" -> {
                val selected = requireNotNull(preference.value)
                require(!selected.isString)
                AcpSettingPreference.Fixed(Value.Toggle(selected.boolean))
            }
            else -> error("Unknown ACP preference type")
        }
        key to value
    }
}

internal fun encodeAcpPreferences(preferences: Map<AcpSettingKey, AcpSettingPreference>): String {
    val settings = preferences.entries.associate { (key, preference) ->
        val id = when (key) {
            is AcpSettingKey.ConfigOption -> "option:${key.id}"
            AcpSettingKey.LegacyMode -> "legacy:mode"
            AcpSettingKey.LegacyModel -> "legacy:model"
        }
        val entry = when (preference) {
            AcpSettingPreference.InChat -> AcpSessionPreferencesEntity.Preference("chat")
            is AcpSettingPreference.Fixed -> when (val value = preference.value) {
                is Value.ChoiceId -> AcpSessionPreferencesEntity.Preference("select", JsonPrimitive(value.id))
                is Value.Toggle -> AcpSessionPreferencesEntity.Preference("boolean", JsonPrimitive(value.enabled))
            }
        }
        id to entry
    }
    return Json.encodeToString(AcpSessionPreferencesEntity(version = 1, settings = settings))
}
