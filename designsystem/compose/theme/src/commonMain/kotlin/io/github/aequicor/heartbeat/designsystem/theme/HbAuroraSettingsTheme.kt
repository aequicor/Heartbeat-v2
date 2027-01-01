package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import ru.aequicor.uikit.workspace.EngineSettingsLayout

@Composable
fun HbAuroraSettingsTheme(content: @Composable () -> Unit) {
    val geometry = HbThemeDefaults.LocalGeometry.current
    val minimum = EngineSettingsLayout.fieldHeight.value.toInt()
    CompositionLocalProvider(
        HbThemeDefaults.LocalGeometry provides geometry.copy(controlHeight = maxOf(geometry.controlHeight, minimum)),
        content = content,
    )
}
