package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.parseReplyMarkdown
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class AuroraUserMarkdownTest {

    @Test
    fun openingLineCodeIsRenderedAndCopiedAfterReloadWithoutChangingSource() = runDesktopComposeUiTest {
        val shorthand = "val n = compute()"
        val expression = "println(42)"
        val ordinary = "val keep = n"
        val languageInfo = "kotlin title=Test"
        val source = "Before\n\n```$shorthand\n```\n\n```$expression\n```\n\n```$languageInfo\n$ordinary\n```"
        val original = User("first", "10:45", source)
        val restored = Json.decodeFromString(User.serializer(), Json.encodeToString(User.serializer(), original))
        val shown = mutableStateOf(original, policy = referentialEqualityPolicy())
        setContent {
            val message = shown.value
            HbTheme(motion = HbMotionPreference.Reduced) {
                key(message.markdownContent) {
                    AuroraUserMarkdown(
                        message.text, message.markdownContent, touch = false, measureTimestampTail = false,
                    )
                }
            }
        }

        fun expectCode() {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(shorthand)).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText(shorthand).assertIsDisplayed()
            onNodeWithText(expression).assertIsDisplayed()
            onNodeWithText(ordinary).assertIsDisplayed()
            onNodeWithText(languageInfo).assertIsDisplayed()
        }

        expectCode()
        runOnIdle { shown.value = restored }
        expectCode()
        assertEquals(source, restored.text)
        val html = userMarkdownToClipboardHtml(restored.text, restored.markdownContent.available)
        assertContains(html, "<pre><code>$shorthand")
        assertContains(html, "<pre><code>$expression")
        assertContains(html, "<pre><code class=\"language-kotlin\">$ordinary")
        assertFalse(markdownToClipboardHtml(restored.text).contains("<pre><code>$shorthand"))

        val parsed = parseReplyMarkdown(source)
        assertEquals(parsed, assertNotNull(restored.markdownContent.available))
    }

    @Test
    fun acceptedLanguageTagsRemainLabelsAndAnAssignmentBecomesCode() {
        for (language in listOf("kotlin", "c++", "c#", "objective-c")) {
            val source = "```$language\n```"
            val block = assertIs<ReplyBlock.Code>(parseReplyMarkdown(source).blocks.single())
            assertEquals(language, block.language)
            assertNull(block.openingLineCodeRange(source))
        }

        val source = "```x=1\n```"
        val block = assertIs<ReplyBlock.Code>(parseReplyMarkdown(source).blocks.single())
        assertEquals("x=1", source.substring(assertNotNull(block.openingLineCodeRange(source))))
    }
}
