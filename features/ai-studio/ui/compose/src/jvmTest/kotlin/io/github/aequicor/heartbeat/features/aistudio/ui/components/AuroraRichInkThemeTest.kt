package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeHighlight
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeLine
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlinx.coroutines.runBlocking
import ru.aequicor.uikit.workspace.WorkspaceColorsRoles

@OptIn(ExperimentalTestApi::class)
internal class AuroraRichInkThemeTest {
    @Test
    fun preparedSyntaxAndInlineInkFollowTheCurrentTheme() = runDesktopComposeUiTest(320, 240) {
        var dark by mutableStateOf(false)
        var comment = Color.Unspecified
        var background = Color.Unspecified
        var palette: WorkspaceColorsRoles? = null
        setContent {
            HbTheme(appearance = if (dark) HbAppearance.Dark else HbAppearance.Light) {
                val ink = currentMessageRichInk()
                SideEffect {
                    comment = ReplyCodeKind.Comment.codeHighlightStyle(ink.syntax).color
                    background = ink.codeBackground
                    palette = ink.syntax
                }
            }
        }
        waitForIdle()
        val lightComment = comment
        val lightBackground = background
        val lightPalette = checkNotNull(palette)
        runOnIdle { dark = true }
        waitForIdle()
        assertNotEquals(lightComment, comment)
        assertNotEquals(lightBackground, background)
        val darkPalette = checkNotNull(palette)
        val line = ReplyCodeLine("x", listOf(ReplyCodeHighlight(0, 1, ReplyCodeKind.Comment)))
        val (lightCode, darkCode) = runBlocking {
            val first = prepareAuroraCode("x", listOf(line), previous = null, colors = lightPalette)
            first to prepareAuroraCode("x", listOf(line), previous = first, colors = darkPalette)
        }
        assertNotEquals(lightCode.lines.single().spanStyles.single().item.color,
            darkCode.lines.single().spanStyles.single().item.color)
    }
}
