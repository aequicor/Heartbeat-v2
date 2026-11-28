package io.github.aequicor.heartbeat.features.mcp.ui

import androidx.compose.runtime.Composable
import dev.zacsweers.metro.ContributesIntoSet
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.component.McpWizardComponent
import io.github.aequicor.heartbeat.navigation.compose.ComposeFeatureRenderer
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot

@ContributesIntoSet(AppScope::class)
public class McpComposeRenderer : ComposeFeatureRenderer {

    override val featureId: String = "mcp"
    override val usesWindowTitleBar: Boolean = true

    @Composable
    override fun Render(component: FeatureRoot) {
        McpWizardScreen(component as McpWizardComponent)
    }
}
