@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.ChatSnapshot
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.UserMessage

class HostedSkillChatMappingTest {
    @Test
    fun typingKeepsHistoryAndDecodedImagesWhileAttachmentsAndTurnsCanChange() =
        runDesktopComposeUiTest(320, 240) {
            val entry = Hypothesis.Exchange("Вопрос", "Ответ", listOf())
            var draft by mutableStateOf(Hypothesis(
                id = "experiment", name = "H", prompt = "P",
                draft = "Hi", conversation = listOf(entry), images = mapOf("image.png" to "aGVsbG8="),
            ))
            val assistant = AssistantDraft()
            val message = SkillState.AssistantMessage(id = "a", text = "Ответ")
            val state = SkillState(
                current = Experiment("project", prompt = "Задача", engine = "test"),
                assistant = SkillState.AssistantChat(messages = listOf(message)),
            )
            lateinit var hypothesis: ChatSnapshot
            lateinit var conversation: ChatSnapshot
            setContent {
                val next = rememberHypothesisSnapshot(draft, null)
                val index = remember(state.assistant.messages) { AssistantMessageIndex(state.assistant.messages) }
                val chat = rememberAssistantSnapshot(state, assistant, false, setOf(), index)
                SideEffect {
                    hypothesis = next
                    conversation = chat
                }
            }
            waitForIdle()
            val original = hypothesis
            val assistantHistory = conversation.messages
            val bytes = checkNotNull(original.draft.files.single().bytes)
            runOnIdle {
                draft = draft.copy(draft = "Longer text")
                assistant.text = "Another draft"
            }
            runOnIdle {
                assertEquals("Longer text", hypothesis.draft.text)
                assertEquals(hypothesis.draft.text.length, hypothesis.draft.selection.end)
                assertEquals("Another draft", conversation.draft.text)
                assertSame(bytes, hypothesis.draft.files.single().bytes)
                assertSame(original.messages, hypothesis.messages)
                assertSame(assistantHistory, conversation.messages)
                draft = draft.copy(images = mapOf("image.png" to "d29ybGQ="))
            }
            runOnIdle {
                assertEquals("world", hypothesis.draft.files.single().bytes?.decodeToString())
                assertSame(original.messages, hypothesis.messages)
                draft = draft.copy(conversation = listOf(entry, entry.copy(response = "Продолжение")))
            }
            runOnIdle {
                assertEquals("Продолжение", hypothesis.messages.last().text)
                draft = draft.copy(id = "next", draft = "", conversation = listOf(), images = mapOf())
            }
            runOnIdle {
                assertEquals("hypothesis-next", hypothesis.chatId)
                assertTrue(hypothesis.messages.isEmpty())
                assertTrue(hypothesis.draft.files.isEmpty())
                assertEquals(0, hypothesis.draft.selection.end)
            }
        }

    @Test
    fun hypothesisDraftRetainsManagedAndLegacyAttachmentsWhenTextChanges() {
        val attachment = PromptAttachment(id = "f", name = "file.txt", managedPath = "skill-builder/test/file.txt")
        val original = Hypothesis(name = "H", prompt = "P", draft = "old", fileAttachments = listOf(attachment),
            attachments = mapOf("old.txt" to "text"), images = mapOf("old.png" to "aGVsbG8="))
        val draft = ChatDraft(original.draft.orEmpty(), files = original.chatFiles())
        val changed = original.withChatDraft(draft.copy(text = "new"))
        assertEquals("new", changed.draft)
        assertEquals(original.fileAttachments, changed.fileAttachments)
        assertEquals(original.attachments, changed.attachments)
        assertEquals(original.images, changed.images)
        val removed = original.withChatDraft(ChatDraft("next",
            files = draft.files.filter { it.id != "legacy-text:old.txt" }))
        assertTrue(removed.attachments.isEmpty())
        assertEquals(original.images, removed.images)
    }

    @Test
    fun historyAndLiveEventsStayScopedToTheirHypothesis() {
        val event = ExecutionResult.Activity(id = "tool-1", phase = "Доработка", kind = "edit",
            title = "Правка", detail = "Результат", status = "running")
        val hypothesis = Hypothesis(name = "H", prompt = "P", id = "h", conversation = listOf(
            Hypothesis.Exchange("Вопрос", "Ответ", listOf(event)),
        ))
        val chat = SkillState.DraftChat("experiment", "Сейчас", events = listOf(event))
        val snapshot = hypothesisTranscript(hypothesis.id, hypothesis.conversation, chat)
        assertEquals("hypothesis-h", snapshot.chatId)
        assertEquals("Вопрос", (snapshot.messages[0] as UserMessage).text)
        assertEquals("Ответ", (snapshot.messages.single { it.id == "exchange-0-agent" } as AgentMessage).text)
        assertEquals("tool-1", (snapshot.messages.last() as AgentMessage).steps.single().events.single().id)
        assertFalse(snapshot.capabilities.inputEnabled)
        assertFalse(snapshot.capabilities.sendEnabled)
        assertTrue(snapshot.canStop)
    }

