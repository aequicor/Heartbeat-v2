package io.github.aequicor.heartbeat.features.mcp.component

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.doOnDestroy
import dev.zacsweers.metro.ContributesIntoSet
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardStoreFactory
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.DecomposeFeatureEntry
import io.github.aequicor.heartbeat.navigation.decompose.FeatureHost
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot
import io.github.aequicor.heartbeat.navigation.decompose.WorkspaceRegistration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@ContributesIntoSet(AppScope::class)
public class McpFeatureEntry(
    private val storeFactory: McpWizardStoreFactory,
) : DecomposeFeatureEntry {

    override val featureId: String = "mcp"

    override val workspace: WorkspaceRegistration = WorkspaceRegistration(
        route = AppRoute(featureId), label = "MCP", icon = HbIconGlyph.McpWorkspace, priority = 20,
    )

    override fun create(
        route: AppRoute,
        context: ComponentContext,
        host: FeatureHost,
        dispatcher: CoroutineDispatcher,
    ): FeatureRoot {
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        context.lifecycle.doOnDestroy(scope::cancel)
        val component = McpWizardComponentImpl(storeFactory.create(dispatcher))
        scope.launch { component.dispatch(McpWizardAction.Load) }
        return component
    }
}
