package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFont
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
internal class WorktreeSettingTest {

    @Test
    fun toggleOnlyChangesTheCheckoutAndLocksDuringExecution() = runDesktopComposeUiTest(560, 720) {
        val original = Experiment("project")
        var input by mutableStateOf(original)
        var busy by mutableStateOf(false)
        setContent {
            HbTheme {
                Box(Modifier.background(Color.White).padding(16.dp)) {
                    RunSettings(input, busy) { input = it }
                }
            }
        }
        val toggle = onNode(hasText("Запустить эксперимент в worktree") and hasClickAction())
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
        onNodeWithText("Если папка worktree изменится").assertExists()
        assertEquals(original.copy(runInWorktree = true), input)
        System.getenv("HEARTBEAT_WORKTREE_CAPTURE_DIR")?.let { output ->
            val file = File(output, "worktree.png")
            file.parentFile.mkdirs()
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { file.writeBytes(it.bytes) }
            }
        }
        busy = true
        toggle.assertIsNotEnabled()
        busy = false
        toggle.performClick()
        onNodeWithText("Если папка проекта изменится").assertExists()
        assertEquals(original, input)
    }

    @Test
    fun breakpointShowsLinkedDirectoryOnTheQueue() = runDesktopComposeUiTest(1120, 850) {
        val card = Hypothesis("Ревью", "Проверь", files = mapOf("AGENTS.md" to "edit"))
        val input = Experiment("p", hypotheses = listOf(card), runInWorktree = true, skipBaseline = true)
        val pending = ExecutionResult("run", card.id, 1, review = ExecutionResult.Review.Waiting)
        val tree = ExecutionSnapshot.Worktree("/project", "/tmp/heartbeat-worktree-example", "commit", setOf())
        val run = ExecutionSnapshot(input, "fingerprint", results = listOf(pending), worktree = tree)
        val view = SkillState(
            current = input, experiments = listOf(input), step = SkillState.Step.Queue, blocked = true,
            run = run, projects = listOf(SkillState.Project("p", "Heartbeat", tree.project)),
        )
        val dispatchers = testSkillDispatchers()
        setContent {
            HbTheme(fontFamily = HbAuroraFont()) {
                ComposeWindowOverlayHost { SkillScreen(view, dispatchers) {} }
            }
        }
        onNodeWithText("Папка для проверки · ${tree.path}").assertIsDisplayed()
        onNodeWithText("В папке Heartbeat").assertDoesNotExist()
        onNodeWithText("Продолжить исполнение").assertIsDisplayed()
        System.getenv("HEARTBEAT_WORKTREE_CAPTURE_DIR")?.let { output ->
            val file = File(output, "review.png")
            file.parentFile.mkdirs()
            Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).use { image ->
                checkNotNull(image.encodeToData()).use { file.writeBytes(it.bytes) }
            }
        }
    }
}
