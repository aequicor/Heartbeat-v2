package io.github.aequicor.heartbeat.features.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
internal actual fun SettingsSystemBack(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
}
