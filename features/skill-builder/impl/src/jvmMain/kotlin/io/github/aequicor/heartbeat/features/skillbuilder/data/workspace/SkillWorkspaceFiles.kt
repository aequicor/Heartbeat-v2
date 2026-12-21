package io.github.aequicor.heartbeat.features.skillbuilder.data.workspace

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.PromptAttachmentDataSourceImpl
import kotlinx.coroutines.CoroutineDispatcher

/** Workspace file services share the application's data directory and I/O dispatcher. */
@Inject
public class SkillWorkspaceFiles(
    dataDirectory: String,
    @Named("io") internal val ioDispatcher: CoroutineDispatcher,
) {

    internal val attachments = PromptAttachmentDataSourceImpl(dataDirectory, ioDispatcher)
}
