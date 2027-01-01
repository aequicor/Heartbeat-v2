package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import kotlin.test.assertTrue
import ru.aequicor.uikit.workspace.WorkspaceColors

@OptIn(ExperimentalTestApi::class)
internal open class ComposerListFixture {
    protected var codeSurface: Color = Color.Unspecified
    protected fun SemanticsNodeInteraction.key(key: Key, modifier: Key? = null, extra: Key? = null) {
        performKeyInput {
            if (modifier != null) keyDown(modifier)
            if (extra != null) keyDown(extra)
            pressKey(key)
            if (extra != null) keyUp(extra)
            if (modifier != null) keyUp(modifier)
        }
    }

    protected fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    protected fun withList(
        text: String,
        caret: Int = text.length,
        verify: (SemanticsNodeInteraction, TextFieldState) -> Unit,
    ) = runDesktopComposeUiTest(800, 480) {
        val state = TextFieldState(text, TextRange(caret))
        setContent {
            HbTheme {
                codeSurface = WorkspaceColors.current.WorkHover
                AuroraMarkdownField(
                    state, {}, touch = false, canSend = true, maxTextHeight = 360.dp, focused = true,
                    referenceDraftId = "test", referenceProjectId = null, references = null, onAction = {},
                    modifier = Modifier.width(560.dp),
                )
            }
        }
        val field = onNodeWithContentDescription("Сообщение")
        field.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        verify(field, state)
    }
}
