package io.github.aequicor.heartbeat.features.skillbuilder.di

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.preferences.api.PreferencesStoreFactory
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderProjectCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.data.dao.ExperimentDao
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.replyCorrection
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.AgentDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.CheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectCheckCatalogImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.TaskCheckDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.ReportImageMapper
import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toReportIllustration
import io.github.aequicor.heartbeat.features.skillbuilder.data.workspace.SkillWorkspaceFiles
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.AgentWorkLayoutStore
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.PromptLibrary
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillStore
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillStoreFactory
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillStoreImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

@ContributesBinding(AppScope::class)
public class DefaultSkillStoreFactory(
    private val connection: DatabaseConnection,
    private val facade: AiEngineFacade,
    @Named("skill-default") private val defaultDispatcher: CoroutineDispatcher,
    private val catalog: SkillBuilderProjectCatalog,
    preferencesFactory: PreferencesStoreFactory,
    workspaceFiles: SkillWorkspaceFiles,
) : SkillStoreFactory {

    private val ioDispatcher = workspaceFiles.ioDispatcher
    private val preferences = preferencesFactory.forNamespace("skill-builder")
    private val library = PromptLibrary(preferences, ioDispatcher)
    private val layout = AgentWorkLayoutStore(preferences, ioDispatcher)
    private val attachmentFiles = workspaceFiles.attachments

    override fun create(scope: CoroutineScope): SkillStore {
        val dao = ExperimentDao(
            connection, ioDispatcher, ReportImageMapper::capture, String::toReportIllustration,
            ReportImageMapper::recoverScreenshots,
        )
        val settings = ProjectSettingsDataSourceImpl(ioDispatcher)
        val workspace = WorkspaceDataSourceImpl(ioDispatcher, settings)
        return SkillStoreImpl(
            dao,
            { requests, log, progress, subagents ->
                AgentDataSourceImpl(
                    facade, dao, replyCorrection(), requests, log, progress, subagents, ioDispatcher,
                    workspace::isDraftCopy, attachmentFiles, isExecutionView = workspace::isExecutionView,
                )
            },
            scope,
            defaultDispatcher,
            workspace,
            settings,
            catalog,
            library,
            layout,
            CheckDataSourceImpl(ioDispatcher),
            ProjectCheckCatalogImpl(ioDispatcher),
            TaskCheckDataSourceImpl(ioDispatcher, workspace),
            dao::lastRunExperimentId,
        )
    }
}
