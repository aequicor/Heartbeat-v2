package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.AgentChatState
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.QuoteMarker
import ru.aequicor.uikit.chat.rememberHostedAgentChatState
import ru.aequicor.uikit.components.ai_chat.AuroraPromptComposer

@OptIn(ExperimentalTestApi::class)
internal class HostedQuoteEditingTest {
    private val first = MessageReference("source", "same", sourceRevision = "101")
    private val second = first.copy(sourceRevision = "102")

    @Test
    fun acceptedQuotesReplaceExactlyTheOriginalRangeAndStopAfterTheLastCard() {
        val before = ChatDraft("AoldB", selection = TextRange(4, 1))
        val received = ChatDraft("A$QuoteMarker${QuoteMarker}oldB", listOf(first, second))
        val accepted = assertNotNull(before.acceptHostedQuotes(received))
        assertEquals("A\n$QuoteMarker\n$QuoteMarker\nB", accepted.text)
        assertEquals(TextRange(5), accepted.selection)
        assertEquals(HostedQuotePosition(4, 0), hostedQuoteInsertion(accepted))
        assertEquals("A\n$QuoteMarker\n$QuoteMarker\ninserted\nB", accepted.replace(accepted.selection,
            "inserted").text)
        assertEquals(listOf(first, second), accepted.quotes)
        assertFalse(first.sameHostedSource(second))
        assertNull(before.acceptHostedQuotes(received.copy(editingId = "other")))
        assertNull(before.acceptHostedQuotes(ChatDraft("changed$QuoteMarker", listOf(first))))
    }

    @Test
    fun restoredDraftKeepsAuthoredBreaksAndDirection() {
        val old = ChatDraft("A$QuoteMarker$QuoteMarker\r\n\r\nB", listOf(first, second), selection = TextRange(3, 1))
        val next = old.withHostedQuoteRows()
        assertEquals("A\n$QuoteMarker\n$QuoteMarker\r\n\r\nB", next.text)
        assertEquals(TextRange(5, 2), next.selection)
        assertSame(next, next.withHostedQuoteRows())
        val ordinary = Screen.Draft(text = "paste$QuoteMarker").hostedDraft(listOf(), listOf())
        assertEquals("paste\uFFFD", ordinary.text)
        assertTrue(ordinary.quotes.isEmpty())
    }

    @Test
    fun insertionAndDeletionRoundTripThroughHostedHistoryAndStayEditable() = runDesktopComposeUiTest(620, 360) {
        val before = ChatDraft("AB", selection = TextRange(1))
        val received = ChatDraft("A$QuoteMarker${QuoteMarker}B", listOf(first, second))
        val accepted = assertNotNull(before.acceptHostedQuotes(received))
        val originals = HostedQuoteHistory<String>()
        originals.remember(received.quotes, listOf("verified-101", "verified-102"))
        var incoming by mutableStateOf(before)
        var inserting by mutableStateOf(false)
        lateinit var model: AgentChatState
        setContent {
            HbTheme(appearance = HbAppearance.Light) {
                model = rememberHostedAgentChatState(ChatSnapshot("chat", draft = incoming), inserting) {
                    incoming = it
                }
                AuroraPromptComposer(model, {})
            }
        }
        val field = onNodeWithTag("chat-input").requestFocus()
        runOnIdle { inserting = true; incoming = accepted }
        waitForIdle()
        runOnIdle { inserting = false }
        val cards = onAllNodesWithTag("quote-card", useUnmergedTree = true)
        cards.assertCountEquals(2)
        assertEquals(accepted, model.draft)
        field.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        cards.assertCountEquals(0)
        assertEquals(before, model.draft)
        field.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Y) } }
        cards.assertCountEquals(2)
        assertEquals(accepted, model.draft)
        field.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionLeft) } }
        cards[1].assertIsSelected()
        field.performKeyInput { pressKey(Key.Backspace) }
        cards.assertCountEquals(1)
        assertEquals(listOf(first), incoming.quotes)
        field.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        cards.assertCountEquals(2)
        assertEquals("verified-102", originals.resolve(incoming.quotes.last()))
        assertNull(originals.resolve(second.copy()))
        field.performKeyInput { pressKey(Key.DirectionRight) }
        field.performTextInput("new")
        field.assertIsFocused()
        runOnIdle {
            assertEquals("A\n$QuoteMarker\n$QuoteMarker\nnew\nB", incoming.text)
            assertEquals(TextRange(9), incoming.selection)
        }
        originals.clear()
        assertNull(originals.resolve(first))
    }
}
