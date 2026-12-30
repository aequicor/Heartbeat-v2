package io.github.aequicor.heartbeat.features.skillbuilder.data.entity

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SharedPreparation
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

@Serializable
internal data class FrozenInputsEntity(
    val experiment: Experiment,
    val rubric: Rubric = Rubric(),
    // Legacy fields are read but never written by the new format.
    val criteria: List<String>? = null,
    val rubricVersion: Int? = null,
    val availableChecks: List<String>? = null,
    val usesOriginalPrompt: Boolean = false,
    val independentTask: Experiment? = null,
    val repairCompilation: Boolean = false,
    val usesVariantPrompt: Boolean = false,
    val preparation: SharedPreparation? = null,
    val worktree: ExecutionSnapshot.Worktree? = null,
    val spentRounds: Map<String, Int> = mapOf(),
) {

    fun toDomain(fingerprint: String, id: String): ExecutionSnapshot =
        ExecutionSnapshot(
            experiment, fingerprint, id, rubric = rubric, availableChecks = availableChecks,
            spentRounds = spentRounds, worktree = worktree,
            usesOriginalPrompt = usesOriginalPrompt, independentTask = independentTask,
            repairCompilation = repairCompilation, usesVariantPrompt = usesVariantPrompt, preparation = preparation,
        )

    companion object {

        fun from(snapshot: ExecutionSnapshot): FrozenInputsEntity =
            FrozenInputsEntity(
                snapshot.inputs.forSnapshot(), snapshot.rubric, availableChecks = snapshot.availableChecks,
                usesOriginalPrompt = snapshot.usesOriginalPrompt,
                independentTask = snapshot.independentTask?.forSnapshot(),
                repairCompilation = snapshot.repairCompilation, usesVariantPrompt = snapshot.usesVariantPrompt,
                worktree = snapshot.worktree,
                preparation = snapshot.preparation, spentRounds = snapshot.spentRounds,
            )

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
                val decoded = Json.decodeFromJsonElement<FrozenInputsEntity>(migrated).withLegacyRubric()
                return decoded.copy(
                    experiment = decoded.experiment.forSnapshot(),
                    independentTask = decoded.independentTask?.forSnapshot(),
                )
            }
            val input = Json.decodeFromJsonElement<Experiment>(content.withRepeats())
            // Before criteria were stored explicitly, a nonblank line was a single criterion.
            val lines = input.expected.lines().filter(String::isNotBlank)
            return FrozenInputsEntity(
                input.forSnapshot(),
                legacyRubric(lines.ifEmpty { listOf("Выполнение исходной задачи") }, version = 1),
            )
        }

        private fun FrozenInputsEntity.withLegacyRubric(): FrozenInputsEntity =
            if (rubric.criteria.isEmpty() && criteria != null) {
                copy(
                    rubric = legacyRubric(criteria, rubricVersion ?: 2),
                    criteria = null,
                    rubricVersion = null,
                )
            } else {
                this
            }

        private fun legacyRubric(criteria: List<String>, version: Int): Rubric = Rubric(
            criteria = criteria.mapIndexed { index, title ->
                Criterion(
                    id = "legacy-${index + 1}",
                    title = title,
                    levels = List(Criterion.DefaultLevels) { "" },
                )
            },
            version = version,
        )
    }
}
