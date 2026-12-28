package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
internal class ComposerResidualLayoutTest : ComposerListFixture() {
    @Test
    fun eachParentKeepsItsColumnInTheBubbleAndPassiveDraft() = runDesktopComposeUiTest(900, 760) {
        val source = "1. А\n   i. один\n   ii. два\n   viii. восемь\n2. Б\n   а) первый\n   б) второй"
        val user = User("item", "12:00", source)
        val state = TextFieldState(source)
        setContent {
            HbTheme {
                Column {
                    Column(Modifier.width(700.dp).testTag("bubble")) {
                        AuroraUserMarkdown(source, user.markdownContent, touch = false, measureTimestampTail = false)
                    }
                    AuroraMarkdownField(
                        state, {}, touch = false, canSend = true, maxTextHeight = 350.dp, focused = false,
                        referenceDraftId = "test", referenceProjectId = null, references = null,
                        onAction = {}, modifier = Modifier.width(700.dp),
                    )
                }
            }
        }
        waitUntil(timeoutMillis = 5000) {
            onAllNodesWithText("восемь", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val origin = onNodeWithTag("bubble").fetchSemanticsNode().boundsInRoot.left
        val layout = onNodeWithContentDescription("Сообщение").layout()
        fun x(word: String) = layout.getCursorRect(source.indexOf(word)).left
        for (word in listOf("один", "два", "восемь", "первый", "второй")) {
            val bounds = onNodeWithText(word, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(x(word), bounds.left - origin, 1f, word)
        }
        assertEquals(x("один"), x("восемь"), 1f)
        assertEquals(x("первый"), x("второй"), 1f)
        assertTrue(x("один") > x("первый"))
    }

    @Test
    fun editingAnInlineSpanLeavesTheCodeCardIntact() {
        val body = "import kotlin.test.assertFailsWith"
        val source = "```kotlin\n$body\n```\nДо `$body` после"
        withList(source, source.indexOf(body) + 4) { field, state ->
            val initial = field.layout()
            val x = initial.getLineLeft(1).toInt()
            val first = field.captureToImage().toPixelMap()
            val middle = initial.getCursorRect(source.indexOf(body)).center.y.toInt()
            assertTrue(x > 0)
            assertEquals(HbAuroraColors.WorkHover, first[first.width - 24, middle])
            state.edit { selection = TextRange(source.lastIndexOf(body) + 4) }
            val updated = field.layout()
            val second = field.captureToImage().toPixelMap()
            val text = updated.layoutInput.text
            assertTrue("kotlin" in text && "`$body`" in text)
            assertEquals(initial.getLineTop(1), updated.getLineTop(1), 1f)
            assertEquals(initial.getLineLeft(1), updated.getLineLeft(1), 1f)
            val offsets = text.spanStyles.filter { it.item.fontFamily != null }
            assertTrue(offsets.any { text.text.indexOf(body) in it.start until it.end })
            assertTrue(offsets.none { text.text.lastIndexOf(body) in it.start until it.end })
            val yRange = updated.getLineTop(1).toInt() until updated.getLineBottom(1).toInt()
            val gutter = (0 until x - 3).flatMap { col -> yRange.map { y -> second[col, y] } }
            assertTrue(gutter.distinct().size > 2)
            for (col in 0 until x) for (y in yRange) assertEquals(first[col, y], second[col, y])
            assertEquals(HbAuroraColors.WorkHover, second[second.width - 24, middle])
            assertEquals(source, state.text.toString())
        }
    }
}
