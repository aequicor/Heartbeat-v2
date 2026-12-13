package io.github.aequicor.heartbeat.features.skillbuilder.component

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.doOnDestroy
import dev.zacsweers.metro.ContributesIntoSet
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.skillbuilder.api.SkillBuilderRoutes
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillStoreFactory
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.DecomposeFeatureEntry
import io.github.aequicor.heartbeat.navigation.decompose.FeatureHost
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot
import io.github.aequicor.heartbeat.navigation.decompose.WorkspaceRegistration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@ContributesIntoSet(AppScope::class)
public class SkillBuilderFeatureEntry(
    private val storeFactory: SkillStoreFactory,
) : DecomposeFeatureEntry {

    override val featureId: String = SkillBuilderRoutes.FEATURE_ID

    override val workspace: WorkspaceRegistration = WorkspaceRegistration(
        route = AppRoute(featureId), label = "Мастер скилов", icon = HbIconGlyph.SkillsWorkspace, priority = 30,
    )

    override fun create(
        route: AppRoute,
        context: ComponentContext,
        host: FeatureHost,
        dispatcher: CoroutineDispatcher,
    ): FeatureRoot {
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        context.lifecycle.doOnDestroy(scope::cancel)
        val component = SkillBuilderComponentImpl(storeFactory.create(scope), scope)
        component.dispatch(SkillAction.Load)
        return component
    }
}
