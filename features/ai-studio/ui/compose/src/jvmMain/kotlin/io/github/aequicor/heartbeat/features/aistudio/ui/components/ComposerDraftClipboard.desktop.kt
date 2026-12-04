package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun draftClipEntry(text: String): ClipEntry = ClipEntry(StringSelection(text))
