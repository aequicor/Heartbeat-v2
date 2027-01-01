package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbIconButton
import io.github.aequicor.heartbeat.designsystem.components.HbListItem
import io.github.aequicor.heartbeat.designsystem.components.HbSettingsRow
import io.github.aequicor.heartbeat.designsystem.components.HbSwitch
import io.github.aequicor.heartbeat.designsystem.components.HbTable
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.components.HbTreeItem
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class UiKitRowsTest {

    @Test
    fun settingsControlUsesRowTitleAndRespectsDisabledState() = runDesktopComposeUiTest(320, 240) {
        var checked by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        setContent {
            HbTheme {
                HbSettingsRow(
                    title = "Автозапуск",
                    enabled = enabled,
                    control = { modifier ->
                        HbSwitch("", checked, { checked = it }, modifier, enabled)
                    },
                )
            }
        }

        val toggle = onNodeWithContentDescription("Автозапуск")
        toggle.assertIsOff().performClick()
        toggle.assertIsOn()
        runOnIdle { enabled = false }
        toggle.assertIsNotEnabled().performMouseInput { click(center) }
        toggle.assertIsOn()
    }

    @Test
    fun listTrailingActionNeverActivatesTheMainRow() = runDesktopComposeUiTest(320, 240) {
        val events = mutableListOf<String>()
        setContent {
            HbTheme {
                HbListItem(
                    onClick = { events += "open" },
                    trailing = {
                        HbIconButton("Свойства файла", { events += "properties" }) {
                            HbIcon(HbIconGlyph.More)
                        }
                    },
                ) {
                    HbText("components")
                }
            }
        }

        onNodeWithContentDescription("Свойства файла").performMouseInput { click(center) }
        onNodeWithText("components").performMouseInput { click(center) }
        assertEquals(listOf("properties", "open"), events)
    }

    @Test
    fun treeActivationAndBranchExpansionRemainIndependent() = runDesktopComposeUiTest(320, 240) {
        var open by mutableStateOf(false)
        var activations = 0
        var activatable by mutableStateOf(true)
        setContent {
            HbTheme {
                HbTreeItem(
                    label = "src",
                    depth = 2,
                    expanded = open,
                    onExpandedChange = { open = it },
                    onClick = if (activatable) ({ activations++ }) else null,
                    selected = true,
                    expandLabel = "Открыть ветку",
                    collapseLabel = "Закрыть ветку",
                )
            }
        }

        val row = onNodeWithText("src")
        row.assertIsSelected().performClick()
        onNodeWithContentDescription("Открыть ветку").performClick()
        onNodeWithContentDescription("Закрыть ветку").assertExists()
        assertEquals(1, activations)
        runOnIdle { activatable = false }
        row.performSemanticsAction(SemanticsActions.Collapse)
        runOnIdle { assertEquals(false, open) }
        row.performSemanticsAction(SemanticsActions.Expand)
        runOnIdle { assertEquals(true, open) }
        assertEquals(1, activations)
    }

    @Test
    fun tableIncludesHeaderInAccessibleCoordinatesButNotInCallbackIndex() = runDesktopComposeUiTest(480, 260) {
        val clicks = mutableListOf<Int>()
        setContent {
            HbTheme {
                HbTable(
                    columns = listOf("Файл", "Статус"),
                    rows = listOf(listOf("A.kt", "Готов"), listOf("B.kt", "Ошибка")),
                    onRowClick = { clicks += it },
                )
            }
        }

        val collection = SemanticsProperties.CollectionInfo
        val table = onNode(SemanticsMatcher.keyIsDefined(collection)).fetchSemanticsNode().config[collection]
        assertEquals(3, table.rowCount)
        assertEquals(2, table.columnCount)
        val cell = onNodeWithText("Ошибка", useUnmergedTree = true)
        val info = cell.fetchSemanticsNode().config[SemanticsProperties.CollectionItemInfo]
        assertEquals(2, info.rowIndex)
        assertEquals(1, info.columnIndex)
        onNode(hasClickAction() and hasText("Файл")).assertDoesNotExist()
        cell.performMouseInput { click(center) }
        assertEquals(listOf(1), clicks)
    }
}
