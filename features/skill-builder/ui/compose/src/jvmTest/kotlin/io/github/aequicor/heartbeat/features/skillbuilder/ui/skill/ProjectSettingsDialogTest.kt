package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProjectSettingsDialogTest {

    @Test
    fun addPublicAndPrivatePatternsBeforeSaving() = runDesktopComposeUiTest(900, 850) {
        var settings by mutableStateOf(ProjectSettings())
        var saved: ProjectSettings? = null
        setContent {
            val state = SkillState(
                projects = listOf(SkillState.Project("project", "Проект", "/example")),
                current = Experiment("project", prompt = "task"),
                projectSettingsOpen = true,
                projectSettings = settings,
            )
            HbTheme {
                ProjectSettingsDialog(state) { action ->
                    when (action) {
                        is SkillAction.AddProjectExclusion -> {
                            val rule = SnapshotExclusion(action.path, action.scope)
                            settings = ProjectSettings(settings.exclusions + rule)
                        }
                        SkillAction.SaveProjectSettings -> saved = settings
                        else -> error("Unexpected action $action")
                    }
                }
            }
        }
        val fields = onAllNodesWithContentDescription("Шаблон папки, например **/cache")
        fields[0].performTextInput("*/out")
        onNodeWithText("Сохранить").assertIsNotEnabled()
        onAllNodesWithText("Добавить")[0].performClick()
        fields[1].performTextInput("**/cache")
        fields[1].performKeyInput { pressKey(Key.Enter) }
        onNodeWithText("Сохранить").assertIsEnabled().performClick()
        runOnIdle {
            assertEquals(
                listOf(
                    SnapshotExclusion("*/out", SnapshotScope.Public),
                    SnapshotExclusion("**/cache", SnapshotScope.Private),
                ),
                saved?.exclusions,
            )
        }
    }
}
