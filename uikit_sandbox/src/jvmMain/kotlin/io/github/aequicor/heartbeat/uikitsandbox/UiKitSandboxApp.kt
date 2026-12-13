package io.github.aequicor.heartbeat.uikitsandbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.github.aequicor.heartbeat.designsystem.components.HbDesktopFocusIndication
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.uikitsandbox.catalog.UiKitCatalogScreen
import io.github.aequicor.heartbeat.uikitsandbox.catalog.UiKitFailureScreen
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitInitial
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitLaunch
import io.github.aequicor.heartbeat.uikitsandbox.launch.UiKitSection

/**
 * Root of the catalog. The parameter is the explicit entry point: a test, a capture or the desktop
 * app passes the typed launch, and the app opens exactly that route.
 */
@Composable
fun UiKitSandboxApp(
    initial: UiKitLaunch = UiKitInitial.launch,
    modifier: Modifier = Modifier,
) {
    var launch by remember(initial) { mutableStateOf(initial) }
    val bootstrap = remember(launch) { UiKitBootstrapLoader.load(initial = launch) }

    when (bootstrap) {
        is UiKitBootstrap.Failed -> {
            val theme = bootstrap.effective?.launch ?: launch
            UiKitThemeHost(launch = theme, modifier = modifier) {
                UiKitFailureScreen(
                    failure = bootstrap,
                    onOpenRoute = { route -> openRoute(route, launch)?.let { launch = it } },
                )
            }
        }

        is UiKitBootstrap.Ready -> UiKitThemeHost(
            launch = bootstrap.effective.launch,
            modifier = modifier,
        ) {
            UiKitCatalogScreen(
                bootstrap = bootstrap,
                onRouteRequest = { route -> openRoute(route, bootstrap.effective.launch)?.let { launch = it } },
            )
        }
    }
}

@Composable
private fun UiKitThemeHost(
    launch: UiKitLaunch,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalLayoutDirection provides if (launch.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        HbTheme(
            appearance = launch.appearance,
            density = launch.density,
            motion = if (launch.reducedMotion) HbMotionPreference.Reduced else HbMotionPreference.Full,
            systemMotion = if (launch.reducedMotion) {
                HbMotionPreference.Reduced
            } else {
                HbMotionPreference.Full
            },
        ) {
            HbDesktopFocusIndication(modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        }
    }
}

/** Parses `section/id` or `section/id@state`; returns null for a malformed suggestion. */
private fun openRoute(route: String, current: UiKitLaunch): UiKitLaunch? {
    val routePart = route.substringBefore(' ').substringBefore(" — ")
    val state = routePart.substringAfter('@', missingDelimiterValue = "")
    val bareRoute = routePart.substringBefore('@')
    val section = UiKitSection.fromId(bareRoute.substringBefore('/')) ?: return null
    val id = bareRoute.substringAfter('/', missingDelimiterValue = "")
    if (id.isBlank()) return null
    return current.copy(
        section = section,
        id = id,
        state = state.ifBlank { "default" },
    )
}
