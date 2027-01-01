package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import java.io.File
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
internal class ApplyRefinementScreenTest {

    private val card = Hypothesis(
        "Вариант 2", "Задача", throughRepeatLimit = 2, version = 2, files = mapOf("AGENTS.md" to "v2"),
    )
    private val input = Experiment(
        "project", revision = 161, hypotheses = listOf(card), skipBaseline = true, quickHypothesisId = card.id,
        rubric = Rubric(listOf(Criterion(title = "Критерий"))),
    )
    private val rows = (2..4).map { number ->
        val variant = card.copy(
            version = number, name = "Вариант $number", files = mapOf("AGENTS.md" to "v$number"),
            refinedAfter = (number - 1).takeIf { number > 2 },
        )
        ExecutionResult(
            "row$number", card.id, number - 1, restored = true, variant = variant,
            artifacts = ExecutionResult.Artifacts(configurationBefore = mapOf("AGENTS.md" to null)),
        )
    }
    private val run = ExecutionSnapshot(input, "hash", results = rows, rubric = input.rubric)
    private val current = input.copy(
        revision = 163, quickHypothesisId = null, hypotheses = listOf(checkNotNull(rows.last().variant)),
        resumeSnapshotId = run.id,
    )
    private val state = SkillState(
        current = current, experiments = listOf(current), run = run, step = SkillState.Step.Comparison,
        requestedResult = "row3",
    )

    @Test
    fun selectedVersionOpensItsOwnPreview() = runDesktopComposeUiTest(1250, 900) {
        val dispatchers = testSkillDispatchers()
        setContent { HbTheme { ComposeWindowOverlayHost { SkillScreen(state, dispatchers) {} } } }
        onNodeWithText("После запуска настройки изменились", substring = true).assertDoesNotExist()
        onNodeWithText("Применить").assertIsEnabled().performClick()
        onNodeWithText("Применить гипотезу «Вариант 3» · v3?").assertIsDisplayed()
        System.getenv("HEARTBEAT_APPLY_CAPTURE")?.let { output ->
            Image.makeFromBitmap(onNode(isDialog()).captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { File(output).writeBytes(it.bytes) }
            }
        }
    }

    @Test
    fun manualChangesAndArchivedSeriesRemainBlocked() {
        val row = rows[1]
        fun eligible(value: SkillState) = canApplySkillResult(value, run, row, row.variant)
        assertFalse(eligible(state.copy(current = current.copy(prompt = "другая задача"))))
        assertFalse(eligible(state.copy(current = current.copy(hypotheses = listOf(card)))))
        assertFalse(eligible(state.copy(current = current.copy(resumeSnapshotId = null))))
        assertFalse(eligible(state.copy(run = run.copy(id = "new"))))
        assertFalse(eligible(state.copy(blocked = true)))
    }
}
