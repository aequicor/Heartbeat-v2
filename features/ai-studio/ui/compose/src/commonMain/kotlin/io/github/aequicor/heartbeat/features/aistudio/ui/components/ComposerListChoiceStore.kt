package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.runtime.Composable

/** UI-only preferences. No text, URLs or invisible characters travel with the Markdown. */
internal class ComposerListChoiceStore(
    val read: () -> String?,
    val write: (String?) -> Unit,
)

@Composable
internal expect fun rememberListChoiceStore(id: String): ComposerListChoiceStore
