package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.text.TextRange
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState as Screen
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraDraftReferences
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AuroraReferenceSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.aequicor.uikit.chat.AgentMessage
import ru.aequicor.uikit.chat.ChatDraft
import ru.aequicor.uikit.chat.MessagePart
import ru.aequicor.uikit.chat.MessageReference
import ru.aequicor.uikit.chat.MessageTarget
import ru.aequicor.uikit.chat.QuoteMarker
import ru.aequicor.uikit.chat.ToolContent
import ru.aequicor.uikit.chat.ToolKind
import ru.aequicor.uikit.chat.UserMessage

class HostedChatMappingTest {
    @Test
    fun emptyLiveTurnStartsWithAnUnnamedStageAndNoFabricatedCalls() {
        val reply = Screen.Reply("answer", "12:00", text = "", status = Screen.ReplyStatus.Working)
        val message = assertIs<AgentMessage>(reply.hostedMessage(listOf(reply), Screen.LiveText()))
        val first = message.steps.single()
        assertTrue(first.title.isEmpty())
        assertTrue(first.events.isEmpty())
    }

    @Test
    fun htmlUsesItsOwnAuthorizedSourceAndTheOriginalMessageIdentity() {
        val artifact = Screen.File(
            "artifact", "report.html", "text", "<p>ready</p>",
            mimeType = "text/html",
            storedAttachmentId = "saved",
            originalUri = "file:///temporary/managed.html",
            htmlSourceUri = "file:///out/report.html",
        )
        val duplicate = artifact.copy(id = "another-name")
        val reply = Screen.Reply("answer", "12:00", artifacts = listOf(artifact, duplicate))
        val preview = reply.hostedArtifacts().single()
        assertEquals("answer", preview.ownerMessageId)
        assertEquals("file:///out/report.html", preview.htmlSourceUri)
        assertTrue(preview.displayInline)
        val resultOnly = reply.copy(result = artifact, artifacts = listOf()).hostedArtifacts().single()
        assertFalse(resultOnly.displayInline)
        assertNull(resultOnly.htmlSourceUri)
        val other = reply.copy(id = "another-owner").hostedArtifacts().single()
        assertEquals("another-owner", other.ownerMessageId)
    }

    @Test
    fun liveTextAndWorkDetailsStayWithTheirSource() {
        val event = Screen.WorkEvent("event", "Read", "summary", "text", Screen.WorkEventKind.File,
            Screen.StepStatus.Current, detailsFormat = Screen.DetailFormat.Code, operation = Screen.ToolOperation.READ)
        val step = Screen.Step("step", "Work", "", Screen.StepStatus.Current, events = listOf(event))
        val reply = Screen.Reply("reply", "12:00", steps = listOf(step), text = "old")
        val result = assertIs<AgentMessage>(reply.hostedMessage(listOf(reply), Screen.LiveText("reply", "stream")))
        assertEquals("stream", result.text)
        assertEquals("step", result.steps.single().id)
        assertEquals(ToolKind.Read, result.steps.single().events.single().kind)
        assertEquals("text", assertIs<ToolContent.Code>(result.steps.single().events.single().content.first()).text)
    }

    @Test
    fun sourceAddressKeepsNestedIdsAndTextRange() {
        val user = Screen.User("message", "", "text", revisionId = 17)
        val reference = MessageReference("message", "ex", target = MessageTarget(
            part = MessagePart.Output, stepId = "step", eventId = "event", range = TextRange(1, 3),
        ))
        assertEquals(AuroraReferenceSelection("message", AuroraReferenceSelection.Kind.ToolResult,
            stepId = "step", eventId = "event", range = AuroraReferenceSelection.Range(1, 3),
            selectedText = "ex", revisionId = 17),
            reference.heartbeatSelection(listOf(user)))
    }

    @Test
    fun draftSelectionAndFileMetadataArePreserved() {
        val file = Screen.File("file", "notes.md", "text", "notes", mimeType = "text/markdown",
            originalUri = "file:///notes.md", sourceSizeBytes = 5)
        val draft = Screen.Draft(text = "hello", selectionStart = 5, selectionEnd = 2)
        val result = draft.hostedDraft(listOf(), listOf(file))
        assertEquals(TextRange(5, 2), result.selection)
        assertEquals("file:///notes.md", result.files.single().originalUri)
        val user = Screen.User("id", "12:00", "hello", files = listOf(file), delivery = Screen.Delivery.Failed)
        assertEquals("id", assertIs<UserMessage>(user.hostedMessage(listOf(user), Screen.LiveText())).id)
    }
    @Test
    fun replyToAnEventTargetsItsWholeCall() {
        val selection = AuroraReferenceSelection("msg", AuroraReferenceSelection.Kind.ToolResult,
            stepId = "step", eventId = "event", attachmentId = "file",
            range = AuroraReferenceSelection.Range(2, 6), revisionId = 9)
        assertEquals(AuroraReferenceSelection("msg", AuroraReferenceSelection.Kind.ToolCall,
            stepId = "step", eventId = "event", revisionId = 9), selection.hostedReplySource())
    }

