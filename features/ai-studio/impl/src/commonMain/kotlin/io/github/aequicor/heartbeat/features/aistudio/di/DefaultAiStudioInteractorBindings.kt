package io.github.aequicor.heartbeat.features.aistudio.di

import io.github.aequicor.heartbeat.features.aistudio.data.dao.EditedImageCopyDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.MarkdownViewerDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.MarkdownViewerDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.MarkdownViewerDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.MarkdownViewerDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.MarkdownViewerInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.EditedImageCopyDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.EditedImageCopyDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.EditedImageCopyDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveEditedImageCopyUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveEditedImageCopyUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ReadSubagentHistoryUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ReadSubagentHistoryUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.DiagramSourceDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.DiagramSourceDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramSourceUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramSourceUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramCopyUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SaveDiagramCopyUseCaseImpl
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Multibinds
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReader
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatHistoryDataSource
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.ChatHistoryDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.AttachmentReferenceResolverImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.DraftAttachmentImageLoaderImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatHistoryInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatHistoryInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.data.workspace.StudioWorkspacePersistence
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.WorkspaceHistory
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.StudioWorkspaceStorage
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatConversationDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatHistoryDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ChatHistoryDaoImpl
import io.github.aequicor.heartbeat.features.aistudio.data.dao.ProjectDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.SessionDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.SqlDelightProjectDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.SqlDelightSessionDao
import io.github.aequicor.heartbeat.features.aistudio.data.dao.chatDraftOwnership
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.ChatConversationDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.ChatEngineDataSourceImpl
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.ChatSessionPreparationImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatSessionPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatConversationDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ChatTurnInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ApplyChatConfigurationUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ApplyChatConfigurationUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.FindPromptReferencesUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.FindPromptReferencesUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.ImportChatAttachmentUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.PrepareChatContextUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.PrepareChatContextUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.RestartEngineSessionUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.RestartEngineSessionUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SendChatMessageUseCase
import io.github.aequicor.heartbeat.features.aistudio.domain.usecase.SendChatMessageUseCaseImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ChatEngineDataSource
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.DefaultProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.DefaultSessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.data.datasource.SqlDelightProjectsSessionsSearchDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.ProjectsSessionsSearchDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.datasource.SessionsDataSource
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ProjectsSessionsInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.ProjectsSessionsInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.SessionBootstrapInteractor
import io.github.aequicor.heartbeat.features.aistudio.domain.interactor.SessionBootstrapInteractorImpl
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioStoreFactory
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AttachmentReferenceResolver
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DraftAttachmentImageLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultAiStudioInteractorBindings {

    @Multibinds(allowEmpty = true)
    public fun delegatedServerSources(): Set<McpDelegatedServerSource>

    @Multibinds(allowEmpty = true)
    public fun acpSessionPreferencesReaders(): Set<AcpSessionPreferencesReader>

    companion object {
        @Provides
        @SingleIn(AppScope::class)
        @Named("studio-chat-writes")
        internal fun provideChatWriteLock(): Mutex = Mutex()

        @Provides
        @SingleIn(AppScope::class)
        @Named("markdown-viewer-writes")
        internal fun provideMarkdownWriteLock(): Mutex = Mutex()

        @Provides
        internal fun provideMarkdownViewerDao(impl: MarkdownViewerDaoImpl): MarkdownViewerDao = impl

        @Provides
        internal fun provideMarkdownViewerDataSource(impl: MarkdownViewerDataSourceImpl): MarkdownViewerDataSource = impl

        @Provides
        internal fun provideMarkdownViewerInteractor(impl: MarkdownViewerInteractorImpl): MarkdownViewerInteractor = impl

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideChatDraftOwnership(connection: DatabaseConnection): ChatDraftOwnership =
            chatDraftOwnership(connection)

        @Provides
        internal fun provideHistoryDataSource(impl: ChatHistoryDataSourceImpl): ChatHistoryDataSource = impl

        @Provides
        internal fun provideSessionPreparation(impl: ChatSessionPreparationImpl): ChatSessionPreparation = impl

        @Provides
        internal fun provideHistoryInteractor(impl: ChatHistoryInteractorImpl): ChatHistoryInteractor = impl

        @Provides
        internal fun provideWorkspaceHistory(
            metadata: StudioWorkspacePersistence,
            history: ChatHistoryInteractor,
            @Named("studio-default") dispatcher: CoroutineDispatcher,
        ): StudioWorkspaceStorage = WorkspaceHistory(metadata, history, dispatcher)

        @Provides
        internal fun provideChatHistoryDao(
            connection: DatabaseConnection,
            @Named("io") dispatcher: CoroutineDispatcher,
            @Named("studio-chat-writes") writeLock: Mutex,
            draftOwnership: ChatDraftOwnership,
            dataDirectory: String,
        ): ChatHistoryDao = ChatHistoryDaoImpl(connection, dispatcher, writeLock, draftOwnership, dataDirectory)

        @Provides
        internal fun provideChatConversationDao(
            connection: DatabaseConnection,
            @Named("io") dispatcher: CoroutineDispatcher,
            @Named("studio-chat-writes") writeLock: Mutex,
            draftOwnership: ChatDraftOwnership,
            dataDirectory: String,
        ): ChatConversationDao = ChatConversationDaoImpl(connection, dispatcher, writeLock, draftOwnership, dataDirectory)

        @Provides
        internal fun provideChatConversationDataSource(impl: ChatConversationDataSourceImpl): ChatConversationDataSource = impl

        @Provides
        internal fun provideImportChatAttachmentUseCase(impl: ImportChatAttachmentUseCaseImpl): ImportChatAttachmentUseCase = impl

        @Provides
        internal fun provideDiagramSourceDataSource(impl: DiagramSourceDataSourceImpl): DiagramSourceDataSource = impl

        @Provides
        internal fun provideSaveDiagramSourceUseCase(impl: SaveDiagramSourceUseCaseImpl): SaveDiagramSourceUseCase = impl

        @Provides
        internal fun provideSaveDiagramCopyUseCase(impl: SaveDiagramCopyUseCaseImpl): SaveDiagramCopyUseCase = impl

        @Provides
        internal fun provideEditedImageCopyDao(impl: EditedImageCopyDaoImpl): EditedImageCopyDao = impl

        @Provides
        internal fun provideEditedImageCopyDataSource(impl: EditedImageCopyDataSourceImpl): EditedImageCopyDataSource = impl

        @Provides
        internal fun provideSaveEditedImageCopyUseCase(impl: SaveEditedImageCopyUseCaseImpl): SaveEditedImageCopyUseCase = impl

        @Provides
        internal fun provideFindPromptReferencesUseCase(impl: FindPromptReferencesUseCaseImpl): FindPromptReferencesUseCase = impl

        @Provides
        internal fun provideAttachmentReferenceResolver(impl: AttachmentReferenceResolverImpl): AttachmentReferenceResolver = impl

        @Provides
        internal fun provideDraftAttachmentImageLoader(impl: DraftAttachmentImageLoaderImpl): DraftAttachmentImageLoader = impl

        @Provides
        internal fun providePrepareChatContextUseCase(impl: PrepareChatContextUseCaseImpl): PrepareChatContextUseCase = impl

        @Provides
        internal fun provideApplyChatConfigurationUseCase(impl: ApplyChatConfigurationUseCaseImpl): ApplyChatConfigurationUseCase =
            impl

        @Provides
        internal fun provideReadSubagentHistoryUseCase(
            conversations: ChatConversationDataSource,
            sessions: SessionsDataSource,
            projects: ProjectDataSource,
            engines: ChatEngineDataSourceImpl,
        ): ReadSubagentHistoryUseCase =
            ReadSubagentHistoryUseCaseImpl(conversations, sessions, projects, engines::observeSubagents)

        @Provides
        internal fun provideRestartEngineSessionUseCase(
            impl: RestartEngineSessionUseCaseImpl,
        ): RestartEngineSessionUseCase = impl

        @Provides
        internal fun provideSendChatMessageUseCase(impl: SendChatMessageUseCaseImpl): SendChatMessageUseCase = impl

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideChatTurnInteractor(impl: ChatTurnInteractorImpl): ChatTurnInteractor = impl

        @Provides
        internal fun provideChatEngineDataSource(impl: ChatEngineDataSourceImpl): ChatEngineDataSource = impl

        @Provides
        internal fun provideProjectDao(
            connection: DatabaseConnection,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): ProjectDao = SqlDelightProjectDao(connection, ioDispatcher)

        @Provides
        internal fun provideSessionDao(
            connection: DatabaseConnection,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): SessionDao = SqlDelightSessionDao(connection, ioDispatcher)

        @Provides
        internal fun provideProjectDataSource(dataSource: DefaultProjectDataSource): ProjectDataSource = dataSource

        @Provides
        internal fun provideSessionsDataSource(dataSource: DefaultSessionsDataSource): SessionsDataSource = dataSource

        @Provides
        internal fun provideProjectsSessionsSearchDataSource(
            dataSource: SqlDelightProjectsSessionsSearchDataSource,
        ): ProjectsSessionsSearchDataSource = dataSource

        @Provides
        internal fun provideProjectsSessionsInteractor(
            interactor: ProjectsSessionsInteractorImpl,
        ): ProjectsSessionsInteractor = interactor

        @Provides
        internal fun provideSessionBootstrapInteractor(
            interactor: SessionBootstrapInteractorImpl,
        ): SessionBootstrapInteractor = interactor

        @Provides
        internal fun provideAiStudioStoreFactory(factory: DefaultAiStudioStoreFactory): AiStudioStoreFactory = factory
    }
}
