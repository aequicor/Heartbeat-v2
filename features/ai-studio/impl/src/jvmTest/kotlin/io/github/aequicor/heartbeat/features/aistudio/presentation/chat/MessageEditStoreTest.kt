package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStore
import io.github.aequicor.heartbeat.features.aiengine.api.session.QuestionnaireAnswer
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.AttachmentTransferException
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.StudioRepositoryException
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.model.BackgroundChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAttachment
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatConfiguration
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatHistoryEntry
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatMessageBody
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatTurn
import io.github.aequicor.heartbeat.features.aistudio.domain.model.MessageEditDraft
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionWorkState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Chat
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.Delivery
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
internal class MessageEditStoreTest {

    @Test
    fun cancellingEditRestoresNormalDraftAndSelection() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditDraft("chat", "normal draft"))
        store.dispatch(AiStudioAction.SelectDraftText("chat", 2, 6))
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        assertEquals("first text", store.draft.value.text)
        store.dispatch(AiStudioAction.EditDraft("chat", "changed"))
        store.dispatch(AiStudioAction.EditMessage("second"))
        runCurrent()
        assertEquals("second", store.screenState.value.pendingEditMessageId)
        store.dispatch(AiStudioAction.DismissEditSwitch)
        store.dispatch(AiStudioAction.CancelMessageEdit)
        runCurrent()
        assertEquals("normal draft", store.draft.value.text)
        assertEquals(2, store.draft.value.selectionStart)
        assertEquals(6, store.draft.value.selectionEnd)
        assertNull(storage.saved.chats.single().messageEditDraft)
        assertEquals("first text", storage.entries.getValue("first").message.text)
    }

    @Test
    fun unchangedEditSwitchesWithoutConfirmationAndChangedEditRequiresIt() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("second"))
        runCurrent()
        assertNull(store.screenState.value.pendingEditMessageId)
        assertEquals("second", store.draft.value.editingMessageId)
        store.dispatch(AiStudioAction.EditDraft("chat", "unsaved change"))
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        assertEquals("first", store.screenState.value.pendingEditMessageId)
        store.dispatch(AiStudioAction.ConfirmEditSwitch)
        runCurrent()
        assertEquals("first", store.draft.value.editingMessageId)
        assertEquals("first text", store.draft.value.text)
        assertNull(store.screenState.value.pendingEditMessageId)
    }

    @Test
    fun missingOriginalShowsNormalDraftAndKeepsEditUntilExplicitDiscard() = runTest {
        val storage = Storage()
        val edit = MessageEditDraft("chat", "first", 1, "edit", "changes", null, emptyList(), 0, 0, 1, 1)
        storage.saved = storage.saved.copy(chats = storage.saved.chats.map { it.copy(messageEditDraft = edit) })
        storage.entries.remove("first")
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        assertEquals("normal", store.draft.value.text)
        assertEquals("changes", store.screenState.value.conflictedEditText)
        assertEquals(edit, storage.saved.chats.single().messageEditDraft)
        store.dispatch(AiStudioAction.DiscardConflictedEdit)
        runCurrent()
        assertNull(storage.saved.chats.single().messageEditDraft)
        assertEquals("normal", store.draft.value.text)
    }

    @Test
    fun editingDoesNotOfferAnUnsafeRetryAfterAnUnknownResult() = runTest {
        val storage = Storage()
        val first = storage.entries.getValue("first")
        val message = first.message as ChatHistoryEntry.User
        val uncertain = first.copy(message = message.copy(retryAllowed = false))
        storage.entries["first"] = uncertain
        storage.saved = storage.saved.copy(chats = storage.saved.chats.map { chat ->
            chat.copy(messages = storage.entries.values.map { it.display() })
        })
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        assertNull(store.draft.value.editingMessageId)
        assertNull(storage.saved.chats.single().messageEditDraft)
        assertEquals("normal", store.draft.value.text)
        assertEquals("Повторная отправка этого сообщения недоступна", store.screenState.value.storageError)
    }

    @Test
    fun preparationFailureKeepsDraftEditableAndDoesNotInventHistory() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(
            Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler),
            turnInteractor = FailingTurn(),
        )
        runCurrent()
        store.dispatch(AiStudioAction.EditDraft("chat", "keep this draft"))
        store.dispatch(AiStudioAction.SelectDraftText("chat", 2, 6))
        store.dispatch(AiStudioAction.Send)
        runCurrent()
        assertEquals("keep this draft", store.draft.value.text)
        assertEquals(2, store.draft.value.selectionStart)
        assertEquals(6, store.draft.value.selectionEnd)
        assertEquals("keep this draft", storage.saved.chats.single().draft)
        assertEquals(setOf("first", "second"), store.screenState.value.messages.map { it.id }.toSet())
        assertEquals("Не удалось подготовить вложение", store.screenState.value.attachmentErrorMessage)
    }

    @Test
    fun attachmentEditAcceptedBeforeSendIsUsedForThePrompt() = runTest {
        val turn = FailingTurn(waitForCancellation = true)
        val store = DefaultAiStudioStore(
            Preferences, backgroundScope, persistence = Storage(),
            defaultDispatcher = StandardTestDispatcher(testScheduler), turnInteractor = turn,
        )
        runCurrent()
        store.dispatch(AiStudioAction.Attach("brief"))
        runCurrent()
        store.dispatch(AiStudioAction.UpdateDraftAttachment("chat", "brief", "confirmed.md", "chosen", false))
        store.dispatch(AiStudioAction.Send)
        store.dispatch(AiStudioAction.UpdateDraftAttachment("chat", "brief", "too-late.md", null, false))
        runCurrent()

        val sent = turn.files.single()
        assertEquals("confirmed.md", sent.name)
        val optimistic = store.screenState.value.messages.filterIsInstance<User>().first()
        assertEquals("confirmed.md", optimistic.files.single().name)
        assertEquals("chosen", optimistic.files.single().description)
    }

    @Test
    fun cancellationBeforeCommitPreservesTheDraftWithoutReportingAnError() = runTest {
        val turn = FailingTurn(waitForCancellation = true)
        val store = DefaultAiStudioStore(
            Preferences, backgroundScope, persistence = Storage(),
            defaultDispatcher = StandardTestDispatcher(testScheduler), turnInteractor = turn,
        )
        runCurrent()
        store.dispatch(AiStudioAction.Attach("brief"))
        store.dispatch(AiStudioAction.EditDraft("chat", "keep draft"))
        store.dispatch(AiStudioAction.SelectDraftText("chat", 1, 4))
        runCurrent()
        store.dispatch(AiStudioAction.Send)
        runCurrent()
        store.dispatch(AiStudioAction.CancelTurn)
        runCurrent()

        assertEquals("keep draft", store.draft.value.text)
        assertEquals(1, store.draft.value.selectionStart)
        assertEquals(4, store.draft.value.selectionEnd)
        assertEquals(listOf("brief"), store.screenState.value.attachments.map(File::id))
        assertEquals(setOf("first", "second"), store.screenState.value.messages.map { it.id }.toSet())
        assertTrue(store.screenState.value.submittingDrafts.isEmpty())
        assertNull(store.screenState.value.attachmentErrorMessage)
    }

    @Test
    fun failedAutosaveRetriesLatestEditAfterStorageRecovers() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        storage.failSaves = true
        store.dispatch(AiStudioAction.EditDraft("chat", "first change"))
        advanceTimeBy(151)
        runCurrent()
        assertEquals("first text", storage.saved.chats.single().messageEditDraft?.text)
        store.dispatch(AiStudioAction.EditDraft("chat", "latest change"))
        advanceTimeBy(151)
        runCurrent()
        storage.failSaves = false
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals("latest change", storage.saved.chats.single().messageEditDraft?.text)
        assertEquals("normal", storage.saved.chats.single().draft)
        assertNull(store.screenState.value.storageError)
    }

    @Test
    fun retryAfterFailedCancelKeepsTheRolledBackEdit() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        store.dispatch(AiStudioAction.EditDraft("chat", "keep edit"))
        storage.failAtSave = storage.saveCount + 2
        store.dispatch(AiStudioAction.CancelMessageEdit)
        runCurrent()
        assertEquals(storage.failAtSave, storage.saveCount)
        assertEquals("first", store.draft.value.editingMessageId)
        assertEquals("keep edit", store.draft.value.text)
        assertEquals("keep edit", storage.saved.chats.single().messageEditDraft?.text)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals("keep edit", storage.saved.chats.single().messageEditDraft?.text)
        assertEquals("normal", storage.saved.chats.single().draft)
    }

    @Test
    fun attachmentChangesPersistImmediatelyAndRecoverAfterFailure() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        store.dispatch(AiStudioAction.Attach("brief"))
        runCurrent()
        assertEquals("brief", storage.saved.chats.single().messageEditDraft?.attachments?.single()?.id)
        storage.failSaves = true
        store.dispatch(AiStudioAction.UpdateDraftAttachment("chat", "brief", "updated.md", "new description", false))
        runCurrent()
        assertEquals("updated.md", store.screenState.value.attachments.single().name)
        assertEquals("architecture.md", storage.saved.chats.single().messageEditDraft?.attachments?.single()?.name)
        storage.failSaves = false
        advanceTimeBy(5_000)
        runCurrent()
        val restored = storage.saved.chats.single().messageEditDraft
        assertEquals("updated.md", restored?.attachments?.single()?.name)
        assertEquals("new description", restored?.attachmentDescriptions?.get("brief"))
        assertEquals("normal", storage.saved.chats.single().draft)
    }

    @Test
    fun flushWaitsForLatestEditorStateAndReportsFailure() = runTest {
        val storage = Storage()
        val store = DefaultAiStudioStore(Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler))
        runCurrent()
        store.dispatch(AiStudioAction.EditMessage("first"))
        runCurrent()
        store.dispatch(AiStudioAction.EditDraft("chat", "last keystroke"))
        val firstFlush = CompletableDeferred<Boolean>()
        store.dispatch(AiStudioAction.FlushDraft(firstFlush))
        runCurrent()
        assertTrue(firstFlush.await())
        assertEquals("last keystroke", storage.saved.chats.single().messageEditDraft?.text)
        storage.failSaves = true
        store.dispatch(AiStudioAction.EditDraft("chat", "not yet saved"))
        val failedFlush = CompletableDeferred<Boolean>()
        store.dispatch(AiStudioAction.FlushDraft(failedFlush))
        runCurrent()
        assertFalse(failedFlush.await())
        assertEquals("not yet saved", store.draft.value.text)
        assertEquals("last keystroke", storage.saved.chats.single().messageEditDraft?.text)
    }

    @Test
    fun restoringNewStoreWaitsForPreviousClose() = runTest {
        val storage = Storage()
        val previousClose = CompletableDeferred<Unit>()
        val store = DefaultAiStudioStore(
            Preferences, backgroundScope, persistence = storage, defaultDispatcher = StandardTestDispatcher(testScheduler),
            previousClose = previousClose,
        )
        runCurrent()
        assertTrue(store.screenState.value.loading)
        assertNull(store.draft.value.chatId)
        storage.saved = storage.saved.copy(chats = storage.saved.chats.map { it.copy(draft = "flushed before restore") })
        previousClose.complete(Unit)
        runCurrent()
        assertEquals("flushed before restore", store.draft.value.text)
    }

    private class FailingTurn(private val waitForCancellation: Boolean = false) : ChatTurnInteractor {

        private val cancelRequested = CompletableDeferred<Unit>()
        var files = emptyList<ChatAttachment>()
            private set

        override suspend fun send(
            sessionId: String, messageId: String, text: String, attachments: List<ChatAttachment>,
            expectedDraftRevision: String, messageBody: ChatMessageBody?, cancellationRequested: () -> Boolean,
            update: suspend (ChatTurn) -> Unit,
        ): Result<Unit> {
            files = attachments
            if (waitForCancellation) {
                cancelRequested.await()
                assertTrue(cancellationRequested())
                throw CancellationException()
            }
            return Result.failure(AttachmentTransferException("Не удалось подготовить вложение"))
        }

        override suspend fun retry(
            sessionId: String, messageId: String, expectedFailedRevisionId: Long,
            cancellationRequested: () -> Boolean, update: suspend (ChatTurn) -> Unit,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun retryEdited(
            draft: MessageEditDraft, cancellationRequested: () -> Boolean, update: suspend (ChatTurn) -> Unit,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun selectSecurityMode(sessionId: String, value: String?): Result<Unit> = Result.success(Unit)

        override suspend fun observeBackground(sessionId: String, update: suspend (BackgroundChatTurn) -> Unit): Result<Unit> = Result.success(Unit)

        override suspend fun cancel(sessionId: String): Result<Unit> {
            cancelRequested.complete(Unit)
            return Result.success(Unit)
        }

        override suspend fun applyConfiguration(sessionId: String, configuration: ChatConfiguration): Result<Unit> = Result.success(Unit)

        override suspend fun answerPermission(sessionId: String, requestId: String, optionId: String): Result<Unit> = Result.success(Unit)

        override suspend fun cancelPermission(sessionId: String, requestId: String): Result<Unit> = Result.success(Unit)

        override suspend fun answerQuestionnaire(sessionId: String, requestId: String, answer: QuestionnaireAnswer): Result<Unit> = Result.success(Unit)
    }

    private class Storage : StudioWorkspaceStorage {

        val entries = mutableMapOf("first" to entry("first", "first text", 1), "second" to entry("second", "second text", 2))
        var failSaves = false
        var failAtSave: Int? = null
        var saveCount = 0
        var saved = AuroraWorkspace("chat", listOf(AuroraChat(
            Chat("chat", "Chat", "Project"), draft = "normal", draftRevision = "normal-revision",
            messages = entries.values.map { it.display() },
        )))

        override suspend fun restore(legacy: suspend () -> AuroraWorkspace) = saved

        override suspend fun save(workspace: AuroraWorkspace, previousWorkStates: Map<String, SessionWorkState>, previousChats: Map<String, AuroraChat>) {
            saveCount++
            if (failSaves || saveCount == failAtSave) throw StudioRepositoryException("unavailable", IllegalStateException())
            saved = workspace
        }

        override suspend fun loadMetadata(chat: AuroraChat) = chat

        override suspend fun load(chat: AuroraChat) = chat

        override suspend fun loadThrough(chat: AuroraChat, displayId: String) = chat

        override suspend fun loadOlder(chat: AuroraChat) = chat

        override suspend fun referenceSource(sessionId: String, displayId: String?, revisionId: Long?) =
            entries[displayId]?.takeIf { revisionId == null || it.revisionId == revisionId }

        override suspend fun listFiles(sessionId: String): List<File> = emptyList()

        override suspend fun listProjectFiles(projectId: String): List<File> = emptyList()

        override suspend fun openFile(attachmentId: String): File = error("No attachments")

        override suspend fun removeUnavailableAttachment(sessionId: String, snapshotId: String) = Unit

        override suspend fun readPartBody(partId: Long) = ""

        override fun observeSecurityMode(sessionId: String) = emptyFlow<AiStudioScreenState.SecurityMode?>()

        override fun observeContextUsage(sessionId: String) = emptyFlow<AiStudioScreenState.ContextUsage?>()

        private companion object {

            fun entry(id: String, text: String, revision: Long): ChatHistoryEntry = ChatHistoryEntry(
                revision, revision, revision, false,
                ChatHistoryEntry.User(
                    id, "12:00", text, null, emptyList(), ChatHistoryEntry.Delivery.Failed, "failed", false,
                    ChatHistoryEntry.Scenario.Standard, ChatHistoryEntry.Access.Workspace, revisionId = revision,
                ),
            )
        }
    }

    private object Preferences : PreferencesStore {

        override fun observeString(key: String, default: String) = flowOf(default)

        override fun observeBoolean(key: String, default: Boolean) = flowOf(default)

        override fun observeLong(key: String, default: Long) = flowOf(default)

        override suspend fun putString(key: String, value: String) = Unit

        override suspend fun putBoolean(key: String, value: Boolean) = Unit

        override suspend fun putLong(key: String, value: Long) = Unit

        override suspend fun remove(key: String) = Unit
    }
}
