package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable
import ru.aequicor.uikit.components.ai_chat.AuroraWizardBackHandler

@Composable
internal actual fun EnginePickerBackHandler(onBack: () -> Unit) = AuroraWizardBackHandler(onBack)
