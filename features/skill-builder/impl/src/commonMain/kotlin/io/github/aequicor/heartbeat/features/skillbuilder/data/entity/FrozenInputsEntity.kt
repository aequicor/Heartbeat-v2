package io.github.aequicor.heartbeat.features.skillbuilder.data.entity

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

@Serializable
internal data class FrozenInputsEntity(
    val experiment: Experiment,
    val criteria: List<String>,
    val rubricVersion: Int,
) {

    fun toDomain(fingerprint: String, id: String): ExecutionSnapshot =
        ExecutionSnapshot(experiment, fingerprint, id, criteria = criteria, rubricVersion = rubricVersion)

    companion object {

        fun from(snapshot: ExecutionSnapshot): FrozenInputsEntity =
            FrozenInputsEntity(snapshot.inputs, snapshot.criteria, snapshot.rubricVersion)

        private const val LegacyRepeats = 2

        private fun JsonObject.withRepeats(): JsonObject =
            if ("repeats" in this) this else JsonObject(this + ("repeats" to JsonPrimitive(LegacyRepeats)))

        fun decodeExperiment(json: String): Experiment =
            Json.decodeFromJsonElement(Json.parseToJsonElement(json).jsonObject.withRepeats())

        fun decode(json: String): FrozenInputsEntity {
            val content = Json.parseToJsonElement(json).jsonObject
            val frozen = content["experiment"]
            if (frozen != null) {
                val migrated = JsonObject(content + ("experiment" to frozen.jsonObject.withRepeats()))
                return Json.decodeFromJsonElement(migrated)
            }
            val input = Json.decodeFromJsonElement<Experiment>(content.withRepeats())
            // Before criteria were stored explicitly, a nonblank line was a single criterion.
            val lines = input.expected.lines().filter(String::isNotBlank)
            return FrozenInputsEntity(input, lines.ifEmpty { listOf("Выполнение исходной задачи") }, 1)
        }
    }
}
