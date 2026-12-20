package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import io.github.aequicor.heartbeat.features.skillbuilder.data.entity.FrozenInputsEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class CandidateArchiveTest {

    private val original = Hypothesis("A", "task", throughRepeatLimit = 3)
    private val input = Experiment("p", hypotheses = listOf(original))
    private val rubric = Rubric(listOf(Criterion(title = "first"), Criterion(title = "second")))

    private fun result(version: Int, a: Double, b: Double) = ExecutionResult(
        id = "run-$version", environment = original.id, number = version, restored = true,
        variant = original.copy(version = version), scores = listOf(a, b), evidence = listOf("a", "b"),
        verification = ExecutionResult.Verification.Assessed, gate = Gate.Passed, weightedScore = 50 * (a + b),
    )

    @Test
    fun retainsComplementaryParentsAndDiscardsDominatedVersions() {
        val rows = listOf(result(1, 1.0, 0.5), result(2, 0.0, 1.0), result(3, 0.0, 0.5))
        val snapshot = ExecutionSnapshot(input, "hash", rubric = rubric, results = rows)
        assertEquals(listOf(1, 2), snapshot.candidateVersions(original.id))
        assertEquals(1, CandidateArchive(snapshot, original.id).parent?.version)
        assertEquals(3, snapshot.versions.count { it.number != null })
    }

    @Test
    fun anotherStrongParentIsTriedWhenTheFirstBranchFails() {
        val child = result(3, 0.0, 0.5).copy(variant = original.copy(version = 3, parentVersion = 1))
        val rows = listOf(result(1, 1.0, 0.5), result(2, 0.0, 1.0), child)
        val snapshot = ExecutionSnapshot(input, "hash", rubric = rubric, results = rows)
        assertEquals(2, CandidateArchive(snapshot, original.id).parent?.version)
    }

    @Test
    fun scoresCannotOverrideMissingEvidenceOrIncompleteRounds() {
        val rows = listOf(
            result(1, 0.5, 0.5), result(1, 0.5, 0.5).copy(number = 2),
            result(2, 1.0, 1.0).copy(number = 3, gate = Gate.Undetermined),
            result(2, 1.0, 1.0).copy(number = 4), result(3, 1.0, 1.0).copy(number = 5),
        )
        val snapshot = ExecutionSnapshot(input.copy(repeats = 2), "hash", rubric = rubric, results = rows)
        assertEquals(listOf(1), snapshot.candidateVersions(original.id))
    }

    @Test
    fun unsuccessfulChecksPreventPromotionAndStabilityEvenWithFullScores() {
        val plan = VerificationPlan(tests = "ui-test")
        val valid = VerificationOutcome("Тесты", true, "ok")
        val previous = result(1, 1.0, 1.0).copy(outcomes = listOf(valid))
        val next = previous.copy(id = "next", number = 2, outcomes = listOf(valid.copy(passed = false)))
        val snapshot = ExecutionSnapshot(
            input.copy(verificationPlan = plan), "hash", results = listOf(previous, next), rubric = rubric,
        )
        assertFalse(snapshot.isStable(original.id))
        assertEquals(null, snapshot.reviewedVariant(next))
        val confirmed = next.copy(outcomes = next.outcomes + valid.copy(attempt = 2))
        assertTrue(snapshot.copy(results = listOf(previous, confirmed)).isStable(original.id))
        assertEquals(plan, FrozenInputsEntity.decode(Json.encodeToString(FrozenInputsEntity.from(snapshot)))
            .experiment.verificationPlan)
        assertFalse(FrozenInputsEntity.decodeExperiment("""{"project":"p"}""").verificationPlan.active)
    }

    @Test
    fun candidateFeedbackListsTradeOffsWithoutDuplicatingTheHypothesisFormat() {
        val rows = listOf(result(1, 1.0, 0.5), result(2, 0.5, 1.0), result(3, 0.5, 0.5))
        val snapshot = ExecutionSnapshot(input, "hash", rubric = rubric, results = rows)

        val feedback = CandidateArchive(snapshot, original.id).feedback()

        assertTrue("Version 1 (1)" in feedback && "Version 2 (2)" in feedback)
        assertFalse("Version 3" in feedback)
        assertFalse(PromptTemplates.DescriptionRules in feedback)
    }

    @Test
    fun warnedResultWithSavedConfigurationRemainsApplicable() {
        val saved = mapOf("AGENTS.md" to "Исходные правила")
        val variant = original.copy(files = saved)
        val warned = result(1, 1.0, 1.0).copy(
            gate = Gate.Failed,
            variant = variant,
            evidence = listOf("Проверено частично"),
            artifacts = ExecutionResult.Artifacts(
                configurationBefore = saved,
                omittedFiles = true,
            ),
        )
        val snapshot = ExecutionSnapshot(
            input.copy(hypotheses = listOf(original)),
            "hash",
            rubric = rubric,
            results = listOf(warned),
        )

        assertTrue(snapshot.reviewedVariant(warned) == null)
        assertEquals(variant, snapshot.applicableVariant(warned))
    }
}
