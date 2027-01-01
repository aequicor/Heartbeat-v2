package io.github.aequicor.heartbeat.uikitsandbox.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbButton
import io.github.aequicor.heartbeat.designsystem.components.HbButtonVariant
import io.github.aequicor.heartbeat.designsystem.components.HbChip
import io.github.aequicor.heartbeat.designsystem.components.HbStatusTone
import io.github.aequicor.heartbeat.designsystem.components.HbSurface
import io.github.aequicor.heartbeat.designsystem.components.HbSurfaceRole
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.uikitsandbox.UiKitBootstrap
import io.github.aequicor.heartbeat.uikitsandbox.kit.KitMetrics
import ru.aequicor.uikit.components.AuroraText

/**
 * Explicit failure of the initial route. It names the invalid value, the valid choices and the exact
 * place to change; it never renders a different element as if the route had worked.
 */
@Composable
fun UiKitFailureScreen(
    failure: UiKitBootstrap.Failed,
    onOpenRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface.canvas)
            .verticalScroll(rememberScrollState())
            .padding(HbSpacing.Xl),
        contentAlignment = Alignment.TopCenter,
    ) {
        HbSurface(
            role = HbSurfaceRole.Raised,
            shape = HbShapes.Large,
            contentPadding = HbSpacing.L,
            modifier = Modifier.widthIn(max = KitMetrics.DocsMaxWidth),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.M)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HbChip(label = "Маршрут не открыт", tone = HbStatusTone.Error)
                    AuroraText(
                        text = "UiKitInitial.launch",
                        style = HbTypography.Code,
                        color = { colors.text.muted },
                    )
                }
                AuroraText(
                    text = failure.title,
                    style = HbTypography.PageTitle,
                    color = { colors.text.primary },
                )
                AuroraText(
                    text = failure.detail,
                    style = HbTypography.Body,
                    color = { colors.text.primary },
                )
                AuroraText(
                    text = failure.hint,
                    style = HbTypography.Detail,
                    color = { colors.text.secondary },
                )
                if (failure.alternatives.isNotEmpty()) {
                    AuroraText(
                        text = "Ближайшие допустимые маршруты",
                        style = HbTypography.Label,
                        color = { colors.text.primary },
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
                        failure.alternatives.forEach { route ->
                            HbButton(
                                text = route,
                                onClick = { onOpenRoute(route) },
                                variant = HbButtonVariant.Secondary,
                            )
                        }
                    }
                }
                AuroraText(
                    text = "Маршрут задаётся в UiKitInitial.kt; override для CI — " +
                        "-Phb.uikit.id / HB_UIKIT_ID. Молчаливого fallback нет.",
                    style = HbTypography.Metadata,
                    color = { colors.text.muted },
                )
            }
        }
    }
}
