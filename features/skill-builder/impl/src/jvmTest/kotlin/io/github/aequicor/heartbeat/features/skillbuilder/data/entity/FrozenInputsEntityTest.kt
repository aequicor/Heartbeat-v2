package io.github.aequicor.heartbeat.features.skillbuilder.data.entity

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class FrozenInputsEntityTest {

    @Test
    fun readsLegacyCriteriaAsThreeLevelRubric() {
        val experiment = Json.encodeToString(Experiment("project"))
        val legacy = """{"experiment":$experiment,"criteria":["Первое","Второе"],"rubricVersion":2}"""

        val decoded = FrozenInputsEntity.decode(legacy)

        assertEquals(false, decoded.repairCompilation)
        assertEquals(2, decoded.rubric.criteria.size)
        assertEquals("Первое", decoded.rubric.criteria.first().title)
        assertEquals(3, decoded.rubric.criteria.first().levels.size)
        assertEquals(2, decoded.rubric.version)
    }

    @Test
    fun writesAndReadsRubricWithLevels() {
        val snapshot = ExecutionSnapshot(
            Experiment("project"),
            "fingerprint",
            id = "snapshot",
            repairCompilation = true,
            rubric = Rubric(
                listOf(Criterion(title = "A", levels = listOf("a", "b", "c"), weight = 1.25, gate = 3)),
                version = 3,
            ),
        )

        val encoded = Json.encodeToString(FrozenInputsEntity.from(snapshot))
        val decoded = FrozenInputsEntity.decode(encoded).toDomain("fingerprint", "snapshot")

        assertEquals(true, decoded.repairCompilation)
        assertEquals(3, decoded.rubric.version)
        assertEquals("A", decoded.rubric.criteria.single().title)
        assertEquals(1.25, decoded.rubric.criteria.single().weight)
        assertEquals(3, decoded.rubric.criteria.single().gate)
    }

    @Test
    fun readsPreCriteriaSnapshotFromExpectedLines() {
        val legacy = Json.encodeToString(Experiment("project", expected = "Первое\n\nВторое"))

        val decoded = FrozenInputsEntity.decode(legacy)

        assertEquals(listOf("Первое", "Второе"), decoded.rubric.criteria.map { it.title })
        assertEquals(1, decoded.rubric.version)
    }
}
