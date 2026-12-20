package io.github.aequicor.heartbeat.features.skillbuilder.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Named
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderRoutes
import io.github.aequicor.heartbeat.features.skillbuilder.component.SkillBuilderComponent
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.LocalSkillAttachmentFiles
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillAttachmentFiles
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillScreen
import io.github.aequicor.heartbeat.navigation.compose.ComposeFeatureRenderer
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher

@ContributesIntoSet(AppScope::class)
public class SkillComposeRenderer(
    @Named("io") ioDispatcher: CoroutineDispatcher,
    @Named("skill-default") defaultDispatcher: CoroutineDispatcher,
    dataDirectory: String,
) : ComposeFeatureRenderer {

    private val dispatchers = SkillDispatchers(ioDispatcher, defaultDispatcher)
    private val attachmentFiles = SkillAttachmentFiles(Path.of(dataDirectory))

    override val featureId: String = SkillBuilderRoutes.FEATURE_ID
    override val usesWindowTitleBar: Boolean = true

    @Composable
    override fun Render(component: FeatureRoot) {
        val wizard = component as SkillBuilderComponent
        val state by wizard.state.collectAsState()
        CompositionLocalProvider(LocalSkillAttachmentFiles provides attachmentFiles) {
            SkillScreen(state, dispatchers, wizard::dispatch)
        }
    }
}