    private fun assistantSnapshot(
        state: SkillState,
        draft: AssistantDraft,
        editing: Boolean,
        expandedBranches: Set<String> = setOf(),
    ): ChatSnapshot {
        lateinit var snapshot: ChatSnapshot
        runDesktopComposeUiTest(320, 240) {
            setContent {
                val index = remember(state.assistant.messages) { AssistantMessageIndex(state.assistant.messages) }
                val rendered = rememberAssistantSnapshot(state, draft, editing, expandedBranches, index)
                SideEffect { snapshot = rendered }
            }
            waitForIdle()
        }
        return snapshot
    }

    @Test
    fun assistantProjectsOnlyItsOwnMessagesAndKeepsUnsentFiles() {
        val experiment = Experiment("project", prompt = "Задача", engine = "test")
        val message = SkillState.AssistantMessage(id = "a", text = "Ответ")
        val old = SkillState.AssistantMessage(id = "rejected", text = "Старый вариант", rejected = true)
        val state = SkillState(current = experiment,
            assistant = SkillState.AssistantChat(messages = listOf(old, message)))
        val draft = AssistantDraft().apply { text = "Черновик" }
        val snapshot = assistantSnapshot(state, draft, editing = false)
        assertEquals("assistant-${experiment.id}", snapshot.chatId)
        assertEquals(listOf("rejected-branch-rejected", "a"), snapshot.messages.map { it.id })
        val expanded = assistantSnapshot(state, draft, editing = false, expandedBranches = setOf("rejected"))
        assertEquals(listOf("rejected-branch-rejected", "rejected", "a"), expanded.messages.map { it.id })
        assertEquals("Старый вариант", expanded.messages.single { it.id == "rejected" }.text)
        assertEquals("Черновик", snapshot.draft.text)
        assertTrue(snapshot.capabilities.sendEnabled)
        assertFalse(assistantSnapshot(state, draft, editing = true).capabilities.sendEnabled)
    }

    @Test
    fun workHistoryKeepsThinkingAndToolsWithoutRepeatingAnswerOrExposingEvaluatorJson() {
        val events = listOf(
            ExecutionResult.Activity("reason", "Обсуждение", "reasoning", "Проверяю данные"),
            ExecutionResult.Activity("tool", "Обсуждение", "read", "Читаю файл", detail = "Строки"),
            ExecutionResult.Activity("answer", "Обсуждение", "message", "Итог"),
            ExecutionResult.Activity("json", "Оценка", "message", "{\"rows\":[]}"),
        )
        val calls = events.skillReply("message", answer = "Итог").steps.flatMap { it.events }
        assertEquals(listOf("reason", "tool"), calls.map { it.id })
        assertEquals(ToolKind.Think, calls.first().kind)
        assertEquals("Проверяю данные", (calls.first().content.single() as ToolContent.Markdown).text)
        assertEquals(ToolKind.Read, calls.last().kind)
    }

    @Test
    fun expandedRejectedBranchKeepsFilesAndWorkInTheConversation() {
        val experiment = Experiment("project", prompt = "Задача", engine = "test")
        val file = PromptAttachment(id = "f", name = "source.txt", managedPath = "skill-builder/f/source.txt")
        val work = ExecutionResult.Activity("read", "Обсуждение", "read", "Чтение", detail = "source.txt")
        val rejected = SkillState.AssistantMessage(id = "old", text = "Отклонённый ответ", rejected = true,
            files = listOf(file), activity = listOf(work))
        val state = SkillState(current = experiment, assistant = SkillState.AssistantChat(messages = listOf(rejected)))
        val snapshot = assistantSnapshot(state, AssistantDraft(), false, setOf("old"))
        val message = snapshot.messages.single { it.id == "old" } as AgentMessage
        assertEquals("source.txt", message.files.single().name)
        assertEquals("skill-builder/f/source.txt", message.files.single().originalUri)
        assertEquals("read", message.steps.single().events.single().id)
    }

    @Test
    fun attachmentMetadataSurvivesRoundTrip() {
        val source = PromptAttachment(id = "1", name = "data.csv", mimeType = "text/csv", sizeBytes = 42,
            managedPath = "skill-builder/exp/1/data.csv", description = "данные", deferred = true)
        assertEquals(source, source.chatFile().promptAttachment())
    }
}
