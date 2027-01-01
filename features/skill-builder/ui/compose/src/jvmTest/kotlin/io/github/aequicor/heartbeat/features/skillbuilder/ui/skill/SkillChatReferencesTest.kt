package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.designsystem.theme.HbPalette
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.QuoteMarker
import ru.aequicor.uikit.theme.AuroraPalette

@OptIn(ExperimentalTestApi::class)
internal class SkillChatReferencesTest {
    @Test
    fun assistantPinsDismissesSendsAndFollowsTheAcknowledgedReply() = runDesktopComposeUiTest(1060, 730) {
        val experiment = Experiment("project", prompt = "Вопрос", engine = "test")
        val source = SkillState.AssistantMessage(id = "source", text = "Готово **два** этапа")
        val previous = SkillState.AssistantMessage(
            id = "previous", text = "> Готово **два** этапа\n\nПродолжай", user = true,
        )
        var chat by mutableStateOf(SkillState.AssistantChat(messages = listOf(source, previous)))
        val dispatchers = testSkillDispatchers()
        val sent = mutableListOf<SkillAction.Assistant.Send>()
        setContent {
            HbTheme {
                HbPalette(AuroraPalette.Monochrome) {
                    val state = SkillState(current = experiment, assistantOpen = true, assistant = chat)
                    AssistantLayout(state, dispatchers, { action ->
                        if (action is SkillAction.Assistant.Send) {
                            sent.add(action)
                            val next = SkillState.AssistantMessage(id = "new", text = action.text, user = true)
                            chat = chat.copy(messages = chat.messages + next)
                        }
                    }, {}) {}
                }
            }
        }

        fun reply() {
            onNodeWithTag("message-text-source").performMouseInput { rightClick(Offset(12f, center.y)) }
            onNodeWithText("Ответить").performClick()
            onNodeWithTag("chat-reply").assertIsDisplayed()
        }
        val editor = onNodeWithTag("chat-input")
        editor.performTextInput("Продолжай")
        reply()
        onNodeWithTag("reply-remove").performClick()
        onNodeWithTag("chat-reply").assertDoesNotExist()
        reply()
        editor.performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(previous.text, sent.single().text)
        onNodeWithTag("chat-reply").assertDoesNotExist()
        onNodeWithTag("message-reply").assertIsDisplayed().performClick()
        onNodeWithTag("message-text-source").assertIsDisplayed()
    }

    @Test
    fun quoteSurvivesTypingInAHypothesisWithoutSendingTheObjectMarker() = runDesktopComposeUiTest(710, 670) {
        val answer = "Вторая проверка готова"
        var card by mutableStateOf(Hypothesis("Карточка", "Задача", conversation = listOf(
            Hypothesis.Exchange("Статус", answer),
        )))
        val dispatchers = testSkillDispatchers()
        val references = SkillChatReferences()
        var instruction = ""
        setContent {
            HbTheme {
                HostedHypothesisChat(
                    card, null, references, dispatchers, { card = it }, { instruction = card.draft.orEmpty() },
                    {}, {}, Modifier.fillMaxSize(),
                )
            }
        }

        val text = onNodeWithTag("message-text-exchange-0-agent")
        text.performMouseInput {
            moveTo(Offset(1f, center.y))
            press()
            moveTo(Offset(64f, center.y))
            release()
        }
        waitForIdle()
        text.performMouseInput { rightClick(Offset(6f, center.y)) }
        onNodeWithText("Цитировать").performClick()
        val quote = onNodeWithTag("quote-card", useUnmergedTree = true)
        quote.assertIsDisplayed()
        val editor = onNodeWithTag("chat-input")
        editor.performTextInput("Уточни")
        quote.assertIsDisplayed()
        editor.performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertTrue(instruction.contains("> Вторая"), instruction)
        assertTrue(instruction.endsWith("Уточни"), instruction)
        assertFalse(QuoteMarker in instruction)
    }

    @Test
    fun contextIsAddedOnlyAfterTheExplicitSendAction() {
        val references = SkillChatReferences()
        val value = ChatDraft("Дальше", replyTo = MessageReference("source", "Строка 1\nСтрока 2"))
        assertEquals("Дальше", references.edit(value))
        assertEquals("> Строка 1\n> Строка 2\n\nДальше", references.send(value, listOf()))
        assertEquals("Дальше", references.send(value.copy(replyTo = null), listOf()))
    }
}
