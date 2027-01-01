package io.github.aequicor.heartbeat.shell.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import io.github.aequicor.heartbeat.designsystem.components.HbAppName
import io.github.aequicor.heartbeat.designsystem.components.HbText
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.navigation.compose.ComposeFeatureRenderer
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlayHost
import io.github.aequicor.heartbeat.shell.ShellComponent
import io.github.aequicor.heartbeat.shell.ui.links.ExternalOpenHost
import kotlinx.coroutines.launch
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceSize

/**
 * Renders the shell navigation: the active route is resolved to a feature renderer by `featureId`.
 * The screen never lists features, so a new feature does not change it.
 */
@Composable
fun ShellScreen(
    component: ShellComponent,
    renderers: Set<ComposeFeatureRenderer>,
    modifier: Modifier = Modifier,
) {
    ExternalOpenHost { ShellContent(component, renderers, modifier) }
}

@Composable
private fun ShellContent(
    component: ShellComponent,
    renderers: Set<ComposeFeatureRenderer>,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = WorkspaceColors.current
    val registry = remember(renderers) { RendererRegistry(renderers) }

    val stack = component.childStack.subscribeAsState()
    val scope = rememberCoroutineScope()
    val caption = HbWindowCaption.current
    val reserveCaption = caption.height > WorkspaceSize.None &&
        registry.find(stack.value.active.configuration.featureId)?.usesWindowTitleBar == true
    ComposeWindowOverlayHost(modifier) {
        Box(Modifier.fillMaxSize()) {
            if (reserveCaption) {
                Box(
                    Modifier.fillMaxWidth().height(caption.height).background(workspaceInk.WorkspaceRail),
                    contentAlignment = Alignment.Center,
                ) {
                    AuroraText(HbAppName, style = HbTypography.Label.copy(fontSize = WorkspaceSize.CaptionType,
                        fontWeight = FontWeight.Medium),
                        color = { workspaceInk.Muted })
                }
            }
            WorkspaceLayout(
                workspaces = component.workspaces,
                activeFeature = stack.value.active.configuration.featureId,
                showPanelShadow = !reserveCaption,
                onOpen = { route ->
                    val current = stack.value.active
                    if (current.configuration.featureId != route.featureId) {
                        val renderer = registry.find(current.configuration.featureId)
                        if (renderer == null) component.open(route)
                        else scope.launch {
                            renderer.requestLeave(current.instance) {
                                if (component.childStack.value.active.instance === current.instance) component.open(route)
                            }
                        }
                    }
                },
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (reserveCaption) Spacer(Modifier.height(caption.height))
                    Children(
                        stack = component.childStack,
                        modifier = Modifier.weight(1f),
                    ) { child ->
                        val renderer = registry.find(child.configuration.featureId)
                        if (renderer == null) {
                            MissingFeatureFallback(child.configuration.featureId)
                        } else {
                            renderer.Render(child.instance)
                        }
                    }
                }
            }
        }
    }
}

/** Keeps the shell usable when a restored route names a feature that is no longer available. */
@Composable
private fun MissingFeatureFallback(featureId: String) {
    HbText(
        text = if (featureId.isEmpty()) "Нет доступных рабочих областей" else "Раздел недоступен: $featureId",
        modifier = Modifier.fillMaxSize(),
        style = HbTypography.Detail,
    )
}

private class RendererRegistry(renderers: Set<ComposeFeatureRenderer>) {

    private val byId: Map<String, ComposeFeatureRenderer> = renderers.associateBy { it.featureId }

    init {
        require(byId.size == renderers.size) {
            "Duplicate feature renderers: " +
                renderers.groupBy { it.featureId }.filterValues { it.size > 1 }.keys
        }
    }

    fun find(featureId: String): ComposeFeatureRenderer? = byId[featureId]
}