    @Test
    fun bufferCoordinatesAndDirectionArePreserved() {
        val before = Screen.Draft(text = "before", selectionStart = 0, selectionEnd = 0)
        val next = ChatDraft("after", selection = TextRange(5, 2))
        val actions = hostedDraftActions("chat", before, next, listOf())
        val content = assertIs<AiStudioAction.MessageReference.EditContent>(actions.first())
        assertEquals("after", (content.parts
            .single() as AuroraDraftReferences.Part.Text).value)
        assertEquals(AiStudioAction.SelectDraftText("chat", 5, 2), actions[1])
        val quote = MessageReference("id", "source")
        assertEquals(HostedQuotePosition(2, 1), hostedQuoteInsertion(ChatDraft("x$QuoteMarker y",
            listOf(quote), selection = TextRange(3))))
    }
    @Test
    fun sourceRevisionOverridesTheCurrentMessageRevision() {
        val reply = Screen.Reply("reply", "", text = "answer", revisionId = 40)
        val reference = MessageReference("reply", "answer", sourceRevision = "12")
        assertEquals(12L, reference.heartbeatSelection(listOf(reply))?.revisionId)
    }

    @Test
    fun unknownQuoteIsNeverFlattenedIntoASendableDraft() {
        val quote = MessageReference("unknown", "quote")
        val next = ChatDraft("x$QuoteMarker", quotes = listOf(quote))
        assertTrue(hostedDraftActions("chat", Screen.Draft(text = "x"), next, listOf()).isEmpty())
    }

    @Test
    fun persistedAndLoadedIdentityCanReferToTheSameRevision() {
        val old = MessageReference("heartbeat-source:19:42", "text", sourceRevision = "42")
        val loaded = old.copy(sourceId = "message")
        assertTrue(old.sameHostedSource(loaded))
    }
    @Test
    fun reasoningAndSearchKeepTheirKindsWhenNoExplicitToolOperationIsSupplied() {
        val thought = Screen.WorkEvent("think", "Thinking", "Reason", "Reason",
            Screen.WorkEventKind.Thinking, Screen.StepStatus.Current)
        val search = Screen.WorkEvent("search", "Search", "Found", "Found",
            Screen.WorkEventKind.Search, Screen.StepStatus.Done)
        val step = Screen.Step("step", "Work", "", Screen.StepStatus.Current, listOf(thought, search))
        val reply = Screen.Reply("reply", "", steps = listOf(step))
        val events = assertIs<AgentMessage>(reply.hostedMessage(listOf(reply), Screen.LiveText())).steps.single().events
        assertEquals(listOf(ToolKind.Think, ToolKind.Search), events.map { it.kind })
    }

    @Test
    fun fileCaptionAndWorkingDirectoryNeverBecomeDuplicateTextResults() {
        val read = Screen.WorkEvent(
            "file", "Read", "Файл: report.md", "Готово", Screen.WorkEventKind.File, Screen.StepStatus.Done,
            detailLabel = "Файл: report.md", detailsFormat = Screen.DetailFormat.Plain,
        )
        val command = Screen.WorkEvent(
            "build", "Test", "Test", "OK", Screen.WorkEventKind.Check, Screen.StepStatus.Done,
            detailLabel = "/workspace", command = "./gradlew test",
        )
        val step = Screen.Step("review", "Review", "", Screen.StepStatus.Done, listOf(read, command))
        val events = step.hostedStep("answer", listOf()).events
        assertEquals("Файл: report.md", events.first().detailLabel)
        assertEquals("Готово", assertIs<ToolContent.Text>(events.first().content.single()).text)
        val console = assertIs<ToolContent.Console>(events.last().content.single())
        assertEquals("/workspace", console.workingDirectory)
        assertEquals("./gradlew test", console.command)
        assertEquals("OK", console.output)
    }
}
