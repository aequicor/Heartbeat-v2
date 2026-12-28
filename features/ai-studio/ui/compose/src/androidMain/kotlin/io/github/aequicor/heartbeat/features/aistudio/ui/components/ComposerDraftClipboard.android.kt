package io.github.aequicor.heartbeat.features.aistudio.ui.components

import android.content.ClipData
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun draftClipEntry(text: String): ClipEntry = ClipEntry(ClipData.newPlainText("Heartbeat", text))

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun ClipEntry.draftMarkdown(): String? = clipData.markdownSource()
