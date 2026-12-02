package io.github.aequicor.heartbeat.features.aistudio.di

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStoreFactory
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.StudioWorkspaceStorage
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ProjectsSessionsInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.SessionBootstrapInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ReadSubagentHistoryUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramCopyUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramSourceUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveEditedImageCopyUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.FindPromptReferencesUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ObserveProjectsSessionsUseCase
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DefaultAiStudioStore
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStore
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStoreFactory
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentReferenceResolver
import dev.zacsweers.metro.Named
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

internal class DefaultAiStudioStoreFactory @Inject constructor(
    private val preferences: PreferencesStoreFactory,
    private val projectsSessions: ProjectsSessionsInteractor,
    private val observeProjectsSessions: ObserveProjectsSessionsUseCase,
    private val sessionBootstrap: SessionBootstrapInteractor,
    private val persistence: StudioWorkspaceStorage,
    @Named("studio-default") private val defaultDispatcher: CoroutineDispatcher,
    private val chatTurn: ChatTurnInteractor,
    private val importAttachment: ImportChatAttachmentUseCase,
    private val findPromptReferences: FindPromptReferencesUseCase,
    private val attachmentReferences: AttachmentReferenceResolver,
    private val imageLoader: DraftAttachmentImageLoader,
    private val saveEditedImageCopy: SaveEditedImageCopyUseCase,
    private val readSubagentHistory: ReadSubagentHistoryUseCase,
    private val saveDiagramSource: SaveDiagramSourceUseCase,
    private val saveDiagramCopy: SaveDiagramCopyUseCase,
    private val markdownViewer: MarkdownViewerInteractor,
) : AiStudioStoreFactory {

    override fun create(scope: CoroutineScope, previousClose: Job?): AiStudioStore =
        DefaultAiStudioStore(
            preferences.forNamespace("aurora"),
            scope,
            projectsSessions,
            persistence,
            observeProjectsSessions(),
            sessionBootstrap,
            defaultDispatcher,
            chatTurn,
            importAttachment,
            findPromptReferences,
            attachmentReferences,
            imageLoader,
            saveEditedImageCopy,
            readSubagentHistory,
            previousClose,
            saveDiagramSource,
            saveDiagramCopy,
            markdownViewer,
        )
}
